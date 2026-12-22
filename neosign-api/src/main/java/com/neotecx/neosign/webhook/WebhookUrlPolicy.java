package com.neotecx.neosign.webhook;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * SSRF protection for webhook destinations.
 *
 * <p>Rejects unsafe schemes, credentials, unusual ports, single-label and internal host
 * names, and any destination that resolves to a loopback, private, link-local, CGNAT,
 * multicast, reserved, documentation or cloud-metadata address. Every resolved address
 * must be public; a mixed answer is rejected.</p>
 *
 * <p>Residual risk: the HTTP client resolves the host again when it sends. A DNS record
 * that changes between validation and connection (rebinding) can therefore still reach
 * an internal address. The worker re-validates immediately before every attempt, and
 * deployment guidance requires a network egress allow-list as the authoritative control.</p>
 */
public final class WebhookUrlPolicy {

    public static final int MAX_URL_LENGTH = 2048;
    private static final Set<Integer> ALLOWED_PORTS = Set.of(443, 8443);
    private static final Set<String> BLOCKED_SUFFIXES = Set.of(
        ".localhost", ".local", ".localdomain", ".internal", ".intranet", ".lan", ".home.arpa", ".corp"
    );
    private static final Pattern IPV4_LITERAL = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");

    /** Resolution seam so tests can run without DNS. */
    public interface HostResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    public static HostResolver systemResolver() {
        return InetAddress::getAllByName;
    }

    public record ResolvedTarget(URI uri, List<InetAddress> addresses) {
    }

    public static final class UnsafeDestinationException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        public UnsafeDestinationException(String message) {
            super(message);
        }
    }

    private WebhookUrlPolicy() {
    }

    public static ResolvedTarget validate(String rawUrl, boolean allowHttp, HostResolver resolver) {
        if (rawUrl == null || rawUrl.isBlank() || rawUrl.length() > MAX_URL_LENGTH) {
            throw reject("Destination URL is missing or too long");
        }
        if (rawUrl.indexOf('\\') >= 0 || rawUrl.chars().anyMatch(Character::isWhitespace)) {
            throw reject("Destination URL contains illegal characters");
        }
        URI uri;
        try {
            uri = new URI(rawUrl);
        } catch (java.net.URISyntaxException ex) {
            throw reject("Destination URL is malformed");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme) && !(allowHttp && "http".equals(scheme))) {
            throw reject("Destination must use https");
        }
        if (uri.getRawUserInfo() != null) {
            throw reject("Destination must not contain credentials");
        }
        int port = uri.getPort();
        if (port != -1 && !ALLOWED_PORTS.contains(port)) {
            throw reject("Destination port is not allowed");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw reject("Destination host is missing");
        }
        String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        String lower = bare.toLowerCase(Locale.ROOT);

        List<InetAddress> addresses;
        if (IPV4_LITERAL.matcher(lower).matches() || lower.contains(":")) {
            addresses = List.of(parseLiteral(lower));
        } else {
            if (!lower.contains(".") || lower.equals("localhost")) {
                throw reject("Destination host is not a public name");
            }
            for (String suffix : BLOCKED_SUFFIXES) {
                if (lower.endsWith(suffix)) {
                    throw reject("Destination host is not a public name");
                }
            }
            try {
                addresses = List.of(resolver.resolve(lower));
            } catch (UnknownHostException ex) {
                throw reject("Destination host could not be resolved");
            }
        }
        if (addresses.isEmpty()) {
            throw reject("Destination host could not be resolved");
        }
        for (InetAddress address : addresses) {
            if (isBlockedAddress(address)) {
                throw reject("Destination resolves to a non-public address");
            }
        }
        return new ResolvedTarget(uri, addresses);
    }

    static boolean isBlockedAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        if (address instanceof Inet4Address v4) {
            return isBlockedIpv4(v4.getAddress());
        }
        if (address instanceof Inet6Address v6) {
            byte[] b = v6.getAddress();
            if (isIpv4Mapped(b)) {
                return isBlockedIpv4(new byte[] {b[12], b[13], b[14], b[15]});
            }
            if ((b[0] & 0xFE) == 0xFC) {
                return true; // unique local fc00::/7 (includes cloud IPv6 metadata)
            }
            if (b[0] == 0x20 && b[1] == 0x01 && b[2] == 0x0d && b[3] == (byte) 0xb8) {
                return true; // documentation 2001:db8::/32
            }
            if (b[0] == 0x00 && b[1] == 0x64 && b[2] == (byte) 0xff && b[3] == (byte) 0x9b) {
                return isBlockedIpv4(new byte[] {b[12], b[13], b[14], b[15]}); // NAT64 64:ff9b::/96
            }
            return false;
        }
        return true;
    }

    private static boolean isBlockedIpv4(byte[] b) {
        int b0 = b[0] & 0xFF;
        int b1 = b[1] & 0xFF;
        int b2 = b[2] & 0xFF;
        if (b0 == 0) {
            return true; // 0.0.0.0/8
        }
        if (b0 == 10 || b0 == 127) {
            return true; // 10.0.0.0/8 private, 127.0.0.0/8 loopback
        }
        if (b0 == 169 && b1 == 254) {
            return true; // 169.254.0.0/16 link-local, includes cloud metadata 169.254.169.254
        }
        if (b0 == 172 && (b1 & 0xF0) == 16) {
            return true; // 172.16.0.0/12 private
        }
        if (b0 == 192 && b1 == 168) {
            return true; // 192.168.0.0/16 private
        }
        if (b0 == 100 && (b1 & 0xC0) == 64) {
            return true; // 100.64.0.0/10 carrier-grade NAT (includes Alibaba metadata 100.100.100.200)
        }
        if (b0 == 192 && b1 == 0 && b2 == 0) {
            return true; // 192.0.0.0/24 IETF protocol assignments
        }
        if (b0 == 198 && (b1 & 0xFE) == 18) {
            return true; // 198.18.0.0/15 benchmarking
        }
        if ((b0 & 0xF0) == 0xE0) {
            return true; // 224.0.0.0/4 multicast
        }
        if ((b0 & 0xF0) == 0xF0) {
            return true; // 240.0.0.0/4 reserved and broadcast
        }
        return false;
    }

    private static boolean isIpv4Mapped(byte[] b) {
        for (int i = 0; i < 10; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return b[10] == (byte) 0xFF && b[11] == (byte) 0xFF;
    }

    private static InetAddress parseLiteral(String literal) {
        try {
            return InetAddress.getByName(literal);
        } catch (UnknownHostException ex) {
            throw reject("Destination address is malformed");
        }
    }

    private static UnsafeDestinationException reject(String message) {
        return new UnsafeDestinationException(message);
    }
}
