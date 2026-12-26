package com.kyrox.agent.ai

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

data class AgentReport(val role: String, val output: String, val keySlot: Int, val model: String)

/** One Supervisor coordinates four fixed specialists and reviews all four reports. */
class Workforce(private val client: OpenRouterClient) {
    private val specialistRoles = listOf("implementation", "backend", "ux", "quality")

    suspend fun execute(
        task: String,
        keyFor: (String) -> Pair<Int, String>,
        modelFor: (String) -> String,
        progress: (String) -> Unit
    ): String = coroutineScope {
        val supervisor = keyFor("supervisor")
        val supervisorModel = modelFor("supervisor")
        progress("Supervisor: analysing request and defining work plan")
        val plan = withContext(Dispatchers.IO) {
            client.chat(supervisor.second, supervisorModel, listOf(
                ChatMessage("system", "You are KyroX Supervisor, an accountable lead engineer. Create a concise execution plan, identify risks, acceptance criteria, and exactly four specialist work packages: implementation, backend, ux and quality. Do not claim tools were run."),
                ChatMessage("user", task)
            ), 2500)
        }

        val jobs = specialistRoles.map { role ->
            async {
                val assigned = keyFor(role)
                val assignedModel = modelFor(role)
                progress("Agent $role: assigned and running")
                val output = withContext(Dispatchers.IO) {
                    client.chat(assigned.second, assignedModel, listOf(
                        ChatMessage("system", "You are the $role specialist in a five-member AI workforce. Work only on your scope. Return concrete implementation guidance, code or test cases as appropriate. Clearly label assumptions; never claim execution or file changes."),
                        ChatMessage("user", "Original task:\\n$task\\n\\nSupervisor plan:\\n$plan")
                    ), 3500)
                }
                AgentReport(role, output, assigned.first, assignedModel)
            }
        }
        val reports = jobs.map { it.await() }
        progress("Supervisor: reviewing all four specialist reports")
        val review = withContext(Dispatchers.IO) {
            client.chat(supervisor.second, supervisorModel, listOf(
                ChatMessage("system", "You are the accountable KyroX Supervisor. Integrate the plan and all four specialist reports into one coherent answer. Identify what is verified versus proposed. Never claim code was executed or tests passed unless evidence is present."),
                ChatMessage("user", "Task:\\n$task\\n\\nPlan:\\n$plan\\n\\nSpecialist reports:\\n" +
                    reports.joinToString("\\n\\n") { "### ${it.role}\\n${it.output}" })
            ), 5000)
        }
        buildString {
            appendLine("## SUPERVISOR PLAN\\n$plan")
            reports.forEach { appendLine("\\n## ${it.role.uppercase()} AGENT  •  KEY SLOT ${it.keySlot}\\n${it.output}") }
            appendLine("\\n## SUPERVISOR FINAL REVIEW\\n$review")
        }
    }
}
