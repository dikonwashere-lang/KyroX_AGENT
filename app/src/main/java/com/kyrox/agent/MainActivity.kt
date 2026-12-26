package com.kyrox.agent

import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.kyrox.agent.ai.OpenRouterClient
import com.kyrox.agent.ai.Workforce
import com.kyrox.agent.security.KeyVault
import com.kyrox.agent.runtime.WorkspaceTools
import com.kyrox.agent.runtime.ToolEvent
import com.kyrox.agent.runtime.ProotLinuxRuntime
import com.kyrox.agent.runtime.SharedFolderStorage
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
 private lateinit var vault:KeyVault
 private val client=OpenRouterClient()
 private lateinit var root:LinearLayout
 private lateinit var content:LinearLayout
 private lateinit var task:EditText
 private lateinit var model:EditText
 private lateinit var status:TextView
 private lateinit var result:TextView
 private lateinit var activityLog:TextView
 private lateinit var runButton:MaterialButton
 private val fields=mutableMapOf<Int,EditText>()
 private val events=mutableListOf<String>()
 private val prefs by lazy { getSharedPreferences("kyrox_ui",MODE_PRIVATE) }
 private val green=Color.rgb(117,224,99); private val bg=Color.rgb(8,13,11)
 private val panel=Color.rgb(17,25,21); private val muted=Color.rgb(151,169,157)
 private val white=Color.rgb(235,242,237); private val border=Color.rgb(39,57,46)
 private var filesPath="."
 private val folderPicker=registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
  if(uri!=null) {
   runCatching { contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
   prefs.edit().putString("shared_folder_uri",uri.toString()).apply()
   filesPath="."
   toast("Phone folder connected to KyroX")
   screen("Files")
  }
 }
 private fun sharedFolder():SharedFolderStorage? = prefs.getString("shared_folder_uri",null)?.let { runCatching { SharedFolderStorage(this,Uri.parse(it)) }.getOrNull() }
 private fun linuxRuntime()=ProotLinuxRuntime(this)
 private fun workspace()=WorkspaceTools(File(filesDir,"kyrox-workspace"),linuxRuntime(),sharedFolder())
 private val agents=listOf(Triple("Supervisor","◎","Planning · orchestration · final review"),Triple("Builder","⌘","Code and implementation"),Triple("Backend","◈","APIs · data · logic"),Triple("Designer","✳","UI · user experience"),Triple("QA Engineer","✓","Testing · review"))
 override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); vault=KeyVault(getSharedPreferences("secure_keys",MODE_PRIVATE)); shell(); screen("Overview") }

 private fun shell() {
  root=LinearLayout(this).apply { orientation=1; setBackgroundColor(bg) }
  val sc=ScrollView(this).apply { isFillViewport=true; setBackgroundColor(bg) }
  content=LinearLayout(this).apply { orientation=1; setPadding(dp(18),dp(20),dp(18),dp(28)) }
  sc.addView(content); root.addView(sc,LinearLayout.LayoutParams(-1,0,1f))
  val navScroll=HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled=false; setBackgroundColor(Color.rgb(12,19,15)) }
  val nav=LinearLayout(this).apply { orientation=0; setPadding(dp(8),dp(8),dp(8),dp(8)) }
  listOf("Overview","Agents","Files","Terminal","Activity","Models","Settings").forEach { label ->
   nav.addView(TextView(this).apply { text=label; textSize=12f; gravity=Gravity.CENTER; setPadding(dp(14),dp(12),dp(14),dp(12)); setTextColor(muted); background=shape(Color.TRANSPARENT,30); setOnClickListener { screen(label) } },LinearLayout.LayoutParams(-2,-2).apply { rightMargin=dp(5) })
  }
  navScroll.addView(nav); root.addView(navScroll); setContentView(root)
 }
 private fun screen(name:String) {
  content.removeAllViews()
  val head=LinearLayout(this).apply { orientation=0; gravity=Gravity.CENTER_VERTICAL }
  val brand=col(); brand.addView(t("KYROX / AGENT",22f,white,true)); brand.addView(t("YOUR PERSONAL AI WORKSPACE",9f,muted,true))
  head.addView(brand,LinearLayout.LayoutParams(0,-2,1f)); head.addView(pill("● ONLINE"))
  content.addView(head,p(bottom=dp(20))); content.addView(t(name.uppercase(),10f,green,true),p(bottom=dp(8)))
  when(name) {
   "Overview" -> overview()
   "Agents" -> agentsScreen()
   "Files" -> filesScreen()
   "Terminal" -> terminalScreen()
   "Activity" -> activityScreen()
   "Models" -> modelsScreen()
   else -> settingsScreen()
  }
  val nav=root.getChildAt(1) as HorizontalScrollView
  val row=nav.getChildAt(0) as LinearLayout
  for(i in 0 until row.childCount) { val v=row.getChildAt(i) as TextView; val active=v.text.toString()==name; v.setTextColor(if(active) green else muted); v.background=shape(if(active) Color.rgb(30,51,33) else Color.TRANSPARENT,30) }
 }
 private fun overview() {
  val hero=card(); val b=col()
  b.addView(t("Build something\nextraordinary.",29f,white,true))
  b.addView(t("One Supervisor. Four specialists. One shared free model. A workspace built to turn instructions into real file changes.",13f,muted).apply { setPadding(0,dp(9),0,dp(15)) })
  val badges=LinearLayout(this).apply { orientation=0 }; badges.addView(pill("5 AI AGENTS")); badges.addView(space(7)); badges.addView(pill("OPENROUTER")); badges.addView(space(7)); badges.addView(pill("LOCAL WORKSPACE"))
  b.addView(badges); put(hero,b); content.addView(hero,p(bottom=dp(18)))
  section("WORKSPACE OVERVIEW","Your system at a glance")
  val stats=LinearLayout(this).apply { orientation=0 }; stat(stats,"05","Agents"); stat(stats,"${vault.configuredSlots().size}/5","Keys"); stat(stats,"${events.size}","Events"); content.addView(stats,p(bottom=dp(18)))
  section("THE WORKFORCE","Meet your agents"); agents.forEach { agentRow(it.first,it.second,it.third) }
  section("NEW MISSION","What should your team do?")
  task=input("Describe a task, feature or project…").apply { minLines=4; gravity=Gravity.TOP }
  content.addView(task,p(bottom=dp(10))); runButton=btn("▶  RUN WORKFORCE",true) { runTask() }; content.addView(runButton,p(bottom=dp(10)))
  status=t("SYSTEM READY · ${vault.configuredSlots().size}/5 KEY SLOTS",11f,green,true); content.addView(status,p(bottom=dp(12)))
  section("MISSION CONTROL","Live agent output")
  activityLog=t(summary(),12f,muted); val log=card(); put(log,activityLog); content.addView(log,p(bottom=dp(10)))
  result=t("Workspace ready. Start a mission to see the Supervisor plan, specialist reports and final review.",13f,white)
  val out=card(); put(out,result); content.addView(out)
  content.addView(t(if(linuxRuntime().isInstalled()) "KYROX LINUX READY · Agents run commands inside the app-owned Ubuntu environment." else "KYROX LINUX NOT INSTALLED · Install the built-in Ubuntu environment from Terminal. No external terminal app is required.",10f,muted).apply { setPadding(0,dp(14),0,0) })
 }
 private fun agentsScreen() {
  section("FIVE AGENTS · ONE MODEL","The workforce")
  content.addView(t("Each agent has its own responsibility, but every request uses the exact same shared model ID.",13f,muted).apply { setPadding(0,0,0,dp(12)) })
  agents.forEachIndexed { i,a -> val c=card(); val b=col(); val r=LinearLayout(this).apply { orientation=0; gravity=Gravity.CENTER_VERTICAL }; r.addView(t(a.second,26f,green,true),LinearLayout.LayoutParams(dp(44),-2)); val info=col(); info.addView(t(a.first,16f,white,true)); info.addView(t(a.third,11f,muted)); r.addView(info,LinearLayout.LayoutParams(0,-2,1f)); r.addView(pill(if(i==0) "SUPERVISOR" else "SPECIALIST")); b.addView(r); b.addView(divider()); b.addView(t("SHARED MODEL · ${sharedModel()}",11f,green,true)); put(c,b); content.addView(c,p(bottom=dp(9))) }
 }
 private fun filesScreen() {
  section("PHONE WORKSPACE","Files shared with your agents")
  val storage=sharedFolder()
  val connected=storage!=null
  content.addView(t(if(connected) "Connected folder · Agent file tools can read and edit files here. Shell commands run in the private /workspace project folder." else "Connect your Android Internal storage/KyroX folder. Once connected, the Files tab and agent file tools use that same folder.",12f,muted).apply { setPadding(0,0,0,dp(10)) })
  content.addView(btn(if(connected) "CHANGE SHARED PHONE FOLDER" else "＋  CONNECT PHONE FOLDER",true) { folderPicker.launch(null) },p(bottom=dp(12)))
  if(storage!=null) {
   if(filesPath!=".") content.addView(btn("←  PARENT FOLDER",false) { filesPath=filesPath.substringBeforeLast('/',""); if(filesPath.isBlank()) filesPath="."; screen("Files") },p(bottom=dp(10)))
   content.addView(t("PHONE STORAGE / $filesPath",10f,green,true),p(bottom=dp(8)))
   val entries=runCatching { storage.list(filesPath) }.getOrElse {
    content.addView(t("Unable to list folder: ${it.message}",12f,Color.RED)); emptyList()
   }
   if(entries.isEmpty()) content.addView(t("This folder is empty.",13f,muted))
   entries.forEach { entry ->
    val c=card(); val row=LinearLayout(this).apply { orientation=0; gravity=Gravity.CENTER_VERTICAL }
    val info=col(); info.addView(t((if(entry.directory) "▰  " else "▤  ")+entry.name,13f,white,true)); info.addView(t(if(entry.directory) "Folder" else "${entry.size} bytes",10f,muted))
    row.addView(info,LinearLayout.LayoutParams(0,-2,1f))
    row.addView(btn(if(entry.directory) "OPEN" else "VIEW",false) {
     if(entry.directory) { filesPath=entry.path; screen("Files") }
     else { val preview=runCatching { storage.read(entry.path).take(20000) }.getOrElse { "Unable to preview: ${it.message}" }; val box=card(); put(box,t(preview,11f,white).apply { typeface=Typeface.MONOSPACE }); content.addView(box,0,p(bottom=dp(10))) }
    })
    put(c,row); content.addView(c,p(bottom=dp(7)))
   }
  } else {
   content.addView(t("After connecting the folder, agent file tools can list, read and write the selected phone folder. Linux shell commands currently use the separate app-private /workspace folder.",12f,muted))
   val local=File(filesDir,"kyrox-workspace")
   local.walkTopDown().filter { it.isFile }.take(50).forEach { file ->
    content.addView(t(file.relativeTo(local).path,12f,white),p(bottom=dp(5)))
   }
  }
 }
 private fun terminalScreen() {
   val runtime=linuxRuntime()
   val installed=runtime.isInstalled()
   section("KYROX LINUX ENVIRONMENT","Your own Linux development machine")
   content.addView(t(if(installed) "UBUNTU 24.04 ARM64 · INSTALLED" else "UBUNTU 24.04 ARM64 · NOT INSTALLED",11f,if(installed) green else muted,true),p(bottom=dp(8)))
   content.addView(t("KyroX downloads and manages its own Ubuntu filesystem inside app storage. The bundled PRoot engine runs Bash and Linux tools without the Termux app or Android root.",12f,muted).apply { setPadding(0,0,0,dp(12)) })
   if(!installed) {
    content.addView(btn("⬇  INSTALL KYROX LINUX",true) {
     val card=card(); val label=t("Preparing installer…",12f,white); put(card,label); content.addView(card,p(top=dp(10)))
     lifecycleScope.launch {
      val outcome=runCatching { withContext(Dispatchers.IO) { runtime.install { msg -> runOnUiThread { label.text=msg } } } }
      label.text=outcome.getOrElse { "INSTALL FAILED\n${it.message}" }
      if(outcome.isSuccess) { toast("KyroX Ubuntu installed"); screen("Terminal") }
     }
    },p(bottom=dp(10)))
   } else {
    content.addView(btn("INSTALL DEVELOPER TOOLCHAIN",true) {
     val card=card(); val label=t("Installing packages…",12f,white); put(card,label); content.addView(card,p(top=dp(10)))
     lifecycleScope.launch {
      val outcome=runCatching { withContext(Dispatchers.IO) { runtime.installDeveloperTools { msg -> runOnUiThread { label.text=msg } } } }
      label.text=outcome.getOrElse { "PACKAGE INSTALL FAILED\n${it.message}" }
     }
    },p(bottom=dp(10)))
   }
   val command=input("e.g. python3 --version or apt-get update").apply { setSingleLine(true); typeface=Typeface.MONOSPACE }
   content.addView(command,p(bottom=dp(8)))
   content.addView(btn("▶  RUN IN KYROX LINUX",installed) {
    val cmd=command.text.toString().trim()
    if(cmd.isBlank()) { command.error="Enter a command"; return@btn }
    val outputCard=card(); val outputText=t("Running in Ubuntu…",11f,white).apply { typeface=Typeface.MONOSPACE }; put(outputCard,outputText); content.addView(outputCard,p(top=dp(10)))
    lifecycleScope.launch {
     val output=runCatching { withContext(Dispatchers.IO) { runtime.execute("terminal",cmd) { event -> appendEvent(event) } } }.getOrElse { "ERROR: ${it.message}" }
     outputText.text="$ $cmd\n\n$output"
    }
   },p(bottom=dp(10)))
   content.addView(t("Default directory: /workspace (KyroX app-private project workspace). Use apt-get to install packages. Root is simulated inside this Linux guest only; Android remains unrooted.",10f,muted))
  }
 private fun activityScreen() { section("EXECUTION TRACE","Agent activity"); val c=card(); put(c,t(summary(),12f,white)); content.addView(c) }
 private fun modelsScreen() {
  section("OPENROUTER CONFIGURATION","One shared free model")
  val c=card(); val b=col(); b.addView(t("SHARED MODEL ID",10f,green,true))
  model=input("nvidia/nemotron-3-ultra-550b-a55b:free").apply { setSingleLine(true); setText((prefs.getString("shared_model", "nvidia/nemotron-3-ultra-550b-a55b:free") ?: "nvidia/nemotron-3-ultra-550b-a55b:free").let { if (it == "openrouter/free" || it == "nvidia/nemotron-3-super-120b-a12b") "nvidia/nemotron-3-ultra-550b-a55b:free" else it }) }; b.addView(model,p(top=dp(7),bottom=dp(8)))
  b.addView(t("Default: NVIDIA Nemotron 3 Ultra 550B A55B (Free). All five agents use this exact model ID; you can change it to another OpenRouter :free model.",11f,muted))
  b.addView(divider()); b.addView(t("ENCRYPTED API KEY SLOTS",10f,green,true)); b.addView(t("Each agent can use its own key. Empty specialist slots fall back to the Supervisor key. Keys are protected by Android Keystore AES-GCM.",11f,muted).apply { setPadding(0,dp(5),0,dp(9)) })
  val labels=listOf("Supervisor key","Builder key","Backend key","Designer key","QA Engineer key")
  for(i in 1..5) { val f=input(labels[i-1]).apply { inputType=129; setText(vault.get(i).orEmpty()) }; fields[i]=f; b.addView(f,p(bottom=dp(8))) }
  b.addView(btn("SAVE MODEL & ENCRYPTED KEYS",true) { saveConfig() },p(top=dp(8))); put(c,b); content.addView(c)
 }
 private fun settingsScreen() {
  section("PREFERENCES","Workspace settings"); val c=card(); val b=col()
  listOf("Encrypted API keys" to "Android Keystore · AES-GCM","Workspace" to "App-private kyrox-workspace","Agents" to "Supervisor + four parallel specialists","Model policy" to "NVIDIA Nemotron 3 Ultra · shared across all five agents","Shell" to "KyroX-owned Ubuntu ARM64 via PRoot","Linux runtime" to if(linuxRuntime().isInstalled()) "Ubuntu installed" else "Not installed","Browser automation" to "Web search enabled").forEach { b.addView(t(it.first,13f,white,true)); b.addView(t(it.second,11f,muted).apply { setPadding(0,dp(3),0,dp(10)) }) }
  put(c,b); content.addView(c); content.addView(btn("OPEN MODELS & API KEYS",false) { screen("Models") },p(top=dp(10)))
 }
 private fun runTask() {
  val prompt=task.text.toString().trim(); if(prompt.isBlank()) { task.error="Describe your mission first"; return }
  saveConfig()
  if(vault.get(1).isNullOrBlank()) { status.text="ADD SUPERVISOR KEY FIRST"; screen("Models"); return }
  if(!linuxRuntime().isInstalled()) { status.text="INSTALL KYROX LINUX FIRST"; screen("Terminal"); toast("Install the built-in Ubuntu environment before running agents"); return }
  val shared=sharedModel(); runButton.isEnabled=false; events.clear(); activityLog.text="Starting Supervisor…"; result.text="Supervisor is preparing your mission…"
  lifecycleScope.launch {
   try {
    val slots=mapOf("supervisor" to 1,"implementation" to 2,"backend" to 3,"ux" to 4,"quality" to 5)
    val output=Workforce(client).execute(prompt,keyFor={ role -> val wanted=slots[role] ?: 1; val slot=if(vault.get(wanted).isNullOrBlank()) 1 else wanted; slot to (vault.get(slot) ?: error("Missing Supervisor key")) },modelFor={ shared },tools=workspace(),progress={ msg -> runOnUiThread { status.text=msg.uppercase() } },onToolEvent={ appendEvent(it) })
    result.text=output; status.text="MISSION COMPLETE · REVIEW TEAM OUTPUT"
   } catch(e:Exception) { status.text="MISSION FAILED"; result.text="Check your OpenRouter key, model ID and connection.\n\n${e.message ?: "Unknown error"}" }
   finally { runButton.isEnabled=true }
  }
 }
 private fun appendEvent(e:ToolEvent) { val line="[ ${e.agent.uppercase()} ] ${e.kind}: ${e.detail}"+(e.exitCode?.let { " · EXIT $it" } ?: "")+(if(e.output.isBlank()) "" else "\n"+e.output.take(600)); events.add(line); runOnUiThread { if(::activityLog.isInitialized) activityLog.text=summary() } }
 private fun summary()=if(events.isEmpty()) "LIVE ACTIVITY\nNo agent actions yet." else "LIVE ACTIVITY · ${events.size} EVENTS\n\n"+events.takeLast(60).asReversed().joinToString("\n\n")
 private fun sharedModel():String { val saved=prefs.getString("shared_model","nvidia/nemotron-3-ultra-550b-a55b:free") ?: "nvidia/nemotron-3-ultra-550b-a55b:free"; val current=if(::model.isInitialized) model.text.toString().trim() else saved; return when { current.isBlank() || current=="openrouter/free" || current=="nvidia/nemotron-3-super-120b-a12b" || current=="nvidia/nemotron-3-super-120b-a12b:free" -> "nvidia/nemotron-3-ultra-550b-a55b:free"; else -> current } }
 private fun saveConfig() { prefs.edit().putString("shared_model",sharedModel()).apply(); for(i in 1..5) fields[i]?.let { vault.put(i,it.text.toString().trim()) }; if(::status.isInitialized) status.text="CONFIGURATION SAVED · ${vault.configuredSlots().size}/5 KEYS"; toast("Configuration saved") }
 private fun agentRow(n:String,ic:String,d:String) { val c=card(); val r=LinearLayout(this).apply { orientation=0; gravity=Gravity.CENTER_VERTICAL }; r.addView(t(ic,24f,green,true),LinearLayout.LayoutParams(dp(42),-2)); val info=col(); info.addView(t(n,14f,white,true)); info.addView(t(d,11f,muted)); info.addView(t("SHARED FREE MODEL",9f,green,true)); r.addView(info); put(c,r); content.addView(c,p(bottom=dp(8))) }
 private fun stat(row:LinearLayout,v:String,l:String) { val c=card(); val b=col(); b.addView(t(v,22f,green,true)); b.addView(t(l,10f,muted)); put(c,b); row.addView(c,LinearLayout.LayoutParams(0,-2,1f).apply { rightMargin=dp(6) }) }
 private fun section(k:String,s:String) { content.addView(t(k,9f,green,true),p(top=dp(9),bottom=dp(4))); content.addView(t(s,19f,white,true),p(bottom=dp(10))) }
 private fun col()=LinearLayout(this).apply { orientation=1 }
 private fun card()=MaterialCardView(this).apply { setCardBackgroundColor(panel); radius=dp(18).toFloat(); cardElevation=0f; strokeWidth=dp(1); setStrokeColor(border); addView(col().apply { setPadding(dp(15),dp(15),dp(15),dp(15)) },android.widget.FrameLayout.LayoutParams(-1,-2)) }
 private fun put(c:MaterialCardView,v:View) { (c.getChildAt(0) as LinearLayout).addView(v) }
 private fun t(s:String,size:Float,color:Int,bold:Boolean=false)=TextView(this).apply { text=s; textSize=size; setTextColor(color); includeFontPadding=false; if(bold) typeface=Typeface.create("sans-serif-medium",0); setLineSpacing(dp(2).toFloat(),1f) }
 private fun input(h:String)=EditText(this).apply { hint=h; setHintTextColor(muted); setTextColor(white); textSize=13f; maxLines=8; background=shape(Color.rgb(10,17,13),12).apply { setStroke(dp(1),Color.rgb(48,70,55)) }; setPadding(dp(13),dp(12),dp(13),dp(12)) }
 private fun btn(s:String,primary:Boolean,action:()->Unit)=MaterialButton(this).apply { text=s; textSize=12f; cornerRadius=dp(12); setTextColor(if(primary) Color.rgb(5,15,8) else green); backgroundTintList=android.content.res.ColorStateList.valueOf(if(primary) green else Color.rgb(22,32,26)); setOnClickListener { action() } }
 private fun pill(s:String)=t(s,9f,green,true).apply { background=shape(Color.rgb(27,48,31),30); setPadding(dp(9),dp(7),dp(9),dp(7)) }
 private fun divider()=View(this).apply { setBackgroundColor(border); layoutParams=LinearLayout.LayoutParams(-1,dp(1)).apply { topMargin=dp(12); bottomMargin=dp(12) } }
 private fun shape(c:Int,r:Int)=GradientDrawable().apply { setColor(c); cornerRadius=dp(r).toFloat() }
 private fun space(w:Int)=View(this).apply { layoutParams=LinearLayout.LayoutParams(dp(w),1) }
 private fun p(top:Int=0,bottom:Int=0)=LinearLayout.LayoutParams(-1,-2).apply { topMargin=top; bottomMargin=bottom }
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
}
