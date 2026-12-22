package com.neotecx.neosign.webhook;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Minimal HTTP/1.1 POST client that connects only to addresses already validated by
 * {@link WebhookUrlPolicy}. The host name is never resolved a second time, which closes the
 * DNS-rebinding window between validation and connection. The TLS certificate is still checked
 * against the host name (SNI and endpoint identification), so pinning does not weaken TLS.
 *
 * <p>Redirects are never followed. The response body is read and discarded, up to a fixed limit.</p>
 */
public final class PinnedHttpPoster {

    private static final int MAX_DRAIN_BYTES = 64 * 1024;
    private static final int MAX_STATUS_LINE = 512;

    public record Result(int statusCode) {
    }

    /** Transport failure with a stable outcome code: TIMEOUT or NETWORK_ERROR. */
    public static final class TransportException extends IOException {
        private static final long serialVersionUID = 1L;
        private final String outcome;

        public TransportException(String outcome, String message, Throwable cause) {
            super(message, cause);
            this.outcome = outcome;
        }

        public String outcome() {
            return outcome;
        }
    }

    private final SSLSocketFactory tlsFactory;
    private final int connectTimeoutMs;
    private final int responseTimeoutMs;

    public PinnedHttpPoster(SSLSocketFactory tlsFactory, int connectTimeoutMs, int responseTimeoutMs) {
        this.tlsFactory = Objects.requireNonNull(tlsFactory);
        this.connectTimeoutMs = connectTimeoutMs;
        this.responseTimeoutMs = responseTimeoutMs;
    }

    public Result post(WebhookUrlPolicy.ResolvedTarget target, Map<String, String> headers, byte[] body)
            throws TransportException {
        validateHeaders(headers);
        URI uri = target.uri();
        boolean tls = "https".equalsIgnoreCase(uri.getScheme());
        int port = uri.getPort() != -1 ? uri.getPort() : (tls ? 443 : 80);
        String host = bareHost(uri.getHost());
        Socket transport = connectToValidatedAddress(target.addresses(), port);
        try {
            if (tls) {
                transport = handshake(transport, host, port);
            }
            transport.setSoTimeout(responseTimeoutMs);
            writeRequest(transport.getOutputStream(), uri, host, port, tls, headers, body);
            int status = readStatus(new BufferedInputStream(transport.getInputStream()));
            return new Result(status);
        } catch (SocketTimeoutException ex) {
            throw new TransportException("TIMEOUT", "Request timed out", ex);
        } catch (IOException ex) {
            throw new TransportException("NETWORK_ERROR", "Network error", ex);
        } finally {
            closeQuietly(transport);
        }
    }

    private Socket connectToValidatedAddress(List<InetAddress> addresses, int port) throws TransportException {
        IOException last = null;
        for (InetAddress address : addresses) {
            Socket socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(address, port), connectTimeoutMs);
                // Defence in depth: the peer must be one of the validated addresses.
                if (!addresses.contains(socket.getInetAddress())) {
                    closeQuietly(socket);
                    throw new IOException("Peer address was not validated");
                }
                return socket;
            } catch (SocketTimeoutException ex) {
                closeQuietly(socket);
                last = ex;
            } catch (IOException ex) {
                closeQuietly(socket);
                last = ex;
            }
        }
        if (last instanceof SocketTimeoutException) {
            throw new TransportException("TIMEOUT", "Connection timed out", last);
        }
        throw new TransportException("NETWORK_ERROR", "Connection failed", last);
    }

    private SSLSocket handshake(Socket plain, String host, int port) throws IOException {
        SSLSocket ssl = (SSLSocket) tlsFactory.createSocket(plain, host, port, true);
        SSLParameters parameters = ssl.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        ssl.setSSLParameters(parameters);
        ssl.setSoTimeout(responseTimeoutMs);
        ssl.startHandshake();
        return ssl;
    }

    static void validateHeaders(Map<String, String> headers) {
        for (Map.Entry<String, String> header : headers.entrySet()) {
            String value = header.getValue();
            if (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0 || header.getKey().indexOf(':') >= 0
                    || header.getKey().indexOf(' ') >= 0) {
                throw new IllegalArgumentException("Illegal header");
            }
        }
    }

    static void writeRequest(OutputStream out, URI uri, String host, int port, boolean tls,
            Map<String, String> headers, byte[] body) throws IOException {
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        if (uri.getRawQuery() != null) {
            path = path + "?" + uri.getRawQuery();
        }
        boolean defaultPort = (tls && port == 443) || (!tls && port == 80);
        StringBuilder head = new StringBuilder();
        head.append("POST ").append(path).append(" HTTP/1.1\r\n");
        head.append("Host: ").append(host.contains(":") ? "[" + host + "]" : host)
            .append(defaultPort ? "" : ":" + port).append("\r\n");
        head.append("Content-Length: ").append(body.length).append("\r\n");
        head.append("Connection: close\r\n");
        for (Map.Entry<String, String> header : headers.entrySet()) {
            head.append(header.getKey()).append(": ").append(header.getValue()).append("\r\n");
        }
        head.append("\r\n");
        out.write(head.toString().getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    static int readStatus(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int previous = -1;
        while (true) {
            int b = in.read();
            if (b < 0) {
                throw new IOException("Connection closed before status line");
            }
            if (previous == '\r' && b == '\n') {
                break;
            }
            if (b != '\r') {
                line.write(b);
            }
            if (line.size() > MAX_STATUS_LINE) {
                throw new IOException("Status line too long");
            }
            previous = b;
        }
        String statusLine = line.toString(StandardCharsets.US_ASCII);
        String[] parts = statusLine.split(" ");
        if (parts.length < 2 || !parts[0].startsWith("HTTP/1.")) {
            throw new IOException("Malformed status line");
        }
        int status;
        try {
            status = Integer.parseInt(parts[1]);
        } catch (NumberFormatException ex) {
            throw new IOException("Malformed status code", ex);
        }
        drain(in);
        return status;
    }

    private static void drain(InputStream in) {
        try {
            byte[] buffer = new byte[4096];
            int total = 0;
            int n;
            while (total < MAX_DRAIN_BYTES && (n = in.read(buffer)) >= 0) {
                total += n;
            }
        } catch (IOException ignored) {
            // The status is already known; a failure while discarding the body does not change the outcome.
        }
    }

    static String bareHost(String host) {
        if (host != null && host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Nothing further to do.
        }
    }
}
