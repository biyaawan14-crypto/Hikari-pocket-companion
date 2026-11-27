package com.hikari.pocketcompanion.ui

import android.content.Intent
import android.os.Bundle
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
