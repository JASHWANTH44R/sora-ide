package com.sora.ide

import android.content.Context
import android.os.Build
import android.system.Os
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

object Linux {
    data class State(val busy: Boolean = false, val step: Int = R.string.l_idle, val progress: Float? = null,
                     val files: Int = 0, val output: String = "", val error: String? = null)
    val state = MutableStateFlow(State())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var process: Process? = null
    private const val BASE = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/"

    private fun root(c: Context) = File(c.filesDir, "rootfs")
    private fun marker(c: Context) = File(c.filesDir, "linux-ready")
    fun ready(c: Context) = marker(c).exists()
    private fun proot(c: Context) = c.applicationInfo.nativeLibraryDir + "/libproot.so"

    fun env(c: Context): Map<String, String> {
        val lib = c.applicationInfo.nativeLibraryDir
        val links = File(c.filesDir, "lib").apply { mkdirs() }
        val talloc = File(links, "libtalloc.so.2")
        talloc.delete()
        Os.symlink("$lib/libtalloc.so", talloc.path)
        val tmp = File(c.cacheDir, "proot").apply { mkdirs() }
        return mapOf("LD_LIBRARY_PATH" to "${links.path}:$lib", "PROOT_LOADER" to "$lib/libprootloader.so", "PROOT_TMP_DIR" to tmp.path)
    }

    fun shell(c: Context, vararg cmd: String) = listOf(proot(c), "--link2symlink", "--kill-on-exit", "-0",
        "-r", root(c).path, "-b", "/dev", "-b", "/proc", "-b", "/sys", "-w", "/root",
        "/usr/bin/env", "-i", "HOME=/root", "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
        "TERM=xterm-256color", "LANG=C.UTF-8") + cmd

    private fun run(c: Context, args: List<String>, line: (String) -> Unit): Int {
        val p = ProcessBuilder(args).redirectErrorStream(true).apply { environment().putAll(env(c)) }.start()
        process = p
        p.inputStream.bufferedReader().forEachLine(line)
        return p.waitFor()
    }

    fun stop() { job?.cancel(); process?.destroy() }

    private fun task(c: Context, block: suspend (Context) -> Unit) {
        if (job?.isActive == true) return
        val app = c.applicationContext
        state.value = State(busy = true)
        TerminalService.start(app)
        job = scope.launch {
            try { block(app) }
            catch (e: CancellationException) { state.value = State(); throw e }
            catch (e: Exception) { state.update { it.copy(error = e.message ?: e.javaClass.simpleName) } }
            finally { state.update { it.copy(busy = false) }; TerminalService.release(app) }
        }
    }

    fun selfTest(c: Context) = task(c) { test(it) }

    private fun test(c: Context) {
        state.update { it.copy(step = R.string.l_test, progress = null) }
        val out = StringBuilder()
        val code = run(c, shell(c, "/bin/bash", "-c", "grep PRETTY_NAME /etc/os-release && uname -m && id")) { out.appendLine(it) }
        state.update { it.copy(output = out.toString()) }
        check(code == 0) { "Self-test exit $code: $out" }
        state.update { it.copy(step = R.string.l_ready) }
    }

    fun install(c: Context) = task(c) { app ->
        marker(app).delete()
        val arch = if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) "arm64" else "armhf"
        state.update { it.copy(step = R.string.l_download) }
        val sums = URL(BASE + "SHA256SUMS").readText()
        val (hash, name) = Regex("([0-9a-f]{64}) \\*?(ubuntu-base-[0-9.]+-base-$arch\\.tar\\.gz)")
            .findAll(sums).last().destructured
        val file = File(app.filesDir, name)
        download(BASE + name, file)
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(65536)
            while (true) { val n = input.read(buf); if (n < 0) break; digest.update(buf, 0, n) }
        }
        if (digest.digest().joinToString("") { "%02x".format(it) } != hash) {
            file.delete(); error("Checksum mismatch. Try again.")
        }
        state.update { it.copy(step = R.string.l_extract, progress = null) }
        // rm does not follow the symlinks inside the rootfs
        ProcessBuilder("/system/bin/rm", "-rf", root(app).path).start().waitFor()
        root(app).mkdirs()
        var count = 0
        val tail = ArrayDeque<String>()
        // extracted in place: link2symlink stores absolute paths, so never rename rootfs
        val code = run(app, listOf(proot(app), "--link2symlink", "/system/bin/tar", "-xvzf", file.path,
            "-C", root(app).path, "--exclude=dev/*")) { l ->
            count++; tail.addLast(l); if (tail.size > 5) tail.removeFirst()
            state.update { it.copy(files = count) }
        }
        currentCoroutineContext().ensureActive()
        check(code == 0) { "Extract failed: ${tail.joinToString("\n")}" }
        val etc = File(root(app), "etc")
        File(etc, "resolv.conf").apply { delete(); writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n") }
        File(etc, "apt/apt.conf.d/99sora").writeText("APT::Sandbox::User \"root\";\n")
        test(app)
        marker(app).writeText(name)
        file.delete()
    }

    private suspend fun download(url: String, file: File) {
        val have = file.length()
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 30000
        con.readTimeout = 30000
        if (have > 0) con.setRequestProperty("Range", "bytes=$have-")
        val code = con.responseCode
        if (code == 416) return
        check(code == 200 || code == 206) { "HTTP $code" }
        var done = if (code == 206) have else 0L
        val total = done + con.contentLengthLong
        con.inputStream.use { input ->
            FileOutputStream(file, code == 206).use { out ->
                val buf = ByteArray(65536)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    state.update { it.copy(progress = done.toFloat() / total) }
                }
            }
        }
    }
}
