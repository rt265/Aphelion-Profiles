package com.rt265.aphelionprofiles

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/** Small process helper. */
internal object Shell {
    class Result {
        var code: Int = -1
        var out: String = ""
        var error: String? = null
        var timedOut: Boolean = false
    }

    fun run(vararg argv: String): Result = exec(argv, 15_000)

    /**
     * Run a shell snippet as root. KernelSU intercepts execve("/system/bin/su")
     * for allowlisted app UIDs even though the file is not visible on disk, so
     * we try the standard paths in order and let the first one that starts win.
     */
    fun root(script: String): Result {
        val candidates =
            arrayOf(
                arrayOf("/system/bin/su", "-c", script),
                arrayOf("su", "-c", script),
                arrayOf("/data/adb/ksu/bin/su", "-c", script),
            )
        var last: Result? = null
        for (argv in candidates) {
            val result = exec(argv, 45_000)
            if (result.error == null) {
                return result
            }
            last = result
        }
        return last ?: Result().apply { error = "exec failed" }
    }

    fun isRoot(): Boolean {
        val result = root("id -u")
        if (result.error != null || result.timedOut || result.code != 0) {
            return false
        }
        return result.out.lineSequence().any { it.trim() == "0" }
    }

    fun getProp(key: String): String {
        val result = run("getprop", key)
        return if (result.error == null && result.code == 0) result.out.trim() else ""
    }

    private fun exec(
        argv: Array<out String>,
        timeoutMs: Long,
    ): Result {
        val result = Result()
        val process =
            try {
                ProcessBuilder(*argv).redirectErrorStream(true).start()
            } catch (e: IOException) {
                result.error = e.message ?: "exec failed"
                return result
            }
        val input: InputStream = process.inputStream
        val buffer = ByteArrayOutputStream()
        val reader =
            Thread {
                val tmp = ByteArray(2048)
                try {
                    while (true) {
                        val n = input.read(tmp)
                        if (n <= 0) break
                        if (buffer.size() < 8192) {
                            buffer.write(tmp, 0, minOf(n, 8192 - buffer.size()))
                        }
                    }
                } catch (_: IOException) {
                } finally {
                    try {
                        input.close()
                    } catch (_: IOException) {
                    }
                }
            }.apply {
                name = "kp-shell-reader"
                isDaemon = true
                start()
            }
        try {
            val done = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!done) {
                result.timedOut = true
                process.destroyForcibly()
                process.waitFor(2, TimeUnit.SECONDS)
            } else {
                result.code = process.exitValue()
            }
            reader.join(1000)
        } catch (_: InterruptedException) {
            process.destroyForcibly()
            Thread.currentThread().interrupt()
            result.error = "interrupted"
        }
        result.out = String(buffer.toByteArray(), StandardCharsets.UTF_8).trim()
        return result
    }
}
