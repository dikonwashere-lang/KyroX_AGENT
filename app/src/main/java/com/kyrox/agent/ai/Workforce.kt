package com.kyrox.agent.ai

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class AgentReport(val role: String, val output: String, val keySlot: Int, val model: String)

/** Supervisor plans the work, performs its own synthesis, delegates scoped work, then reviews results. */
class Workforce(private val client: OpenRouterClient) {
    suspend fun execute(task: String, keyFor: (String) -> Pair<Int, String>, modelFor: (String) -> String,
                        progress: (String) -> Unit): String = coroutineScope {
        val supervisor = keyFor("supervisor")
        val supervisorModel = modelFor("supervisor")
        progress("Supervisor: analysing request and defining work plan")
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            client.chat(supervisor.second, supervisorModel, listOf(
                ChatMessage("system", "You are KyroX Supervisor, an accountable lead engineer. Create a concise execution plan, identify risks, acceptance criteria, and specialist work packages. Do not claim tools were run."),
                ChatMessage("user", task)
            ), 2500)
        }
        val roles = buildList {
            add("implementation")
            if (task.contains(Regex("api|server|backend|database|network", RegexOption.IGNORE_CASE))) add("backend")
            if (task.contains(Regex("ui|design|screen|android|frontend", RegexOption.IGNORE_CASE))) add("ux")
            add("quality")
        }.distinct().take(3)
        val jobs = roles.map { role ->
            async {
                val assigned = keyFor(role)
                progress("Agent $role: assigned and running")
                val output = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    client.chat(assigned.second, modelFor(role), listOf(
                        ChatMessage("system", "You are the $role specialist in a coordinated software team. Work only on your scope. Return concrete implementation guidance, code or test cases as appropriate. Clearly label assumptions; never claim execution or file changes."),
                        ChatMessage("user", "Original task:\n$task\n\nSupervisor plan:\n$plan")
                    ), 3500)
                }
                AgentReport(role, output, assigned.first, modelFor(role))
            }
        }
        val reports = jobs.map { it.await() }
        progress("Supervisor: reviewing specialist reports and preparing final result")
        val reviewMessages = buildList {
            add(ChatMessage("system", "You are the accountable KyroX Supervisor. Integrate the plan and specialist reports into one coherent answer. Identify what is verified versus proposed. Never claim code was executed or tests passed unless evidence is present."))
            add(ChatMessage("user", "Task:\n$task\n\nPlan:\n$plan\n\nSpecialist reports:\n" +
                reports.joinToString("\n\n") { "### ${it.role}\n${it.output}" }))
        }
        val final = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            client.chat(supervisor.second, supervisorModel, reviewMessages, 5000)
        }
        buildString {
            appendLine("## Supervisor plan\n$plan")
            reports.forEach { appendLine("\n## ${it.role} agent\n${it.output}") }
            appendLine("\n## Supervisor review and delivery\n$final")
        }
    }
}
