package com.hikari.pocketcompanion.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.HybridBrain
import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.MessageSender
import com.hikari.pocketcompanion.util.OverlayPrefs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Chat teks sederhana.
 * Otak AI: Termux AI Agent lewat HybridBrain (bukan API key/endpoint Hikari).
 */
class ChatActivity : AppCompatActivity() {

    private val history = mutableListOf<CompanionMessage>()
    private val hybridBrain by lazy { HybridBrain(this) }
    private var replyJob: Job? = null

    private lateinit var messagesContainer: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var chatInput: EditText
    private lateinit var sendButton: Button
    private lateinit var connectionStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat)

        messagesContainer = findViewById(R.id.chatMessages)
        chatScroll = findViewById(R.id.chatScroll)
        chatInput = findViewById(R.id.chatInput)
        sendButton = findViewById(R.id.sendButton)
        connectionStatus = findViewById(R.id.connectionStatus)

        addMessage("Hai! Aku Hikari. Yuk ngobrol denganku! :)", MessageSender.HIKARI)

        sendButton.setOnClickListener { sendMessage() }

        chatInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage()
                true
            } else false
        }
    }

    private fun sendMessage() {
        val message = chatInput.text.toString().trim()
        if (message.isEmpty() || !sendButton.isEnabled) return

        chatInput.text.clear()

        history.add(CompanionMessage(message, MessageSender.USER))
        addMessage(message, MessageSender.USER)

        sendButton.isEnabled = false
        connectionStatus.text = "Hikari sedang berpikir..."

        replyJob?.cancel()
        replyJob = lifecycleScope.launch {
            try {
                val stats = OverlayPrefs.getStats(this@ChatActivity)
                val response = hybridBrain.respond(message, history.toList(), stats)
                history.add(CompanionMessage(response.text, MessageSender.HIKARI))
                addMessage(response.text, MessageSender.HIKARI)
                connectionStatus.text = when {
                    response.source == "AI Termux" -> "Terhubung ke AI Agent Termux"
                    hybridBrain.lastAiError != null -> "Mode lokal (${hybridBrain.lastAiError})"
                    else -> "Mode lokal"
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val errorMessage = "Maaf, Hikari lagi bingung sebentar. Coba lagi ya."
                addMessage(errorMessage, MessageSender.HIKARI)
                connectionStatus.text = "AI belum terhubung"
            } finally {
                sendButton.isEnabled = true
            }
        }
    }

    private fun addMessage(text: String, sender: MessageSender) {
        val bubble = TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(16, 12, 16, 12)
            background = GradientDrawable().apply {
                cornerRadius = 28f
                setColor(
                    if (sender == MessageSender.USER)
                        Color.rgb(105, 75, 165)
                    else Color.rgb(48, 43, 65)
                )
            }
        }

        val params = LinearLayout.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.82f).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = if (sender == MessageSender.USER)
                Gravity.END else Gravity.START
            setMargins(4, 6, 4, 6)
        }

        messagesContainer.addView(bubble, params)
        chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    override fun onDestroy() {
        replyJob?.cancel()
        super.onDestroy()
    }
}
