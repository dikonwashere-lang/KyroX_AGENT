package com.kyrox.agent.runtime

import android.content.Context
import com.kyrox.agent.ai.WebSearchClient
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * App-owned ARM64 Ubuntu userspace. PRoot is bundled with KyroX; no Termux app,
 * Android root, or external terminal app is required.
 */
class ProotLinuxRuntime(context: Context) {
    private val app = context.applicationContext
    private val rootfs = File(app.filesDir, "linux/ubuntu-rootfs")
    private val workspace = File(app.filesDir, "kyrox-workspace")
    private val libDir = File(app.filesDir, "linux/lib")
    private val nativeDir = File(app.applicationInfo.nativeLibraryDir)
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .build()

    fun isInstalled(): Boolean = File(rootfs, "bin/bash").exists() &&
        File(rootfs, "usr/bin/apt-get").exists() && File(nativeDir, "libproot.so").exists()

    fun install(progress: (String) -> Unit): String {
        check(android.os.Build.SUPPORTED_ABIS.any { it == "arm64-v8a" }) {
            "This Linux runtime currently requires a 64-bit ARM Android device."
        }
        check(File(nativeDir, "libproot.so").isFile && File(nativeDir, "libproot-loader.so").isFile) {
            "KyroX PRoot engine is missing from this APK. Rebuild with the bundled ARM64 runtime."
        }
        val archiveName = "ubuntu-base-24.04.4-base-arm64.tar.gz"
        val base = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04.4/release"
        val checksumText = http.newCall(Request.Builder().url("$base/SHA256SUMS").build()).execute().use {
            if (!it.isSuccessful) error("Ubuntu checksum manifest HTTP ${it.code}")
            it.body?.string().orEmpty()
        }
        val expected = checksumText.lineSequence().firstOrNull { it.contains(archiveName) }
            ?.trim()?.split(Regex("\\s+"))?.firstOrNull()
            ?: error("Ubuntu checksum manifest does not list $archiveName")
        val archive = File(app.cacheDir, archiveName)
        if (!archive.isFile || sha256(archive) != expected) {
            progress("Downloading Ubuntu 24.04 ARM64 root filesystem…")
            archive.delete()
            http.newCall(Request.Builder().url("$base/$archiveName").build()).execute().use { response ->
                if (!response.isSuccessful) error("Ubuntu rootfs download HTTP ${response.code}")
                response.body?.byteStream()?.use { input ->
                    FileOutputStream(archive).use { output -> input.copyTo(output) }
                } ?: error("Ubuntu returned an empty rootfs archive")
            }
            check(sha256(archive) == expected) { "Ubuntu rootfs checksum mismatch; download discarded." }
        }
        progress("Verifying Ubuntu archive…")
        val staging = File(app.filesDir, "linux/ubuntu-rootfs.installing")
        staging.deleteRecursively()
        staging.mkdirs()
        try {
            progress("Extracting Ubuntu root filesystem…")
            extractTarGz(archive, staging)
            File(staging, "dev").mkdirs()
            File(staging, "proc").mkdirs()
            File(staging, "sys").mkdirs()
            File(staging, "workspace").mkdirs()
            File(staging, "etc/resolv.conf").apply { delete(); parentFile?.mkdirs(); writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n") }
            val old = File(app.filesDir, "linux/ubuntu-rootfs.previous")
            old.deleteRecursively()
            if (rootfs.exists()) check(rootfs.renameTo(old)) { "Cannot move existing Linux environment" }
            check(staging.renameTo(rootfs)) { "Cannot activate downloaded Linux environment" }
            old.deleteRecursively()
            prepareLibraries()
            progress("Ubuntu root filesystem installed.")
            return "Ubuntu 24.04 ARM64 installed. Run apt-get update, then install Python, Git, Node.js and build tools."
        } catch (e: Exception) {
            staging.deleteRecursively()
            throw e
        } finally {
            archive.delete()
        }
    }

    fun execute(agent: String, command: String, emit: (ToolEvent) -> Unit): String {
        require(command.isNotBlank()) { "Empty command" }
        check(isInstalled()) { "Install the KyroX Linux environment first." }
        prepareLibraries()
        workspace.mkdirs()
        val args = mutableListOf(
            File(nativeDir, "libproot.so").absolutePath,
            "--link2symlink", "-0", "-r", rootfs.absolutePath,
            "-b", "/dev", "-b", "/proc", "-b", "/sys",
            "-b", "${workspace.absolutePath}:/workspace",
            "-w", "/workspace",
            "/usr/bin/env", "-i",
            "HOME=/root", "USER=root", "LOGNAME=root",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "TERM=xterm-256color", "LANG=C.UTF-8",
            "/bin/bash", "-lc", command
        )
        val process = ProcessBuilder(args).redirectErrorStream(true).apply {
            environment()["PROOT_LOADER"] = File(nativeDir, "libproot-loader.so").absolutePath
            environment()["PROOT_LOADER_32"] = File(nativeDir, "libproot-loader32.so").absolutePath
            environment()["PROOT_TMP_DIR"] = File(app.cacheDir, "proot-tmp").absolutePath
            environment()["LD_LIBRARY_PATH"] = libDir.absolutePath
        }.start()
        emit(ToolEvent(agent, "LINUX COMMAND", command, "Running inside KyroX Ubuntu · /workspace"))
        val output = StringBuilder()
        val reader = Thread {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    synchronized(output) {
                        if (output.length < 100_000) output.append(line).append('\n')
                    }
                    emit(ToolEvent(agent, "LINUX OUTPUT", command, line.take(2000)))
                }
            }
        }
        reader.start()
        if (!process.waitFor(15, TimeUnit.MINUTES)) {
            process.destroyForcibly()
            reader.join(1000)
            throw IllegalStateException("Linux command timed out after 15 minutes")
        }
        reader.join(2000)
        val text = synchronized(output) { output.toString() }.take(80_000)
        val code = process.exitValue()
        emit(ToolEvent(agent, "LINUX EXIT", command, text.takeLast(4000).ifBlank { "(no output)" }, code))
        return "Ubuntu ARM64 · exit_code=$code\n$text"
    }

    fun installDeveloperTools(progress: (String) -> Unit): String {
        progress("Installing Python, Git, Node.js, compilers and build tools…")
        return execute("runtime", "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get install -y python3 python3-pip python3-venv git nodejs npm build-essential cmake pkg-config curl wget ca-certificates unzip zip", { })
    }

    private fun prepareLibraries() {
        libDir.mkdirs()
        File(app.cacheDir, "proot-tmp").mkdirs()
        listOf("libtalloc.so" to "libtalloc.so.2", "libandroid-shmem.so" to "libandroid-shmem.so").forEach { (source, target) ->
            val link = File(libDir, target)
            if (!link.exists()) {
                val native = File(nativeDir, source)
                check(native.isFile) { "Missing bundled dependency $source" }
                runCatching { android.system.Os.symlink(native.absolutePath, link.absolutePath) }
                    .getOrElse { throw IllegalStateException("Cannot prepare PRoot dependency $target: ${it.message}") }
            }
        }
    }

    private fun extractTarGz(archive: File, destination: File) {
        val directories = mutableListOf<Pair<File, Int>>()
        GzipCompressorInputStream(archive.inputStream().buffered()).use { gzip ->
            TarArchiveInputStream(gzip).use { tar ->
                while (true) {
                    val entry = tar.nextTarEntry ?: break
                    val target = File(destination, entry.name).canonicalFile
                    check(target.path == destination.canonicalPath || target.path.startsWith(destination.canonicalPath + File.separator)) {
                        "Unsafe path in Ubuntu archive: ${entry.name}"
                    }
                    when {
                        entry.isDirectory -> {
                            check(target.exists() || target.mkdirs()) { "Cannot create Ubuntu directory: ${entry.name}" }
                            // Do not apply restrictive archive modes until extraction is complete.
                            directories.add(target to entry.mode)
                        }
                        entry.isSymbolicLink -> {
                            check(target.parentFile?.exists() == true || target.parentFile?.mkdirs() == true) {
                                "Cannot create parent directory for Ubuntu symlink: ${entry.name}"
                            }
                            runCatching { android.system.Os.symlink(entry.linkName, target.absolutePath) }
                                .getOrElse { throw IllegalStateException("Cannot create rootfs symlink ${entry.name}: ${it.message}") }
                        }
                        entry.isLink -> {
                            check(target.parentFile?.exists() == true || target.parentFile?.mkdirs() == true) {
                                "Cannot create parent directory for Ubuntu hardlink: ${entry.name}"
                            }
                            val link = File(destination, entry.linkName).canonicalFile
                            check(link.path.startsWith(destination.canonicalPath + File.separator) && link.exists()) {
                                "Unsafe or missing hardlink target in rootfs: ${entry.linkName}"
                            }
                            // Android app-private filesystems may reject hardlink(2) with EACCES.
                            // A tar hardlink has identical file contents, so copy the already-extracted
                            // target as a safe fallback instead of aborting the entire Ubuntu install.
                            try {
                                android.system.Os.link(link.absolutePath, target.absolutePath)
                            } catch (linkError: Exception) {
                                runCatching {
                                    FileOutputStream(target).use { output ->
                                        link.inputStream().use { input -> input.copyTo(output) }
                                    }
                                    target.setReadable(true, true)
                                    target.setWritable(true, true)
                                    target.setExecutable(link.canExecute(), true)
                                }.getOrElse { copyError ->
                                    throw IllegalStateException(
                                        "Cannot extract Ubuntu hardlink ${entry.name} (target ${entry.linkName}); " +
                                            "hardlink failed: ${linkError.message}; copy fallback failed: ${copyError.message}",
                                        copyError
                                    )
                                }
                            }
                        }
                        entry.isFile -> {
                            check(target.parentFile?.exists() == true || target.parentFile?.mkdirs() == true) {
                                "Cannot create parent directory for Ubuntu file: ${entry.name}"
                            }
                            FileOutputStream(target).use { out ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val count = tar.read(buffer)
                                    if (count < 0) break
                                    out.write(buffer, 0, count)
                                }
                            }
                            target.setReadable(true, true)
                            target.setWritable(true, true)
                            target.setExecutable(entry.mode and 0b001001001 != 0, true)
                        }
                    }
                }
            }
        }
        // Every extracted directory is owned by this app. Keep owner access so
        // PRoot can traverse the guest filesystem even when tar modes are root-only.
        directories.asReversed().forEach { (directory, mode) ->
            directory.setReadable(true, true)
            directory.setWritable(true, true)
            directory.setExecutable(true, true)
        }
        destination.setReadable(true, true)
        destination.setWritable(true, true)
        destination.setExecutable(true, true)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
