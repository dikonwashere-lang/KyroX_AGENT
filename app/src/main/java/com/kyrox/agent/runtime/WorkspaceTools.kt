package com.kyrox.agent.runtime

import org.json.JSONObject
import com.kyrox.agent.ai.WebSearchClient
import java.io.File
import java.util.concurrent.TimeUnit

data class ToolEvent(val agent: String, val kind: String, val detail: String, val output: String = "", val exitCode: Int? = null)

class WorkspaceTools(private val root: File, private val termux: TermuxShell? = null, private val sharedFolder: SharedFolderStorage? = null) {
    val hasTermuxShell: Boolean get() = termux != null
    val hasSharedFolder: Boolean get() = sharedFolder != null
    init { if (!root.exists()) root.mkdirs(); require(root.isDirectory) { "Workspace is not a directory" } }

    @Synchronized
    fun execute(agent: String, request: JSONObject, emit: (ToolEvent) -> Unit): String = try {
        when (request.optString("tool")) {
            "web_search" -> WebSearchClient().search(request.getString("query"), request.optInt("limit", 6)).also { emit(ToolEvent(agent, "WEB SEARCH", request.getString("query"), it.take(12000))) }
            "list_files" -> {
                val path = request.optString("path", ".")
                val output = if (sharedFolder != null) {
                    sharedFolder.list(path).joinToString("\n") {
                        (if (it.directory) "DIR  " else "FILE ") + it.name + if (it.directory) "" else "  (${it.size} bytes)"
                    }.ifBlank { "(empty directory)" }
                } else {
                    val dir = resolve(path)
                    dir.listFiles()?.sortedBy { it.name }?.joinToString("\n") {
                        (if (it.isDirectory) "DIR  " else "FILE ") + it.name + if (it.isFile) "  (${it.length()} bytes)" else ""
                    } ?: "(empty directory)"
                }
                emit(ToolEvent(agent, "LIST", path, output)); output
            }
            "read_file" -> {
                val path = request.getString("path")
                if (sharedFolder != null) sharedFolder.read(path).also {
                    emit(ToolEvent(agent, "READ", path, "Read ${it.length} characters"))
                } else {
                    val file = resolve(path)
                    require(file.isFile && file.length() <= 512_000) { "File missing or exceeds 512 KB read limit" }
                    file.readText().also { emit(ToolEvent(agent, "READ", relative(file), "Read ${file.length()} bytes")) }
                }
            }
            "write_file" -> {
                val path = request.getString("path")
                val data = request.getString("content")
                if (sharedFolder != null) {
                    val before = runCatching { sharedFolder?.read(path) }.getOrNull().orEmpty()
                    val saved = sharedFolder.write(path, data)
                    emit(ToolEvent(agent, if (before.isEmpty()) "CREATE" else "EDIT", path, "$saved\n${buildDiff(before, data)}"))
                    saved
                } else {
                    val file = resolve(path)
                    val before = if (file.isFile) file.readText() else ""
                    require(data.toByteArray().size <= 512_000) { "File exceeds 512 KB write limit" }
                    file.parentFile?.mkdirs(); file.writeText(data)
                    val diff = buildDiff(before, data)
                    emit(ToolEvent(agent, if (before.isEmpty()) "CREATE" else "EDIT", relative(file),
                        "Saved ${data.length} characters; previous version ${before.length} characters\n$diff"))
                    "Saved ${relative(file)}"
                }
            }
            "run_command" -> runCommand(agent, request.getString("command"), emit)
            else -> throw IllegalArgumentException("Unsupported tool: ${request.optString("tool")}")
        }
    } catch (e: Exception) {
        emit(ToolEvent(agent, "ERROR", e.message ?: "Tool failed"))
        "TOOL ERROR: ${e.message ?: "Unknown error"}"
    }

    private fun runCommand(agent: String, line: String, emit: (ToolEvent) -> Unit): String {
        require(sharedFolder == null || termux != null) { "Enable the Termux shell to run commands inside the connected phone folder" }
        if (termux != null) return termux.execute(agent, line, emit)
        val args = splitArgs(line)
        require(args.isNotEmpty()) { "Empty command" }
        val allowed = setOf("pwd", "ls", "cat", "find", "wc", "head", "tail", "mkdir", "touch")
        require(args.first() in allowed) { "Command '${args.first()}' is not enabled in the sandbox" }
        require(args.drop(1).none { it.contains("..") || it.startsWith("/") || it.any { c -> c in ";|&`$><" } }) {
            "Absolute paths, parent traversal and shell operators are blocked"
        }
        val binary = if (args.first() == "pwd") "/system/bin/pwd" else "/system/bin/${args.first()}"
        emit(ToolEvent(agent, "COMMAND", line, "Running in task workspace…"))
        val started = System.currentTimeMillis()
        val process = ProcessBuilder(listOf(binary) + args.drop(1)).directory(root).redirectErrorStream(true).start()
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroyForcibly(); throw IllegalStateException("Command timed out after 20 seconds")
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }.take(20_000)
        val code = process.exitValue()
        emit(ToolEvent(agent, "COMMAND", line, output.ifBlank { "(no output)" }, code))
        return "exit_code=$code, duration_ms=${System.currentTimeMillis() - started}\n$output"
    }

    private fun buildDiff(before: String, after: String): String {
        val oldLines = before.lines()
        val newLines = after.lines()
        val removed = oldLines.filter { it.isNotBlank() && it !in newLines }.take(30).map { "- $it" }
        val added = newLines.filter { it.isNotBlank() && it !in oldLines }.take(30).map { "+ $it" }
        return (removed + added).joinToString("\n").ifBlank { "No line-level difference detected." }
    }

    private fun splitArgs(value: String): List<String> {
        val out = mutableListOf<String>(); val token = StringBuilder(); var quote: Char? = null
        value.forEach { ch ->
            when {
                quote != null && ch == quote -> quote = null
                quote == null && (ch == '"' || ch == '\'') -> quote = ch
                quote == null && ch.isWhitespace() -> if (token.isNotEmpty()) { out.add(token.toString()); token.setLength(0) }
                else -> token.append(ch)
            }
        }
        require(quote == null) { "Unclosed command quote" }
        if (token.isNotEmpty()) out.add(token.toString())
        return out
    }

    private fun resolve(path: String): File {
        require(path.isNotBlank() && !path.startsWith("/")) { "Use a relative workspace path" }
        val base = root.canonicalFile; val target = File(base, path).canonicalFile
        require(target == base || target.path.startsWith(base.path + File.separator)) { "Path escapes task workspace" }
        return target
    }
    private fun relative(file: File) = file.canonicalFile.relativeTo(root.canonicalFile).path.ifBlank { "." }
}
