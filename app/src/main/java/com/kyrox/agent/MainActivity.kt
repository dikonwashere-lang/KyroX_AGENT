package com.kyrox.agent

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.kyrox.agent.ai.OpenRouterClient
import com.kyrox.agent.ai.Workforce
import com.kyrox.agent.security.KeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private lateinit var vault: KeyVault
    private val client = OpenRouterClient()
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var task: EditText
    private lateinit var key1: EditText
    private lateinit var key2: EditText
    private lateinit var model: EditText
    private lateinit var runButton: MaterialButton
    private val green = 0xFF75E063.toInt()
    private val rootBackgroundColor = 0xFF0B120E.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = KeyVault(getSharedPreferences("secure_keys", MODE_PRIVATE))
        buildUi()
        key1.setText(vault.get(1).orEmpty())
        key2.setText(vault.get(2).orEmpty())
        status.text = "Ready • ${vault.configuredSlots().size} encrypted key slot(s)"
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(22, 26, 22, 18)
            setBackgroundColor(rootBackgroundColor)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            text = "KYROX  /  AGENT"; textSize = 24f; setTextColor(green); letterSpacing = .12f
        }
        content.addView(title)
        content.addView(label("Personal multi-agent AI workforce"))
        content.addView(label("OPENROUTER CONFIGURATION"))
        key1 = field("OpenRouter key slot 1 (Supervisor)")
        key2 = field("OpenRouter key slot 2 (Specialists)")
        key1.inputType = 129; key2.inputType = 129
        content.addView(key1); content.addView(key2)
        model = field("Model ID")
        model.setText("nvidia/nemotron-3-super-120b-a12b")
        content.addView(model)
        val save = button("SAVE ENCRYPTED KEYS") { saveKeys() }
        content.addView(save)
        content.addView(label("NEW TASK"))
        task = field("Describe what you want the agent team to do")
        task.minLines = 4; task.gravity = Gravity.TOP
        content.addView(task)
        runButton = button("RUN SUPERVISOR + AGENTS") { runTask() }
        content.addView(runButton)
        status = label("Waiting for configuration")
        content.addView(status)
        content.addView(label("WORKSPACE OUTPUT"))
        result = label("Your plan, agent reports and Supervisor review will appear here.")
        result.textSize = 13f
        content.addView(result)
        content.addView(label("RUNTIME NOTE"))
        content.addView(label("The managed Linux/proot runtime and browser automation are not included in this first build yet. This app currently runs the cloud agent workflow through OpenRouter."))
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text; textSize = 14f; setTextColor(0xFFE4ECE5.toInt())
        setPadding(0, 12, 0, 12)
    }
    private fun field(hintText: String) = EditText(this).apply {
        hint = hintText; setHintTextColor(0xFF8A998D.toInt()); setTextColor(-1)
        setSingleLine(false); textSize = 14f
        setPadding(14, 12, 14, 12)
        backgroundTintList = android.content.res.ColorStateList.valueOf(green)
    }
    private fun button(text: String, action: () -> Unit) = MaterialButton(this).apply {
        this.text = text; setTextColor(0xFF071008.toInt()); setBackgroundColor(green)
        setOnClickListener { action() }
    }

    private fun saveKeys() {
        vault.put(1, key1.text.toString().trim())
        vault.put(2, key2.text.toString().trim())
        status.text = "Saved securely • slots: ${vault.configuredSlots().joinToString().ifBlank { "none" }}"
        Toast.makeText(this, "Keys encrypted with Android Keystore", Toast.LENGTH_SHORT).show()
    }

    private fun runTask() {
        val prompt = task.text.toString().trim()
        if (prompt.isBlank()) { task.error = "Enter a task first"; return }
        saveKeys()
        if (vault.configuredSlots().isEmpty()) { status.text = "Add an OpenRouter API key first"; return }
        runButton.isEnabled = false
        result.text = ""
        lifecycleScope.launch {
            try {
                val workforce = Workforce(client)
                val output = workforce.execute(prompt,
                    keyFor = { role ->
                        val slot = if (role == "supervisor") 1 else if (vault.get(2) != null) 2 else 1
                        slot to (vault.get(slot) ?: error("Missing API key slot $slot"))
                    },
                    modelFor = { model.text.toString().trim().ifBlank { "nvidia/nemotron-3-super-120b-a12b" } },
                    progress = { message -> runOnUiThread { status.text = message } })
                result.text = output
                status.text = "Run finished • review output and verify generated work"
            } catch (e: Exception) {
                status.text = "Run failed: ${e.message ?: "Unknown error"}"
            } finally { runButton.isEnabled = true }
        }
    }
}
