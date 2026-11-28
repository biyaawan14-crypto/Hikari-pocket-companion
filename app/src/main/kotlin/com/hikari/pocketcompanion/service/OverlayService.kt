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
import android.widget.ProgressBar
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.RuleBasedBrain
import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.MessageSender
import com.hikari.pocketcompanion.ui.ChatInputActivity
import com.hikari.pocketcompanion.util.NotificationHelper
import com.hikari.pocketcompanion.util.OverlayPrefs
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Foreground service overlay Hikari: karakter, status, chat, animasi, auto-walk.
 */
class OverlayService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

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
    private val random = Random.Default

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var stats: CharacterStats = CharacterStats()
    private var tickJob: Job? = null
    private var walkJob: Job? = null
    private var modelNode: ModelNode? = null

    private var isWalking = false
    private var walkDirection = 1 // 1 = kanan, -1 = kiri
    private var autoWalkPausedUntil = 0L
    private var isDragging = false
    private var isJumping = false

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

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

        stats = OverlayPrefs.getStats(this).clamped()
        applyDecaySinceLast()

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

        overlayView = view
        layoutParams = params
        windowManager?.addView(view, params)

        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED

        val character = view.findViewById<View>(R.id.characterImage)
        character.cameraDistance = 16f * resources.displayMetrics.density
        load3DModel(view)

        updateUi()
        applyMinimizedState(OverlayPrefs.isMinimized(this))
        startTickLoop()
        startAutoWalk() // default jalan otomatis
    }

    private fun bindOverlayActions(view: View) {
        val close = view.findViewById<TextView>(R.id.btnCloseOverlay)
        val minimize = view.findViewById<TextView>(R.id.btnMinimize)
        val minimizedBadge = view.findViewById<TextView>(R.id.minimizedBadge)
        val chat = view.findViewById<Button>(R.id.btnChat)
        val jump = view.findViewById<Button>(R.id.btnJump)
        val walk = view.findViewById<Button>(R.id.btnWalk)
        val feed = view.findViewById<Button>(R.id.btnFeed)
        val play = view.findViewById<Button>(R.id.btnPlay)
        val rest = view.findViewById<Button>(R.id.btnRest)
        val character = view.findViewById<View>(R.id.characterImage)

        close.setOnClickListener { stopOverlay(); stopSelf() }
        minimize.setOnClickListener { applyMinimizedState(true) }
        minimizedBadge.setOnClickListener { applyMinimizedState(false) }

        chat.setOnClickListener {
            val i = Intent(this, ChatInputActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(i)
        }

        jump.setOnClickListener {
            playJumpAnimation(character)
            showBubble("Hop!~")
            bumpInteraction(funDelta = 3, moodDelta = 1, energyDelta = -1)
        }

        walk.setOnClickListener {
            if (isWalking) stopAutoWalk() else startAutoWalk()
            showBubble(if (isWalking) "Aku jalan-jalan ya~" else "Oke, aku diam dulu.")
        }

        feed.setOnClickListener {
            stats = stats.copy(
                hunger = (stats.hunger + 25).coerceAtMost(100),
                mood = (stats.mood + 5).coerceAtMost(100),
                affection = (stats.affection + 2).coerceAtMost(100)
            ).clamped()
            onStatsChanged("Nyam~ makasih makanannya! 🍙")
        }

        play.setOnClickListener {
            stats = stats.copy(
                funLevel = (stats.funLevel + 20).coerceAtMost(100),
                energy = (stats.energy - 5).coerceAtLeast(0),
                mood = (stats.mood + 8).coerceAtMost(100),
                affection = (stats.affection + 3).coerceAtMost(100)
            ).clamped()
            playJumpAnimation(character)
            onStatsChanged("Yay! Main bareng itu seru banget~")
        }

        rest.setOnClickListener {
            stats = stats.copy(
                energy = (stats.energy + 25).coerceAtMost(100),
                mood = (stats.mood + 3).coerceAtMost(100)
            ).clamped()
            onStatsChanged("Aku istirahat sebentar ya... rasanya lebih segar.")
        }

        character.setOnClickListener {
            bumpInteraction(funDelta = 3, affectionDelta = 1, moodDelta = 2)
            playJumpAnimation(character)
            showBubble(pickTapLine())
        }
    }

    private fun handleUserMessage(text: String) {
        history.add(CompanionMessage(text, MessageSender.USER))
        showBubble("...")
        bumpInteraction(funDelta = 5, affectionDelta = 2, moodDelta = 2, persist = false)
        serviceScope.launch {
            val reply = brain.reply(text, history.toList(), stats)
            history.add(CompanionMessage(reply, MessageSender.HIKARI))
            showBubble(reply)
            OverlayPrefs.saveLastMessage(this@OverlayService, reply)
            saveStats()
            updateUi()
        }
    }

    private fun onStatsChanged(message: String) {
        OverlayPrefs.saveLastInteraction(this, System.currentTimeMillis())
        showBubble(message)
        OverlayPrefs.saveLastMessage(this, message)
        saveStats()
        updateUi()
    }

    private fun bumpInteraction(
        funDelta: Int = 0, affectionDelta: Int = 0, moodDelta: Int = 0,
        energyDelta: Int = 0, persist: Boolean = true
    ) {
        stats = stats.copy(
            funLevel = (stats.funLevel + funDelta).coerceIn(0, 100),
            affection = (stats.affection + affectionDelta).coerceIn(0, 100),
            mood = (stats.mood + moodDelta).coerceIn(0, 100),
            energy = (stats.energy + energyDelta).coerceIn(0, 100)
        ).clamped()
        OverlayPrefs.saveLastInteraction(this, System.currentTimeMillis())
        if (persist) { saveStats(); updateUi() }
    }

    private fun pickTapLine(): String = when {
        stats.hunger < 30 -> "Aku lapar nih... bisa feed aku?"
        stats.funLevel < 30 -> "Aku bosan... ayo play bareng!"
        stats.energy < 30 -> "Aku capek... butuh rest."
        else -> brain.spontaneousLine(stats)
    }

    private fun startTickLoop() {
        tickJob?.cancel()
        tickJob = serviceScope.launch {
            while (isActive) {
                delay(60_000)
                applyPeriodicDecay()
                maybeSpontaneous()
            }
        }
    }

    private fun startAutoWalk() {
        if (isWalking) return
        isWalking = true
        overlayView?.findViewById<Button>(R.id.btnWalk)?.text = "Stop"
        walkJob?.cancel()
        walkJob = serviceScope.launch {
            var step = 0
            while (isActive && isWalking) {
                delay(40)
                val view = overlayView ?: continue
                val params = layoutParams ?: continue
                val character = view.findViewById<View>(R.id.characterImage)
                if (OverlayPrefs.isMinimized(this@OverlayService) || isDragging || System.currentTimeMillis() < autoWalkPausedUntil) {
                    continue
                }

                val screenW = resources.displayMetrics.widthPixels
                val maxX = (screenW - (view.width.takeIf { it > 0 } ?: 300)).coerceAtLeast(0)
                val nextX = params.x + walkDirection * 4
                if (nextX <= 0) {
                    walkDirection = 1
                } else if (nextX >= maxX) {
                    walkDirection = -1
                } else {
                    params.x = nextX
                }

                // facing direction + walk bob
                if (!isJumping) {
                    val facing = walkDirection.toFloat()
                    character.scaleX = facing
                    val bob = sin(step * 0.35).toFloat() * 6f
                    character.translationY = bob
                    character.rotationY = sin(step * 0.12).toFloat() * 8f // pseudo-3D
                    character.rotation = sin(step * 0.18).toFloat() * 1.5f
                }

                try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
                step++
                if (step % 250 == 0) OverlayPrefs.savePosition(this@OverlayService, params.x, params.y)
            }
        }
    }

    private fun stopAutoWalk() {
        isWalking = false
        isJumping = false
        walkJob?.cancel()
        walkJob = null
        overlayView?.findViewById<Button>(R.id.btnWalk)?.text = "Walk"
        val character = overlayView?.findViewById<View>(R.id.characterImage)
        character?.animate()?.cancel()
        character?.translationY = 0f
        character?.rotationY = 0f
        character?.rotationX = 0f
        character?.rotation = 0f
        character?.scaleX = 1f
        character?.scaleY = 1f
    }

    private fun applyDecaySinceLast() {
        val now = System.currentTimeMillis()
        val last = OverlayPrefs.getLastDecay(this)
        if (last == 0L) { OverlayPrefs.saveLastDecay(this, now); return }
        val minutes = ((now - last) / 60_000L).toInt().coerceAtLeast(0)
        val steps = (minutes / 15).coerceAtMost(24)
        if (steps > 0) {
            stats = stats.copy(
                hunger = (stats.hunger - steps * 2).coerceAtLeast(0),
                funLevel = (stats.funLevel - steps * 2).coerceAtLeast(0),
                energy = (stats.energy - steps).coerceAtLeast(0),
                mood = (stats.mood - steps).coerceAtLeast(0)
            ).clamped()
            saveStats()
        }
        OverlayPrefs.saveLastDecay(this, now)
    }

    private fun applyPeriodicDecay() {
        stats = stats.copy(
            hunger = (stats.hunger - 1).coerceAtLeast(0),
            funLevel = (stats.funLevel - 1).coerceAtLeast(0),
            energy = (stats.energy - 1).coerceAtLeast(0),
            mood = if (stats.hunger < 20 || stats.funLevel < 20) (stats.mood - 2).coerceAtLeast(0) else stats.mood
        ).clamped()
        OverlayPrefs.saveLastDecay(this, System.currentTimeMillis())
        saveStats()
        updateUi()
    }

    private fun maybeSpontaneous() {
        val now = System.currentTimeMillis()
        val lastInteraction = OverlayPrefs.getLastInteraction(this)
        val idleMinutes = if (lastInteraction == 0L) 99 else ((now - lastInteraction) / 60_000L)
        val chance = when {
            stats.hunger < 25 || stats.funLevel < 25 || stats.energy < 25 -> 45
            idleMinutes > 10 -> 35
            else -> 15
        }
        if (random.nextInt(100) < chance) {
            val line = brain.spontaneousLine(stats)
            showBubble(line)
            OverlayPrefs.saveLastMessage(this, line)
        }
    }

    private fun load3DModel(view: View) {
        try {
            val sceneView = view.findViewById<SceneView>(R.id.characterImage)
            sceneView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            val node = ModelNode()
            sceneView.addChild(node)
            node.loadModelGlbAsync(
                context = this@OverlayService,
                lifecycle = lifecycle,
                glbFileLocation = "hikari.glb",
                autoAnimate = true,
                scaleToUnits = 1.0f
            )
            modelNode = node
        } catch (e: Exception) {
            showBubble("3D gagal dimuat: ${e.message ?: "error"}")
        }
    }

    private fun showBubble(text: String) {
        overlayView?.findViewById<TextView>(R.id.characterBubble)?.text = text
    }

    private fun updateUi() {
        val view = overlayView ?: return
        view.findViewById<TextView>(R.id.statusText).text = "Hikari • ${moodLabel()} • Aff ${stats.affection}%"
        view.findViewById<ProgressBar>(R.id.barHunger).progress = stats.hunger
        view.findViewById<ProgressBar>(R.id.barFun).progress = stats.funLevel
        view.findViewById<ProgressBar>(R.id.barEnergy).progress = stats.energy
        view.findViewById<TextView>(R.id.labelHunger).text = "Hunger ${stats.hunger}%"
        view.findViewById<TextView>(R.id.labelFun).text = "Fun ${stats.funLevel}%"
        view.findViewById<TextView>(R.id.labelEnergy).text = "Energy ${stats.energy}%"
    }

    private fun moodLabel(): String = when (stats.dominantMood()) {
        com.hikari.pocketcompanion.model.CharacterMood.HUNGRY -> "lapar"
        com.hikari.pocketcompanion.model.CharacterMood.BORED -> "bosan"
        com.hikari.pocketcompanion.model.CharacterMood.SLEEPY -> "ngantuk"
        com.hikari.pocketcompanion.model.CharacterMood.PLAYFUL -> "playful"
        com.hikari.pocketcompanion.model.CharacterMood.HAPPY -> "ceria"
        com.hikari.pocketcompanion.model.CharacterMood.THINKING -> "mikir"
        com.hikari.pocketcompanion.model.CharacterMood.TALKING -> "ngobrol"
        else -> "idle"
    }

    private fun applyMinimizedState(minimized: Boolean) {
        val view = overlayView ?: return
        view.findViewById<View>(R.id.characterContainer).visibility = if (minimized) View.GONE else View.VISIBLE
        view.findViewById<View>(R.id.minimizedBadge).visibility = if (minimized) View.VISIBLE else View.GONE
        OverlayPrefs.setMinimized(this, minimized)
    }

    private fun playJumpAnimation(target: View) {
        target.animate().cancel()
        isJumping = true
        val baseScaleX = if (walkDirection < 0) -1f else 1f
        target.cameraDistance = 16f * resources.displayMetrics.density
        // squash
        target.animate().scaleX(baseScaleX * 1.12f).scaleY(0.88f).rotationX(8f).setDuration(90).withEndAction {
            // jump up + 3D feel
            target.animate()
                .translationY(-90f)
                .scaleX(baseScaleX * 0.95f).scaleY(1.08f)
                .rotationX(-20f).rotationY(baseScaleX * 12f)
                .setDuration(230)
                .withEndAction {
                    // fall
                    target.animate()
                        .translationY(0f)
                        .rotationX(0f).rotationY(0f)
                        .scaleX(baseScaleX * 1.1f).scaleY(0.9f)
                        .setDuration(210)
                        .withEndAction {
                            // settle
                            target.animate()
                                .scaleX(baseScaleX).scaleY(1f)
                                .rotationX(0f).rotationY(0f).rotation(0f)
                                .setDuration(120)
                                .withEndAction { isJumping = false }
                                .start()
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
                    initialX = params.x; initialY = params.y
                    touchX = event.rawX; touchY = event.rawY
                    moved = false; isDragging = true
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
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    autoWalkPausedUntil = System.currentTimeMillis() + 2500
                    OverlayPrefs.savePosition(this@OverlayService, params.x, params.y)
                    if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                        val minimized = OverlayPrefs.isMinimized(this@OverlayService)
                        if (minimized) view.findViewById<View>(R.id.minimizedBadge).performClick()
                        else view.findViewById<View>(R.id.characterImage).performClick()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun saveStats() { OverlayPrefs.saveStats(this, stats) }

    private fun stopOverlay() {
        tickJob?.cancel(); tickJob = null
        stopAutoWalk()
        modelNode = null
        overlayView?.let { view ->
            try { (view.findViewById<View>(R.id.characterImage) as? SceneView)?.destroy() } catch (_: Exception) {}
            try { windowManager?.removeView(view) } catch (_: Exception) {}
        }
        overlayView = null; layoutParams = null; windowManager = null
        isRunning = false
    }

    override fun onDestroy() {
        saveStats()
        stopOverlay()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        serviceScope.cancel()
        super.onDestroy()
    }
}