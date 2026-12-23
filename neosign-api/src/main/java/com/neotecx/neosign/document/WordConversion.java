package com.neotecx.neosign.document;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Only a trusted local Docker engine. Never give a hosted API a Docker socket. */
final class WordConversion {
    private static final Semaphore SLOT = new Semaphore(1);
    private static final int MAX_OUTPUT = 20 * 1024 * 1024;

    static byte[] convert(byte[] source, String extension, long maxBytes) {
        if (source.length > 10*1024*1024) throw invalid("Word files must be at most 10 MiB");
        if (!SLOT.tryAcquire()) throw unavailable("Another document is converting. Retry shortly.");
        String name = "neosign-word-" + UUID.randomUUID();
        Process process = null;
        try {
            process = docker("run","--rm","--pull=never","--name",name,"-i",
                "--env","HTTP_PROXY=","--env","HTTPS_PROXY=","--env","ALL_PROXY=","--env","NO_PROXY=",
                "--env","http_proxy=","--env","https_proxy=","--env","all_proxy=","--env","no_proxy=",
                "--network=none","--read-only","--cap-drop=ALL","--security-opt=no-new-privileges",
                "--user=65534:65534","--pids-limit=64","--memory=384m","--memory-swap=384m",
                "--cpus=1","--ulimit","fsize=33554432:33554432","--ulimit","core=0:0",
                "--tmpfs","/tmp:rw,noexec,nosuid,nodev,size=128m,mode=1777",
                "neosign-word:1",extension).start();
            final Process child = process;
            int limit = (int)Math.min(MAX_OUTPUT,maxBytes);
            FutureTask<byte[]> io = new FutureTask<>(() -> {
                try (var in = child.getOutputStream()) { in.write(source); }
                try (var out = child.getInputStream()) { return out.readNBytes(limit+1); }
            });
            Thread.startVirtualThread(io);
            if (!process.waitFor(50,TimeUnit.SECONDS)) throw unavailable("Word conversion timed out");
            switch(process.exitValue()){
                case 0: break;
                case 20: throw invalid("Invalid or corrupt Word document");
                case 21: throw invalid("Password-protected Word documents are not accepted");
                case 22: throw invalid("Remove macros, embedded objects and external links before upload");
                case 23,137: throw invalid("Word document exceeds conversion limits");
                case 24: throw invalid("Word conversion timed out");
                default: throw unavailable("Isolated Word converter unavailable");
            }
            byte[] pdf = io.get(2,TimeUnit.SECONDS);
            if (pdf.length>limit) throw invalid("Converted PDF exceeds the upload size limit");
            return pdf;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable("Word conversion interrupted");
        } catch (IOException | ExecutionException | TimeoutException e) {
            throw unavailable("Isolated Word converter unavailable");
        } finally {
            try {
                if(process!=null && process.isAlive()){
                    process.destroyForcibly();
                    Process cleanup=docker("rm","-f",name).start();
                    if(!cleanup.waitFor(5,TimeUnit.SECONDS)) cleanup.destroyForcibly();
                }
            } catch(IOException ignored) {
                // No local engine available.
            } catch(InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally { SLOT.release(); }
        }
    }

    private static ProcessBuilder docker(String... args) {
        var cmd = new java.util.ArrayList<String>();
        cmd.add("docker");
        cmd.addAll(java.util.List.of(args));
        var pb = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD);
        pb.environment().keySet().removeIf(k -> !java.util.Set.of("PATH","SYSTEMROOT","HOME","USERPROFILE",
            "APPDATA","LOCALAPPDATA","TEMP","TMP","PROGRAMDATA").contains(k.toUpperCase(java.util.Locale.ROOT)));
        return pb;
    }
    private static ResponseStatusException invalid(String message){
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);
    }
    private static ResponseStatusException unavailable(String message){
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,message);
    }
}
