package com.hikari.pocketcompanion.service

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.RuleBasedBrain
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.MessageSender
import com.hikari.pocketcompanion.ui.ChatInputActivity
import com.hikari.pocketcompanion.util.NotificationHelper
import com.hikari.pocketcompanion.util.OverlayPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Foreground service yang menampilkan overlay karakter.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_START = "com.hikari.pocketcompanion.action.START_OVERLAY"
        const val ACTION_STOP = "com.hikari.pocketcompanion.action.STOP_OVERLAY"
        const val ACTION_CHAT = "com.hikari.pocketcompanion.action.CHAT"
        const val EXTRA_CHAT_MESSAGE = "extra_chat_message"

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val brain = RuleBasedBrain()
    private val history = mutableListOf<CompanionMessage>()

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopOverlay()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CHAT -> {
                val msg = intent.getStringExtra(EXTRA_CHAT_MESSAGE).orEmpty()
                if (msg.isNotBlank()) handleUserMessage(msg)
            }
            else -> startOverlay()
        }
        return START_STICKY
    }

    private fun startOverlay() {
        startForeground(
            NotificationHelper.notificationId(),
            NotificationHelper.buildOverlayNotification(this)
        )
        isRunning = true

        if (overlayView != null) return

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val inflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater
        val view = inflater.inflate(R.layout.overlay_character, null)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = OverlayPrefs.getX(this@OverlayService, 100)
            y = OverlayPrefs.getY(this@OverlayService, 300)
        }

        bindOverlayActions(view)
        attachDrag(view, params)

        val bubble = view.findViewById<TextView>(R.id.characterBubble)
        bubble.text = OverlayPrefs.getLastMessage(this)

        overlayView = view
        layoutParams = params
        windowManager?.addView(view, params)
    }

    private fun bindOverlayActions(view: View) {
        val bubble = view.findViewById<TextView>(R.id.characterBubble)
        val close = view.findViewById<TextView>(R.id.btnCloseOverlay)
        val chat = view.findViewById<Button>(R.id.btnChat)
        val anim = view.findViewById<Button>(R.id.btnIdle)
        val character = view.findViewById<View>(R.id.characterImage)

        close.setOnClickListener {
            stopOverlay()
            stopSelf()
        }

        chat.setOnClickListener {
            val i = Intent(this, ChatInputActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(i)
        }

        anim.setOnClickListener {
            playIdleAnimation(character)
            bubble.text = "Hehe~ aku lagi gerak!"
        }

        character.setOnClickListener {
            handleUserMessage("Halo Hikari")
        }
    }

    private fun handleUserMessage(text: String) {
        val bubble = overlayView?.findViewById<TextView>(R.id.characterBubble) ?: return
        history.add(CompanionMessage(text, MessageSender.USER))
        bubble.text = "..."
        serviceScope.launch {
            val reply = brain.reply(text, history.toList())
            history.add(CompanionMessage(reply, MessageSender.HIKARI))
            bubble.text = reply
            OverlayPrefs.saveLastMessage(this@OverlayService, reply)
        }
    }

    private fun playIdleAnimation(target: View) {
        target.animate().cancel()
        target.animate()
            .scaleX(1.05f).scaleY(1.05f)
            .setDuration(150)
            .withEndAction {
                target.animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(150)
                    .withEndAction {
                        target.animate()
                            .translationYBy(-12f)
                            .setDuration(180)
                            .withEndAction {
                                target.animate().translationYBy(12f).setDuration(180).start()
                            }.start()
                    }.start()
            }.start()
    }

    private fun attachDrag(view: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    windowManager?.updateViewLayout(v, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    OverlayPrefs.savePosition(this@OverlayService, params.x, params.y)
                    if (!moved) {
                        view.findViewById<View>(R.id.characterImage).performClick()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun stopOverlay() {
        overlayView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
                // View mungkin sudah dilepas
            }
        }
        overlayView = null
        layoutParams = null
        windowManager = null
        isRunning = false
    }

    override fun onDestroy() {
        stopOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }
}
