package com.kyrox.agent

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.kyrox.agent.ai.OpenRouterClient
import com.kyrox.agent.ai.Workforce
import com.kyrox.agent.security.KeyVault
import com.kyrox.agent.runtime.WorkspaceTools
import com.kyrox.agent.runtime.ToolEvent
import java.io.File
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var vault: KeyVault
    private val client = OpenRouterClient()
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var activityLog: TextView
    private val activityLines = mutableListOf<String>()
    private lateinit var task: EditText
    private lateinit var model: EditText
    private lateinit var runButton: MaterialButton
    private val keyFields = mutableMapOf<Int, EditText>()
    private val green = Color.rgb(117, 224, 99)
    private val bg = Color.rgb(8, 13, 11)
    private val panel = Color.rgb(17, 25, 21)
    private val muted = Color.rgb(151, 169, 157)
    private val white = Color.rgb(235, 242, 237)
    private data class Agent(val name: String, val icon: String, val detail: String)
    private val agents = listOf(
        Agent("Builder", "⌘", "Code and implementation"),
        Agent("Backend", "◈", "APIs, data and logic"),
        Agent("Designer", "✳", "UI and user experience"),
        Agent("QA Engineer", "✓", "Testing and review")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = KeyVault(getSharedPreferences("secure_keys", MODE_PRIVATE))
        buildUi()
        for (slot in 1..5) keyFields[slot]?.setText(vault.get(slot).orEmpty())
        status.text = "SYSTEM READY  •  ${vault.configuredSlots().size}/5 KEY SLOTS"
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(bg); clipToPadding = false }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(36))
        }
        scroll.addView(page)
        val brand = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        brand.addView(txt("KYROX", 29f, green, true).apply { letterSpacing = .16f })
        brand.addView(txt("  /  AGENT", 19f, white, true))
        page.addView(brand)
        page.addView(txt("YOUR PERSONAL AI WORKFORCE", 11f, muted, true).apply { letterSpacing = .14f; setPadding(0, dp(5), 0, dp(18)) })

        val hero = card()
        val heroBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heroBody.addView(txt("One mission.\nFive minds. One result.", 27f, white, true))
        heroBody.addView(txt("A Supervisor coordinates four specialists to plan, execute and review your work.", 14f, muted).apply { setPadding(0, dp(8), 0, dp(15)) })
        val badges = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        badges.addView(pill("1 SUPERVISOR"))
        badges.addView(space(8))
        badges.addView(pill("4 SPECIALISTS"))
        heroBody.addView(badges)
        put(hero, heroBody)
        page.addView(hero, params(bottom = 22))

        section(page, "01", "THE WORKFORCE", "Your specialist team")
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (i in agents.indices step 2) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(agentCard(agents[i]), LinearLayout.LayoutParams(0, dp(128), 1f))
            row.addView(space(10))
            row.addView(agentCard(agents[i + 1]), LinearLayout.LayoutParams(0, dp(128), 1f))
            grid.addView(row, params(bottom = 10))
        }
        page.addView(grid, params(bottom = 22))

        section(page, "02", "INTELLIGENCE", "Connect OpenRouter")
        val config = card()
        val configBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        configBody.addView(txt("ENCRYPTED API KEY SLOTS", 11f, green, true))
        configBody.addView(txt("Give each specialist a separate key, or leave it blank to use the Supervisor key.", 13f, muted).apply { setPadding(0, dp(5), 0, dp(8)) })
        val hints = listOf("Supervisor key", "Builder agent key", "Backend agent key", "Designer agent key", "QA Engineer agent key")
        for (slot in 1..5) {
            val f = input(hints[slot - 1]).apply { inputType = 129 }
            keyFields[slot] = f
            configBody.addView(f, params(bottom = 8))
        }
        configBody.addView(txt("MODEL ID", 11f, green, true).apply { setPadding(0, dp(6), 0, dp(5)) })
        model = input("OpenRouter model ID").apply { setText("nvidia/nemotron-3-super-120b-a12b") }
        configBody.addView(model)
        configBody.addView(button("SAVE ENCRYPTED CONFIGURATION", false) { saveKeys() }, params(top = 10))
        put(config, configBody)
        page.addView(config, params(bottom = 22))

        section(page, "03", "NEW MISSION", "What should your team do?")
        task = input("Describe your task, goal or project…").apply {
            minLines = 4
            gravity = Gravity.TOP
            setPadding(dp(15), dp(14), dp(15), dp(14))
        }
        page.addView(task, params(bottom = 12))
        runButton = button("▶   RUN WORKFORCE", true) { runTask() }
        page.addView(runButton, params(bottom = 12))
        status = txt("SYSTEM READY", 12f, green, true).apply { letterSpacing = .06f }
        page.addView(status, params(bottom = 22))

        section(page, "04", "MISSION CONTROL", "Plans · agent reports · final review")
        val output = card()
        activityLog = txt("LIVE ACTIVITY\nNo agent actions yet.", 12f, muted)
        put(output, activityLog)
        result = txt("Your workspace is ready.\n\nDescribe a mission above and the Supervisor will coordinate all four specialists. Their reports and the final review will appear here.", 14f, white)
        put(output, result)
        page.addView(output, params(bottom = 20))
        page.addView(txt("KYROX AGENT  •  CLOUD WORKFORCE BUILD\nLinux runtime and browser automation are still in development.", 11f, muted))
        setContentView(scroll)
    }

    private fun section(parent: LinearLayout, n: String, title: String, sub: String) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(txt(n, 12f, green, true).apply { setPadding(0, 0, dp(10), 0) })
        row.addView(txt(title, 12f, white, true).apply { letterSpacing = .12f })
        parent.addView(row)
        parent.addView(txt(sub, 19f, white, true).apply { setPadding(0, dp(4), 0, dp(12)) })
    }

    private fun agentCard(agent: Agent): View {
        val c = card()
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(txt(agent.icon, 23f, green, true))
        body.addView(txt(agent.name, 15f, white, true).apply { setPadding(0, dp(4), 0, dp(3)) })
        body.addView(txt(agent.detail, 11f, muted))
        put(c, body)
        return c
    }

    private fun card() = MaterialCardView(this).apply {
        setCardBackgroundColor(panel)
        radius = dp(19).toFloat()
        cardElevation = 0f
        strokeWidth = dp(1)
        setStrokeColor(Color.rgb(39, 57, 46))
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }, android.widget.FrameLayout.LayoutParams(-1, -2))
    }
    private fun put(card: MaterialCardView, view: View) { (card.getChildAt(0) as LinearLayout).addView(view) }
    private fun txt(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); includeFontPadding = false
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setLineSpacing(dp(2).toFloat(), 1f)
    }
    private fun input(hintText: String) = EditText(this).apply {
        hint = hintText; setHintTextColor(muted); setTextColor(white); textSize = 14f
        setSingleLine(false); maxLines = 8
        background = GradientDrawable().apply {
            setColor(Color.rgb(10, 17, 13)); cornerRadius = dp(12).toFloat()
            setStroke(dp(1), Color.rgb(48, 70, 55))
        }
        setPadding(dp(14), dp(13), dp(14), dp(13))
    }
    private fun button(label: String, primary: Boolean, action: () -> Unit) = MaterialButton(this).apply {
        text = label; textSize = 14f; letterSpacing = .04f; cornerRadius = dp(13)
        setTextColor(if (primary) Color.rgb(5, 15, 8) else green)
        backgroundTintList = android.content.res.ColorStateList.valueOf(if (primary) green else Color.rgb(31, 47, 35))
        setOnClickListener { action() }
    }
    private fun pill(value: String) = txt(value, 10f, green, true).apply {
        background = GradientDrawable().apply { setColor(Color.rgb(27, 48, 31)); cornerRadius = dp(30).toFloat() }
        setPadding(dp(10), dp(7), dp(10), dp(7))
    }
    private fun space(width: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(width), 1) }
    private fun params(top: Int = 0, bottom: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = dp(top); bottomMargin = dp(bottom)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun saveKeys() {
        for (slot in 1..5) vault.put(slot, keyFields[slot]?.text?.toString()?.trim().orEmpty())
        status.text = "CONFIGURATION SAVED  •  ${vault.configuredSlots().size}/5 ENCRYPTED SLOTS"
        Toast.makeText(this, "Keys encrypted with Android Keystore", Toast.LENGTH_SHORT).show()
    }

    private fun appendActivity(event: ToolEvent) {
        val line = buildString {
            append("[${event.agent.uppercase()}] ${event.kind}: ${event.detail}")
            if (event.exitCode != null) append("  •  EXIT ${event.exitCode}")
            if (event.output.isNotBlank()) append("\\n${event.output.take(700)}")
        }
        activityLines.add(line)
        activityLog.text = "LIVE ACTIVITY  •  ${activityLines.size} EVENTS\\n\\n" + activityLines.takeLast(35).joinToString("\\n\\n")\n    }\n\n    private fun runTask() {
        val prompt = task.text.toString().trim()
        if (prompt.isBlank()) { task.error = "Describe your mission first"; return }
        saveKeys()
        if (vault.get(1).isNullOrBlank()) { status.text = "ADD YOUR SUPERVISOR OPENROUTER KEY FIRST"; return }
        runButton.isEnabled = false
        activityLines.clear()
        activityLog.text = "LIVE ACTIVITY\\nWaiting for agent actions…"
        result.text = "Supervisor is preparing your mission…"
        lifecycleScope.launch {
            try {
                val slotMap = mapOf("supervisor" to 1, "implementation" to 2, "backend" to 3, "ux" to 4, "quality" to 5)
                val output = Workforce(client).execute(prompt,
                    keyFor = { role ->
                        val wanted = slotMap[role] ?: 1
                        val selected = if (!vault.get(wanted).isNullOrBlank()) wanted else 1
                        selected to (vault.get(selected) ?: error("Missing Supervisor API key"))
                    },
                    modelFor = { model.text.toString().trim().ifBlank { "nvidia/nemotron-3-super-120b-a12b" } },
                    tools = WorkspaceTools(File(filesDir, "kyrox-workspace")),
                    progress = { message -> runOnUiThread { status.text = message.uppercase() } },
                    onToolEvent = { event -> runOnUiThread { appendActivity(event) } })
                result.text = output
                status.text = "MISSION COMPLETE  •  REVIEW TEAM OUTPUT"
            } catch (e: Exception) {
                status.text = "MISSION FAILED  •  ${e.message ?: "UNKNOWN ERROR"}"
                result.text = "Check your API key, model ID and network connection.\n\n${e.message ?: "Unknown error"}"
            } finally { runButton.isEnabled = true }
        }
    }
}
