package com.hikari.pocketcompanion.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.service.OverlayService

class ChatInputActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat_input)

        // Dialog chat sengaja diletakkan lebih ke bawah, bukan di tengah layar.
        window?.let { w ->
            w.attributes = w.attributes.apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                x = 0
                y = -(110 * resources.displayMetrics.density).toInt()
                dimAmount = 0.35f
                flags = flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            }
        }

        val input = findViewById<EditText>(R.id.inputMessage)
        val btnSend = findViewById<Button>(R.id.btnSend)
        val btnCancel = findViewById<Button>(R.id.btnCancel)

        btnCancel.setOnClickListener { finish() }
        btnSend.setOnClickListener { send(input.text?.toString().orEmpty()) }

        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                send(input.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }
    }

    private fun send(text: String) {
        val msg = text.trim()
        if (msg.isEmpty()) return
        val intent = Intent(this, OverlayService::class.java).apply {
            action = OverlayService.ACTION_CHAT
            putExtra(OverlayService.EXTRA_CHAT_MESSAGE, msg)
        }
        startService(intent)
        finish()
    }
}
