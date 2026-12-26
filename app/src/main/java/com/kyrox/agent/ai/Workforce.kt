package com.kyrox.agent.ai

import com.kyrox.agent.runtime.ToolEvent
import com.kyrox.agent.runtime.WorkspaceTools
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject

data class AgentReport(val role: String, val output: String, val keySlot: Int, val model: String)

/** Supervisor plus four specialists with real, sandboxed workspace tool access. */
class Workforce(private val client: OpenRouterClient) {
    private val specialistRoles = listOf("implementation", "backend", "ux", "quality")

    suspend fun execute(
        task: String,
        keyFor: (String) -> Pair<Int, String>,
        modelFor: (String) -> String,
        tools: WorkspaceTools,
        progress: (String) -> Unit,
        onToolEvent: (ToolEvent) -> Unit
    ): String = coroutineScope {
        val supervisor = keyFor("supervisor")
        val supervisorModel = modelFor("supervisor")
        progress("Supervisor: analysing request and defining work plan")
        val plan = withContext(Dispatchers.IO) {
            client.chat(supervisor.second, supervisorModel, listOf(
                ChatMessage("system", "You are KyroX Supervisor. Plan a real software task and define four specialist work packages: implementation, backend, ux and quality. Be honest about what can be executed."),
                ChatMessage("user", task)
            ), 2500)
        }

        val jobs = specialistRoles.map { role ->
            async {
                val assigned = keyFor(role)
                val assignedModel = modelFor(role)
                progress("Agent $role: starting in shared workspace")
                val report = runAgent(role, task, plan, assigned.second, assignedModel, tools, onToolEvent)
                AgentReport(role, report, assigned.first, assignedModel)
            }
        }
        val reports = jobs.map { it.await() }
        progress("Supervisor: reviewing agent reports and workspace changes")
        val review = withContext(Dispatchers.IO) {
            client.chat(supervisor.second, supervisorModel, listOf(
                ChatMessage("system", "You are the accountable KyroX Supervisor. Review the actual tool activity and specialist reports. Distinguish changed files and command results from suggestions. Never claim a test passed unless a command exit code confirms it."),
                ChatMessage("user", "Task:\n$task\n\nPlan:\n$plan\n\nReports:\n" +
                    reports.joinToString("\n\n") { "### ${it.role}\n${it.output}" })
            ), 5000)
        }
        buildString {
            appendLine("## SUPERVISOR PLAN\n$plan")
            reports.forEach { appendLine("\n## ${it.role.uppercase()} AGENT  •  KEY SLOT ${it.keySlot}\n${it.output}") }
            appendLine("\n## SUPERVISOR FINAL REVIEW\n$review")
        }
    }

    private suspend fun runAgent(
        role: String, task: String, plan: String, key: String, model: String,
        tools: WorkspaceTools, emit: (ToolEvent) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val messages = mutableListOf(
            ChatMessage("system", """You are the $role specialist in KyroX Agent. You have REAL tools in an isolated app-private task workspace. Do not claim work unless you actually use tools.
For each action, respond with exactly one JSON object and no markdown:
{"type":"tool_call","tool":"list_files","path":"."}
{"type":"tool_call","tool":"read_file","path":"relative/path"}
{"type":"tool_call","tool":"write_file","path":"relative/path","content":"complete file content"}
{"type":"tool_call","tool":"delete_file","path":"relative/path"}
{"type":"tool_call","tool":"run_command","command":"pwd"}
When finished, respond {"type":"final","content":"your honest report"}.
Tools: list_files, read_file, write_file, delete_file, run_command.
Shell commands are limited to pwd, ls, cat, find, wc, head, tail, mkdir, touch. Paths are workspace-relative. No shell chaining or absolute paths. If a needed command is blocked or unavailable, explain that. Do not overwrite existing files without reading them first. Work only within your assigned scope.
Your scope: $role. Make a meaningful contribution when the task calls for code/files; otherwise explain why no file changes are needed."""),
            ChatMessage("user", "User task:\n$task\n\nSupervisor plan:\n$plan\n\nInspect the workspace first, then do your assigned work.")
        )
        val transcript = StringBuilder()
        repeat(8) { step ->
            val raw = client.chat(key, model, messages, 3500).trim()
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            if (parsed == null) {
                transcript.append(raw)
                return@withContext transcript.toString()
            }
            when (parsed.optString("type")) {
                "tool_call" -> {
                    val toolName = parsed.optString("tool")
                    val summary = when (toolName) {
                        "run_command" -> parsed.optString("command")
                        else -> parsed.optString("path", ".")
                    }
                    emit(ToolEvent(role, "REQUEST", "$toolName: $summary", "Agent requested tool action"))
                    val output = tools.execute(role, parsed, emit)
                    messages.add(ChatMessage("assistant", raw))
                    messages.add(ChatMessage("user", "TOOL RESULT for $toolName:\n$output\nContinue working or return a final JSON report."))
                    transcript.appendLine("$toolName: $summary")
                }
                "final" -> {
                    val finalText = parsed.optString("content")
                    transcript.append(finalText)
                    return@withContext transcript.toString()
                }
                else -> {
                    transcript.append(raw)
                    return@withContext transcript.toString()
                }
            }
            if (step == 7) transcript.append("\nTool-call limit reached. Remaining work not performed.")
        }
        transcript.toString()
    }
}
