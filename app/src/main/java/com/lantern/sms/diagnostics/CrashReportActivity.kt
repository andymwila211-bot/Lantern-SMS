package com.lantern.sms.diagnostics

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.lantern.sms.MainActivity

/**
 * Standalone `:crash` process activity using pure Android Views (zero Compose/Room/SQLCipher/Rust deps)
 * so it ALWAYS renders even when the main process fails during Application.onCreate().
 */
class CrashReportActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val summary = intent.getStringExtra(EXTRA_SUMMARY)
            ?: "Lantern SMS encountered an unexpected error and stopped."
        val report = intent.getStringExtra(EXTRA_REPORT)
            ?: CrashReporter.readLastCrash(this)
            ?: "No stack trace was saved."

        val dp = resources.displayMetrics.density
        fun px(v: Int): Int = (v * dp).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#FF0B0B0F"))
            setPadding(px(20), px(40), px(20), px(24))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val title = TextView(this).apply {
            text = "Lantern SMS stopped"
            setTextColor(Color.parseColor("#FFFF8A7A"))
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title)

        val summaryView = TextView(this).apply {
            text = summary
            setTextColor(Color.parseColor("#FFF3E9DA"))
            textSize = 15f
            setPadding(0, px(12), 0, px(16))
        }
        root.addView(summaryView)

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            setPadding(0, 0, 0, px(12))
        }

        val copyBtn = styledButton("Copy error", "#FFE5A456", "#FF1A1106") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Lantern SMS Crash Report", report))
            Toast.makeText(this, "Error report copied", Toast.LENGTH_SHORT).show()
        }
        buttonRow.addView(copyBtn, LinearLayout.LayoutParams(0, px(48), 1f).apply {
            marginEnd = px(8)
        })

        val restartBtn = styledButton("Restart", "#FF242B36", "#FFF3E9DA") {
            restartMainApp()
        }
        buttonRow.addView(restartBtn, LinearLayout.LayoutParams(0, px(48), 1f))
        root.addView(buttonRow)

        val lowerSummary = summary.lowercase()
        if (lowerSummary.contains("encrypted database") ||
            lowerSummary.contains("sqlcipher") ||
            lowerSummary.contains("database locked") ||
            lowerSummary.contains("database failed to open") ||
            lowerSummary.contains("database key") ||
            lowerSummary.contains("secure storage") ||
            lowerSummary.contains("keystore")) {
            val recoveryNotice = TextView(this).apply {
                text = "SECURE STORAGE RECOVERY\n\nLantern refused to open the message database without encryption and will not create a plaintext replacement. The existing database file is being preserved by this startup path. Do not clear app storage or uninstall the app: doing so may permanently destroy the encryption key needed to read existing messages. Keep this installation intact and save the diagnostic report for recovery support."
                setTextColor(Color.parseColor("#FFFFD7A8"))
                textSize = 13f
                setPadding(0, px(8), 0, px(16))
            }
            root.addView(recoveryNotice)
        }

        val label = TextView(this).apply {
            text = "Technical details (tap Copy error above to share):"
            setTextColor(Color.parseColor("#FFB3ABA0"))
            textSize = 12f
            setPadding(0, 0, 0, px(6))
        }
        root.addView(label)

        val traceBox = ScrollView(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF14161D"))
                cornerRadius = px(12).toFloat()
                setStroke(px(1), Color.parseColor("#33FFFFFF"))
            }
            setPadding(px(12), px(12), px(12), px(12))
        }

        val traceText = TextView(this).apply {
            text = report
            setTextColor(Color.parseColor("#FFE4DFD5"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        traceBox.addView(traceText)

        root.addView(
            traceBox,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)
    }

    private fun styledButton(
        label: String,
        bgHex: String,
        fgHex: String,
        onClick: () -> Unit
    ): Button {
        val r = 12f * resources.displayMetrics.density
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.parseColor(fgHex))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = r
            }
            setOnClickListener { onClick() }
        }
    }

    private fun restartMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(intent)
        finish()
    }

    companion object {
        const val EXTRA_REPORT = "extra_crash_report"
        const val EXTRA_SUMMARY = "extra_crash_summary"
    }
}
