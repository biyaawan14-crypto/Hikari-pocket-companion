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
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.ActivityBrain
import com.hikari.pocketcompanion.data.RuleBasedBrain
import com.hikari.pocketcompanion.model.CharacterMood
import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.HikariActivity
import com.hikari.pocketcompanion.model.MessageSender
import com.hikari.pocketcompanion.ui.ChatInputActivity
import java.util.Calendar
import com.hikari.pocketcompanion.util.NotificationHelper
import com.hikari.pocketcompanion.util.OverlayPrefs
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
 * Foreground service overlay Hikari: karakter bebas di layar + HUD status di pojok atas.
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
    private val activityBrain = ActivityBrain()
    private val history = mutableListOf<CompanionMessage>()
    private val random = Random.Default

    private var windowManager: WindowManager? = null
    private var characterView: View? = null
    private var characterParams: WindowManager.LayoutParams? = null
    private var hudView: View? = null
    private var chatBubbleView: View? = null

    private var stats: CharacterStats = CharacterStats()
    private var tickJob: Job? = null
    private var walkJob: Job? = null
    private var blinkJob: Job? = null
    private var bubbleJob: Job? = null
    private var chatBubbleJob: Job? = null
    private var activityJob: Job? = null

    private var currentActivity = HikariActivity.IDLE
    private var activityEndsAt = 0L
    private var activityFrame = 0

    private var isWalking = false
    private var walkDirection = 1 // 1 = kanan, -1 = kiri
    private var walkFrame = R.drawable.hikari_walk1
    private var autoWalkPausedUntil = 0L
    private var isDragging = false
    private var isJumping = false
    private var currentExpression = 0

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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun startOverlay() {
        startForeground(
            NotificationHelper.notificationId(),
            NotificationHelper.buildOverlayNotification(this)
        )
        isRunning = true
        if (characterView != null) return

        stats = OverlayPrefs.getStats(this).clamped()
        applyDecaySinceLast()

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val inflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater

        // Karakter: jendela transparan, bebas berjalan di seluruh layar.
        val charView = inflater.inflate(R.layout.overlay_character, null)
        val charParams = WindowManager.LayoutParams(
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

        // HUD: status bar di pojok kanan atas, bisa disembunyikan.
        val hud = inflater.inflate(R.layout.overlay_hud, null)
        val hudParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(12)
        }

        bindCharacterActions(charView)
        bindHudActions(hud)
        attachDrag(charView.findViewById(R.id.characterImage), charView, charParams)

        characterView = charView
        characterParams = charParams
        hudView = hud
        windowManager?.addView(charView, charParams)
        windowManager?.addView(hud, hudParams)

        // Bubble chat terpisah, diletakkan lebih ke bawah dan tidak ikut karakter.
        val chatBubble = inflater.inflate(R.layout.overlay_chat_bubble, null)
        val chatBubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0
            y = -dp(112)
        }
        chatBubbleView = chatBubble
        windowManager?.addView(chatBubble, chatBubbleParams)

        updateUi()
        applyHudExpanded(!OverlayPrefs.isMinimized(this))
        startTickLoop()
        startAutoWalk()
        startBlinkLoop()
        startActivityLoop()
    }

    private fun characterImage(): ImageView? =
        characterView?.findViewById(R.id.characterImage)

    private fun bindCharacterActions(view: View) {
        val character = view.findViewById<ImageView>(R.id.characterImage)
        character.setOnClickListener {
            bumpInteraction(funDelta = 3, affectionDelta = 1, moodDelta = 2)
            showTemporaryExpression(R.drawable.hikari_happy, 1200L)
            playJumpAnimation(it)
            showBubble(pickTapLine())
        }
    }

    private fun bindHudActions(view: View) {
        val toggle = view.findViewById<View>(R.id.hudToggle)
        val close = view.findViewById<View>(R.id.btnCloseOverlay)
        val chat = view.findViewById<Button>(R.id.btnChat)
        val jump = view.findViewById<Button>(R.id.btnJump)
        val walk = view.findViewById<Button>(R.id.btnWalk)
        val feed = view.findViewById<Button>(R.id.btnFeed)
        val play = view.findViewById<Button>(R.id.btnPlay)
        val rest = view.findViewById<Button>(R.id.btnRest)
        val drink = view.findViewById<Button>(R.id.btnDrink)
        val dance = view.findViewById<Button>(R.id.btnDance)
        val shuffle = view.findViewById<Button>(R.id.btnRandom)

        toggle.setOnClickListener {
            applyHudExpanded(view.findViewById<View>(R.id.hudPanel).visibility != View.VISIBLE)
        }
        close.setOnClickListener { stopOverlay(); stopSelf() }

        chat.setOnClickListener {
            val i = Intent(this, ChatInputActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(i)
        }

        jump.setOnClickListener {
            characterImage()?.let { playJumpAnimation(it) }
            enterActivity(HikariActivity.JUMP, manual = true)
        }

        walk.setOnClickListener {
            if (currentActivity == HikariActivity.WALK) {
                enterActivity(HikariActivity.IDLE, manual = true)
            } else {
                enterActivity(HikariActivity.WALK, manual = true)
            }
        }

        feed.setOnClickListener { enterActivity(HikariActivity.EAT, manual = true) }
        drink.setOnClickListener { enterActivity(HikariActivity.DRINK, manual = true) }
        play.setOnClickListener { enterActivity(HikariActivity.PLAY, manual = true) }
        rest.setOnClickListener { enterActivity(HikariActivity.SLEEP, manual = true) }
        dance.setOnClickListener { enterActivity(HikariActivity.DANCE, manual = true) }

        shuffle.setOnClickListener {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            enterActivity(activityBrain.choose(stats, currentActivity, hour), manual = true)
        }
    }

    private fun handleUserMessage(text: String) {
        history.add(CompanionMessage(text, MessageSender.USER))
        enterActivity(HikariActivity.TALK, manual = true)
        showChatBubble("...")
        bumpInteraction(funDelta = 5, affectionDelta = 2, moodDelta = 2, persist = false)
        serviceScope.launch {
            val reply = brain.reply(text, history.toList(), stats)
            history.add(CompanionMessage(reply, MessageSender.HIKARI))
            showChatBubble(reply)
            OverlayPrefs.saveLastMessage(this@OverlayService, reply)
            saveStats()
            updateUi()
        }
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
        if (walkJob?.isActive == true) {
            isWalking = true
            hudView?.findViewById<Button>(R.id.btnWalk)?.text = "⏹"
            return
        }
        isWalking = true
        hudView?.findViewById<Button>(R.id.btnWalk)?.text = "⏹"
        walkJob = serviceScope.launch {
            var step = 0
            while (isActive && isWalking) {
                delay(45)
                val view = characterView ?: continue
                val params = characterParams ?: continue
                val character = characterImage() ?: continue
                if (currentActivity != HikariActivity.WALK || isDragging ||
                    System.currentTimeMillis() < autoWalkPausedUntil
                ) continue

                val screenW = resources.displayMetrics.widthPixels
                val width = view.width.takeIf { it > 0 } ?: dp(110)
                val maxX = (screenW - width).coerceAtLeast(0)
                var nextX = params.x + walkDirection * 3
                if (nextX <= 0) {
                    nextX = 0
                    walkDirection = 1
                } else if (nextX >= maxX) {
                    nextX = maxX
                    walkDirection = -1
                }
                params.x = nextX

                if (!isJumping) {
                    character.scaleX = walkDirection.toFloat()
                    character.translationY = sin(step * 0.35).toFloat() * 4f
                    character.rotation = sin(step * 0.18).toFloat() * 1.5f
                    walkFrame = if ((step / 4) % 2 == 0)
                        R.drawable.hikari_walk1 else R.drawable.hikari_walk2
                    restoreExpression()
                }

                try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
                step++
                if (step % 250 == 0) {
                    OverlayPrefs.savePosition(this@OverlayService, params.x, params.y)
                }
            }
        }
    }

    private fun stopAutoWalk() {
        isWalking = false
        isJumping = false
        walkJob?.cancel()
        walkJob = null
        hudView?.findViewById<Button>(R.id.btnWalk)?.text = "🚶"
        characterImage()?.let { character ->
            character.animate().cancel()
            character.translationY = 0f
            character.rotationY = 0f
            character.rotationX = 0f
            character.rotation = 0f
            character.scaleX = 1f
            character.scaleY = 1f
        }
        restoreExpression()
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

    private fun showBubble(text: String) {
        val bubble = characterView?.findViewById<TextView>(R.id.characterBubble) ?: return
        bubble.text = text
        bubble.visibility = View.VISIBLE
        bubbleJob?.cancel()
        bubbleJob = serviceScope.launch {
            delay(3200)
            bubble.visibility = View.GONE
        }
    }

    private fun showChatBubble(text: String) {
        val bubble = chatBubbleView ?: return
        bubble.findViewById<TextView>(R.id.chatBubbleText).text = text
        bubble.visibility = View.VISIBLE
        chatBubbleJob?.cancel()
        chatBubbleJob = serviceScope.launch {
            delay(9_000)
            bubble.visibility = View.GONE
        }
    }

    private fun updateUi() {
        val view = hudView ?: return
        view.findViewById<TextView>(R.id.statusText).text =
            "Hikari • ${currentActivity.label} • ♥${stats.affection}%"
        view.findViewById<ProgressBar>(R.id.barHunger).progress = stats.hunger
        view.findViewById<ProgressBar>(R.id.barFun).progress = stats.funLevel
        view.findViewById<ProgressBar>(R.id.barEnergy).progress = stats.energy
        view.findViewById<TextView>(R.id.labelHunger).text = "Hunger ${stats.hunger}%"
        view.findViewById<TextView>(R.id.labelFun).text = "Fun ${stats.funLevel}%"
        view.findViewById<TextView>(R.id.labelEnergy).text = "Energy ${stats.energy}%"
        restoreExpression()
    }

    private fun expressionFor(mood: CharacterMood): Int = when (mood) {
        CharacterMood.HUNGRY -> R.drawable.hikari_hungry
        CharacterMood.SLEEPY -> R.drawable.hikari_sleepy
        CharacterMood.HAPPY, CharacterMood.PLAYFUL, CharacterMood.TALKING -> R.drawable.hikari_happy
        else -> R.drawable.hikari_idle
    }

    private fun visualFor(activity: HikariActivity): Int = when (activity) {
        HikariActivity.IDLE -> expressionFor(stats.dominantMood())
        HikariActivity.WALK -> walkFrame
        HikariActivity.EAT -> R.drawable.hikari_eat
        HikariActivity.DRINK -> R.drawable.hikari_drink
        HikariActivity.SLEEP -> R.drawable.hikari_sleep
        HikariActivity.PLAY -> R.drawable.hikari_happy
        HikariActivity.DANCE -> R.drawable.hikari_dance
        HikariActivity.READ -> R.drawable.hikari_read
        HikariActivity.SIT -> R.drawable.hikari_sit
        HikariActivity.WAVE -> R.drawable.hikari_wave
        HikariActivity.CLEAN -> R.drawable.hikari_clean
        HikariActivity.EXERCISE -> R.drawable.hikari_exercise
        HikariActivity.THINK -> R.drawable.hikari_think
        HikariActivity.TALK -> R.drawable.hikari_talk
        HikariActivity.JUMP -> R.drawable.hikari_jump
    }

    private fun restoreExpression() {
        setExpression(visualFor(currentActivity))
    }

    private fun startActivityLoop() {
        activityJob?.cancel()
        activityJob = serviceScope.launch {
            while (isActive) {
                delay(120)
                if (characterView == null) continue
                if (System.currentTimeMillis() >= activityEndsAt) {
                    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    enterActivity(activityBrain.choose(stats, currentActivity, hour), manual = false)
                    continue
                }
                advanceActivityFrame()
            }
        }
    }

    private fun enterActivity(activity: HikariActivity, manual: Boolean) {
        currentActivity = activity
        activityEndsAt = System.currentTimeMillis() + activity.durationMs
        activityFrame = 0
        OverlayPrefs.saveLastInteraction(this, System.currentTimeMillis())
        stats = activityBrain.effects(activity, stats)
        saveStats()

        if (activity == HikariActivity.WALK) startAutoWalk() else stopAutoWalk()

        if (activity != HikariActivity.IDLE || manual) showBubble(lineFor(activity))
        updateUi()
    }

    private fun advanceActivityFrame() {
        if (isJumping || isDragging || currentActivity == HikariActivity.WALK) return
        activityFrame++
        val character = characterImage() ?: return
        setExpression(visualFor(currentActivity))

        val (bob, tilt) = when (currentActivity) {
            HikariActivity.SLEEP, HikariActivity.SIT, HikariActivity.READ -> 0f to 0f
            HikariActivity.DANCE -> 3f to sin(activityFrame * 0.3).toFloat() * 8f
            HikariActivity.WAVE -> 2f to sin(activityFrame * 0.35).toFloat() * 5f
            HikariActivity.EXERCISE -> 3f to sin(activityFrame * 0.4).toFloat() * 4f
            HikariActivity.JUMP -> 2f to 0f
            else -> 2f to sin(activityFrame * 0.18).toFloat() * 1.5f
        }
        character.translationY = sin(activityFrame * 0.25).toFloat() * bob
        character.rotation = tilt
    }

    private fun lineFor(activity: HikariActivity): String = when (activity) {
        HikariActivity.IDLE -> pick("Aku lagi santai~", "Hmm... apa ya yang menarik?", "Diem-diem aja nih.")
        HikariActivity.WALK -> pick("Aku jalan-jalan dulu ya~", "Jalan-jalan bikin mood bagus!")
        HikariActivity.EAT -> pick("Nyam~ makasih makanannya!", "Laper banget tadi, hahap~ 🍙")
        HikariActivity.DRINK -> pick("Gluk gluk~ segar!", "Minum dulu, biar nggak haus.")
        HikariActivity.SLEEP -> pick("Zzz... aku ngantuk...", "Tidur sebentar ya... 😴")
        HikariActivity.PLAY -> pick("Yay! Main bareng seru banget~", "Wah, ini baru namanya main!")
        HikariActivity.DANCE -> pick("Gebrak! Aku lagi nari~ 💃", "Lihat aku nari, keren kan?")
        HikariActivity.READ -> pick("Aku lagi baca buku, shh~", "Cerita ini menarik banget...")
        HikariActivity.SIT -> pick("Aku duduk sebentar ya~", "Duduk sambil mikir...")
        HikariActivity.WAVE -> pick("Hai hai~ 👋", "Halo! Senang ketemu kamu!")
        HikariActivity.CLEAN -> pick("Aku bersih-bersih dulu~", "Rapi itu penting!")
        HikariActivity.EXERCISE -> pick("Satu, dua, tiga! Semangat~", "Aku olahraga biar kuat!")
        HikariActivity.THINK -> pick("Hmm... mikir dulu...", "Aku lagi mikir sesuatu.")
        HikariActivity.TALK -> pick("Aku dengerin kamu~", "Ceritain dong!")
        HikariActivity.JUMP -> pick("Hop!~", "Weeee~!")
    }

    private fun pick(vararg lines: String): String = lines[random.nextInt(lines.size)]

    private fun setExpression(resId: Int) {
        if (currentExpression == resId) return
        currentExpression = resId
        characterImage()?.setImageResource(resId)
    }

    private fun startBlinkLoop() {
        blinkJob?.cancel()
        blinkJob = serviceScope.launch {
            while (isActive) {
                delay(2000L + random.nextInt(3000))
                if (!isJumping && characterView != null && currentActivity in setOf(
                        HikariActivity.IDLE, HikariActivity.SIT, HikariActivity.READ,
                        HikariActivity.THINK, HikariActivity.TALK, HikariActivity.WAVE
                    )
                ) {
                    setExpression(R.drawable.hikari_blink)
                    delay(110)
                    restoreExpression()
                }
            }
        }
    }

    private fun showTemporaryExpression(resId: Int, durationMs: Long) {
        setExpression(resId)
        serviceScope.launch {
            delay(durationMs)
            restoreExpression()
        }
    }

    private fun moodLabel(): String = when (stats.dominantMood()) {
        CharacterMood.HUNGRY -> "lapar"
        CharacterMood.BORED -> "bosan"
        CharacterMood.SLEEPY -> "ngantuk"
        CharacterMood.PLAYFUL -> "playful"
        CharacterMood.HAPPY -> "ceria"
        CharacterMood.THINKING -> "mikir"
        CharacterMood.TALKING -> "ngobrol"
        else -> "idle"
    }

    private fun applyHudExpanded(expanded: Boolean) {
        val view = hudView ?: return
        view.findViewById<View>(R.id.hudPanel).visibility =
            if (expanded) View.VISIBLE else View.GONE
        OverlayPrefs.setMinimized(this, !expanded)
    }

    private fun playJumpAnimation(target: View) {
        target.animate().cancel()
        isJumping = true
        val baseScaleX = if (walkDirection < 0) -1f else 1f
        target.cameraDistance = 16f * resources.displayMetrics.density
        target.animate().scaleX(baseScaleX * 1.12f).scaleY(0.88f).rotationX(8f).setDuration(90).withEndAction {
            target.animate()
                .translationY(-90f)
                .scaleX(baseScaleX * 0.95f).scaleY(1.08f)
                .rotationX(-20f).rotationY(baseScaleX * 12f)
                .setDuration(230)
                .withEndAction {
                    target.animate()
                        .translationY(0f)
                        .rotationX(0f).rotationY(0f)
                        .scaleX(baseScaleX * 1.1f).scaleY(0.9f)
                        .setDuration(210)
                        .withEndAction {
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

    private fun attachDrag(target: View, root: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        val dragListener = View.OnTouchListener { _, event ->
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
                    windowManager?.updateViewLayout(root, params)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    autoWalkPausedUntil = System.currentTimeMillis() + 2500
                    OverlayPrefs.savePosition(this@OverlayService, params.x, params.y)
                    if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                        target.performClick()
                    }
                    true
                }
                else -> false
            }
        }

        target.setOnTouchListener(dragListener)
        root.findViewById<View>(R.id.characterBubble)?.setOnTouchListener(dragListener)
    }

    private fun saveStats() { OverlayPrefs.saveStats(this, stats) }

    private fun stopOverlay() {
        tickJob?.cancel(); tickJob = null
        blinkJob?.cancel(); blinkJob = null
        bubbleJob?.cancel(); bubbleJob = null
        chatBubbleJob?.cancel(); chatBubbleJob = null
        activityJob?.cancel(); activityJob = null
        stopAutoWalk()
        characterView?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        hudView?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        chatBubbleView?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        characterView = null
        characterParams = null
        hudView = null
        chatBubbleView = null
        windowManager = null
        isRunning = false
    }

    override fun onDestroy() {
        saveStats()
        stopOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }
}
