package com.kyrox.agent.ai

import com.kyrox.agent.runtime.ToolEvent
import com.kyrox.agent.runtime.WorkspaceTools
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject

data class AgentReport(val role:String,val output:String,val keySlot:Int,val model:String)

/** All five agents are forced to use one shared model identifier. */
class Workforce(private val client:OpenRouterClient) {
 private val specialistRoles=listOf("implementation","backend","ux","quality")
 suspend fun execute(task:String,keyFor:(String)->Pair<Int,String>,modelFor:(String)->String,tools:WorkspaceTools,progress:(String)->Unit,onToolEvent:(ToolEvent)->Unit):String=coroutineScope {
  val supervisor=keyFor("supervisor")
  val sharedModel=modelFor("supervisor").ifBlank { "nvidia/nemotron-3-super-120b-a12b:free" }
  progress("Supervisor: planning with shared model $sharedModel")
  val plan=withContext(Dispatchers.IO) { client.chat(supervisor.second,sharedModel,listOf(ChatMessage("system","You are KyroX Supervisor. Plan a real software task and define four specialist work packages: implementation, backend, ux and quality. Be honest about what can be executed."),ChatMessage("user",task)),2500) }
  val jobs=specialistRoles.map { role -> async {
   val assigned=keyFor(role)
   progress("Agent $role: starting · shared model")
   val report=runAgent(role,task,plan,assigned.second,sharedModel,tools,onToolEvent)
   AgentReport(role,report,assigned.first,sharedModel)
  } }
  val reports=jobs.map { it.await() }
  progress("Supervisor: reviewing reports with shared model")
  val review=withContext(Dispatchers.IO) { client.chat(supervisor.second,sharedModel,listOf(ChatMessage("system","You are the accountable KyroX Supervisor. Review actual tool activity and reports. Distinguish changed files and command results from suggestions. Never claim a test passed unless a command exit code confirms it."),ChatMessage("user","Task:\n$task\n\nPlan:\n$plan\n\nReports:\n"+reports.joinToString("\n\n") { "### ${it.role}\n${it.output}" })),5000) }
  buildString { appendLine("## SUPERVISOR PLAN · $sharedModel\n$plan"); reports.forEach { appendLine("\n## ${it.role.uppercase()} · KEY SLOT ${it.keySlot} · SHARED MODEL\n${it.output}") }; appendLine("\n## SUPERVISOR FINAL REVIEW\n$review") }
 }
 private suspend fun runAgent(role:String,task:String,plan:String,key:String,model:String,tools:WorkspaceTools,emit:(ToolEvent)->Unit):String=withContext(Dispatchers.IO) {
  val messages=mutableListOf(ChatMessage("system","""You are the $role specialist in KyroX Agent. You have REAL tools in the KyroX project workspace, which may be a user-granted Android folder. Do not claim work unless you actually use tools.
For each action, respond with exactly one JSON object and no markdown:
{"type":"tool_call","tool":"list_files","path":"."}
{"type":"tool_call","tool":"read_file","path":"relative/path"}
{"type":"tool_call","tool":"write_file","path":"relative/path","content":"complete file content"}
{"type":"tool_call","tool":"run_command","command":"pwd"}
{"type":"tool_call","tool":"web_search","query":"latest Android PRoot documentation","limit":6}
When finished, respond {"type":"final","content":"your honest report"}.
Tools: list_files, read_file, write_file, run_command, web_search. Use web_search whenever current facts, library docs, APIs, package versions, troubleshooting or external research are needed. Cite source URLs in your report and distinguish search snippets from verified page contents. ${if(tools.hasLinuxRuntime) "KYROX LINUX READY: run_command executes inside the app-owned Ubuntu ARM64 root filesystem through the bundled PRoot engine. You have simulated root inside the guest and may use apt-get, Bash, Python, Git, Node.js, compilers, pipes, redirects, scripts and shell operators. Install missing dependencies with apt-get when required. This is not Android root." else "KYROX LINUX NOT INSTALLED: do not pretend arbitrary commands ran. Ask the user to install the built-in Ubuntu environment from Terminal before attempting shell work."} File tools use KyroX workspace storage; shell commands run in /workspace, backed by the same app-private workspace directory. Android SAF-connected folders are accessed by file tools only and are not directly mounted into the Linux guest yet. Do not overwrite existing files without reading them first. Work only within your assigned scope. Your scope: $role."""),
   ChatMessage("user","User task:\n$task\n\nSupervisor plan:\n$plan\n\nInspect the workspace first, then do your assigned work."))
  val transcript=StringBuilder()
  repeat(8) { step ->
   val raw=client.chat(key,model,messages,3500).trim()
   val parsed=runCatching { JSONObject(raw) }.getOrNull()
   if(parsed==null) { transcript.append(raw); return@withContext transcript.toString() }
   when(parsed.optString("type")) {
    "tool_call" -> { val name=parsed.optString("tool"); val summary=if(name=="run_command") parsed.optString("command") else parsed.optString("path","."); emit(ToolEvent(role,"REQUEST","$name: $summary","Agent requested tool action")); val output=tools.execute(role,parsed,emit); messages.add(ChatMessage("assistant",raw)); messages.add(ChatMessage("user","TOOL RESULT for $name:\n$output\nContinue or return final JSON.")); transcript.appendLine("$name: $summary") }
    "final" -> { transcript.append(parsed.optString("content")); return@withContext transcript.toString() }
    else -> { transcript.append(raw); return@withContext transcript.toString() }
   }
   if(step==7) transcript.append("\nTool-call limit reached.")
  }
  transcript.toString()
 }
}
