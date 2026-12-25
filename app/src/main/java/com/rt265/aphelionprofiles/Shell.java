package com.rt265.aphelionprofiles;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** Small process helper. No external dependencies. */
final class Shell {
    static final class Result {
        int code = -1;
        String out = "";
        String error;
        boolean timedOut;
    }

    private Shell() {
    }

    static Result run(String... argv) {
        return exec(argv, 15000);
    }

    /**
     * Run a shell snippet as root. KernelSU intercepts execve("/system/bin/su")
     * for allowlisted app UIDs even though the file is not visible on disk, so
     * we try the standard paths in order and let the first one that starts win.
     */
    static Result root(String script) {
        String[][] candidates = {
                {"/system/bin/su", "-c", script},
                {"su", "-c", script},
                {"/data/adb/ksu/bin/su", "-c", script},
        };
        Result last = null;
        for (String[] argv : candidates) {
            Result r = exec(argv, 45000);
            if (r.error == null) {
                return r;
            }
            last = r;
        }
        return last;
    }

    static boolean isRoot() {
        Result r = root("id -u");
        if (r.error != null || r.timedOut || r.code != 0) {
            return false;
        }
        for (String line : r.out.split("\\n")) {
            if ("0".equals(line.trim())) {
                return true;
            }
        }
        return false;
    }

    static String getProp(String key) {
        Result r = run("getprop", key);
        return r.error == null && r.code == 0 ? r.out.trim() : "";
    }

    private static Result exec(String[] argv, long timeoutMs) {
        Result r = new Result();
        Process p;
        try {
            p = new ProcessBuilder(argv).redirectErrorStream(true).start();
        } catch (IOException e) {
            r.error = e.getMessage() == null ? "exec failed" : e.getMessage();
            return r;
        }
        final InputStream in = p.getInputStream();
        final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            byte[] tmp = new byte[2048];
            try {
                int n;
                while ((n = in.read(tmp)) > 0) {
                    if (buf.size() < 8192) {
                        buf.write(tmp, 0, Math.min(n, 8192 - buf.size()));
                    }
                }
            } catch (IOException ignored) {
            } finally {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }, "kp-shell-reader");
        reader.setDaemon(true);
        reader.start();
        try {
            boolean done = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!done) {
                r.timedOut = true;
                p.destroyForcibly();
                p.waitFor(2, TimeUnit.SECONDS);
            } else {
                r.code = p.exitValue();
            }
            reader.join(1000);
        } catch (InterruptedException e) {
            p.destroyForcibly();
            Thread.currentThread().interrupt();
            r.error = "interrupted";
        }
        r.out = new String(buf.toByteArray(), StandardCharsets.UTF_8).trim();
        return r;
    }
}
