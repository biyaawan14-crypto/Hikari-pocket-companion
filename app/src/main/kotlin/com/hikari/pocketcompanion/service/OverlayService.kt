package com.hikari.pocketcompanion.service

import android.annotation.SuppressLint
import android.app.Service
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.data.ActivityBrain
import com.hikari.pocketcompanion.data.AssistantTask
import com.hikari.pocketcompanion.data.ChatLog
import com.hikari.pocketcompanion.engine.AssistantRouter
import com.hikari.pocketcompanion.model.Wardrobe
import com.hikari.pocketcompanion.ui.LiveConsentActivity
import com.hikari.pocketcompanion.ui.MiniGameActivity
import com.hikari.pocketcompanion.ui.RemindersActivity
import com.hikari.pocketcompanion.ui.SettingsActivity
import com.hikari.pocketcompanion.ui.WardrobeActivity
import com.hikari.pocketcompanion.data.ForegroundAppDetector
import com.hikari.pocketcompanion.data.HybridBrain
import com.hikari.pocketcompanion.data.TermuxAgentBridge
import com.hikari.pocketcompanion.data.RuleBasedBrain
import com.hikari.pocketcompanion.data.WeatherClient
import com.hikari.pocketcompanion.engine.SpecialDays
import com.hikari.pocketcompanion.model.CharacterMood
import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.CompanionMessage
import com.hikari.pocketcompanion.model.HikariActivity
import com.hikari.pocketcompanion.model.ScreenCategory
import com.hikari.pocketcompanion.model.MessageSender
import com.hikari.pocketcompanion.ui.ChatInputActivity
import com.hikari.pocketcompanion.ui.FoodActivity
import com.hikari.pocketcompanion.ui.MicPermissionActivity
import com.hikari.pocketcompanion.ui.TermuxPermissionActivity
import com.hikari.pocketcompanion.ui.VoiceActivity
import com.hikari.pocketcompanion.engine.BehaviorScheduler
import com.hikari.pocketcompanion.engine.CommandRouter
import com.hikari.pocketcompanion.engine.EmotionEngine
import com.hikari.pocketcompanion.engine.NeedsSystem
import com.hikari.pocketcompanion.engine.SpeechInputEngine
import com.hikari.pocketcompanion.engine.VoiceEngine
import com.hikari.pocketcompanion.model.FoodCategory
import com.hikari.pocketcompanion.model.FoodRecognitionResult
import com.hikari.pocketcompanion.model.RecognitionStatus
import com.hikari.pocketcompanion.model.ScreenReaction
import com.hikari.pocketcompanion.model.VisualLabel
import com.hikari.pocketcompanion.engine.ScreenCommentEngine
import java.util.Calendar
import java.util.Locale
import com.hikari.pocketcompanion.util.NotificationHelper
import com.hikari.pocketcompanion.util.OverlayPrefs
import com.hikari.pocketcompanion.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt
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
        const val EXTRA_SPEAK_REPLY = "extra_speak_reply"
        const val ACTION_RUN_COMMAND = "com.hikari.pocketcompanion.action.RUN_VOICE_COMMAND"
        const val EXTRA_COMMAND_ACTIVITY = "extra_command_activity"
        const val EXTRA_COMMAND_CAUSE = "extra_command_cause"
        const val EXTRA_COMMAND_RESULT = "extra_command_result"
        const val EXTRA_COMMAND_EXPRESSION = "extra_command_expression"
        const val ACTION_FEED = "com.hikari.pocketcompanion.action.FEED"
        const val EXTRA_FOOD_LABEL = "extra_food_label"
        const val EXTRA_FOOD_CATEGORY = "extra_food_category"
        const val EXTRA_FOOD_CONFIDENCE = "extra_food_confidence"
        const val EXTRA_FOOD_SOURCE = "extra_food_source"
        const val EXTRA_FOOD_FAVORITE = "extra_food_favorite"

        // Voice Companion System
        const val ACTION_VOICE_USER_TALK = "com.hikari.pocketcompanion.action.VOICE_USER_TALK"
        const val ACTION_VOICE_REPLY = "com.hikari.pocketcompanion.action.VOICE_REPLY"
        const val EXTRA_VOICE_TEXT = "extra_voice_text"
        const val EXTRA_VOICE_EXPRESSION = "extra_voice_expression"

        // Overlay Chat & Voice
        const val ACTION_OPEN_CHAT = "com.hikari.pocketcompanion.action.OPEN_OVERLAY_CHAT"
        const val ACTION_OPEN_VOICE = "com.hikari.pocketcompanion.action.OPEN_OVERLAY_VOICE"
        const val ACTION_VOICE_START = "com.hikari.pocketcompanion.action.OVERLAY_VOICE_START"
        const val ACTION_VOICE_STOP = "com.hikari.pocketcompanion.action.OVERLAY_VOICE_STOP"
        const val ACTION_VOICE_PERMISSION_DENIED =
            "com.hikari.pocketcompanion.action.OVERLAY_VOICE_PERMISSION_DENIED"

        // Screen Awareness System
        const val ACTION_SCREEN_VISUAL = "com.hikari.pocketcompanion.action.SCREEN_VISUAL"
        const val EXTRA_SCREEN_LABELS = "extra_screen_labels"
        const val EXTRA_SCREEN_PACKAGE = "extra_screen_package"

        // Fitur asisten
        const val ACTION_REMINDER = "com.hikari.pocketcompanion.action.REMINDER"
        const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
        const val ACTION_STATS_DELTA = "com.hikari.pocketcompanion.action.STATS_DELTA"
        const val EXTRA_DELTA_FUN = "extra_delta_fun"
        const val EXTRA_DELTA_AFFECTION = "extra_delta_affection"
        const val EXTRA_DELTA_MOOD = "extra_delta_mood"
        const val EXTRA_DELTA_ENERGY = "extra_delta_energy"
        const val ACTION_APPLY_WARDROBE = "com.hikari.pocketcompanion.action.APPLY_WARDROBE"
        const val ACTION_LIVE_STATE = "com.hikari.pocketcompanion.action.LIVE_STATE"
        const val ACTION_LIVE_COMMENT = "com.hikari.pocketcompanion.action.LIVE_COMMENT"
        const val ACTION_REFRESH_EDGE = "com.hikari.pocketcompanion.action.REFRESH_EDGE"
        const val ACTION_CONVERSATION = "com.hikari.pocketcompanion.action.CONVERSATION"

        private const val SCREEN_POLL_MS = 10_000L
        private const val ENERGY_DRAIN_MINUTES = 9
        private const val THREAD_MAX = 80
        private const val BREAK_AFTER_MINUTES = 60
        private val TALK_EXIT = Regex("^(oke |ok |ya |hikari )*(udah(an)?|sudah(an)?|selesai|dadah|bye)( dulu| ya| deh| ngobrolnya| hikari)*[ .!~]*$", RegexOption.IGNORE_CASE)
        private val OPEN_TERMUX_REPLY = Regex("(buka|lanjut|jalankan).{0,12}termux|^\\s*(ya|iya|oke|ok|gas)\\s*[.!]*\\s*$", RegexOption.IGNORE_CASE)
        private const val SCREEN_COMMENT_GAP_MS = 30_000L
        private const val USER_TALK_QUIET_MS = 20_000L

        /**
         * Batas total menunggu AI Agent Termux (termasuk startup script + provider).
         * Lewat ini balasan lokal dipertahankan.
         */
        // Sedikit di atas timeout bridge, supaya error bridge yang jelas lebih dulu muncul.
        private const val AI_STREAM_TIMEOUT_MS = TermuxAgentBridge.DEFAULT_TIMEOUT_MS + 5_000L

        /** Jeda minimum antar-update bubble saat streaming. */
        private const val BUBBLE_STREAM_REFRESH_MS = 90L

        /** Simpan 12 pesan terakhir; client hanya mengirim 6 ke AI. */
        private const val HISTORY_LIMIT = 12

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val brain = RuleBasedBrain()
    private val hybridBrain by lazy { HybridBrain(applicationContext) }
    private val activityBrain = ActivityBrain()
    private val behaviorScheduler = BehaviorScheduler()
    private val screenDetector by lazy { ForegroundAppDetector(applicationContext) }
    private val screenCommentEngine = ScreenCommentEngine()
    private val history = mutableListOf<CompanionMessage>()
    private val random = Random.Default

    private var windowManager: WindowManager? = null
    private var characterView: View? = null
    private var characterParams: WindowManager.LayoutParams? = null
    private var hudView: View? = null
    private var chatView: View? = null
    private var chatParams: WindowManager.LayoutParams? = null

    private val voiceEngine by lazy { VoiceEngine(applicationContext) }
    private val speech by lazy { SpeechInputEngine(applicationContext) }
    private var voiceEnginesReady = false
    private var speechSpeaking = false

    private var stats: CharacterStats = CharacterStats()
    private var tickJob: Job? = null
    private var walkJob: Job? = null
    private var blinkJob: Job? = null
    private var bubbleJob: Job? = null
    private var chatReplyJob: Job? = null
    private var termuxPermissionAsked = false
    private var historyVisible = false
    private var liveCommentJob: Job? = null
    private var lastUnlockCount = -1

    // Mode ngobrol terus (Live ala Gemini)
    private var conversationMode = false
    private var conversationMuted = false
    private var conversationMisses = 0
    private var conversationListenJob: Job? = null
    private var revealJob: Job? = null
    private var lastLiveState = LiveScreenHub.State.OFF

    // Tombol kecil di pinggir layar untuk membuka bar chat dari mana saja
    private var edgeView: View? = null
    private var edgeParams: WindowManager.LayoutParams? = null
    private var activityJob: Job? = null
    private var screenJob: Job? = null

    private var currentActivity = HikariActivity.IDLE
    private var activityEndsAt = 0L
    private var activityFrame = 0

    // Autonomous Daily Life System
    private var lastBubbleAt = 0L
    private var lastUserTalkAt = 0L
    private var lastScreenPackage = ""
    private var debugCause = "-"
    private var debugResult = "-"

    private var isWalking = false
    private var walkDirection = 1 // 1 = kanan, -1 = kiri
    private var autoWalkPausedUntil = 0L
    private var isDragging = false
    private var isJumping = false
    private var currentExpression = ""
    private var use3DFallback = false

    private var characterScale = 1f
    private var isPinching = false
    private var wasDragged = false
    private var suppressGestureUntil = 0L
    private var tapCooldownUntil = 0L
    private var expressionLockUntil = 0L
    private var expressionJob: Job? = null
    private var debugVisible = false
    private var debugJob: Job? = null
    private var prankJob: Job? = null
    private var prankCaught = false
    private var nextPrankAt = 0L
    private var lastWeatherKind = ""
    private var weatherJob: Job? = null
    private var shownSpecial = ""
    private var screenOnMinutes = 0
    private var flingJob: Job? = null
    private lateinit var gestureDetector: GestureDetector
    private lateinit var scaleDetector: ScaleGestureDetector

    override fun onCreate() {
        super.onCreate()
        characterScale = OverlayPrefs.getCharacterScale(this)
        debugVisible = OverlayPrefs.isDebugVisible(this)

        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!wasDragged && System.currentTimeMillis() >= suppressGestureUntil) handleCharacterTap(e)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!wasDragged && System.currentTimeMillis() >= suppressGestureUntil) handleCharacterDoubleTap(e)
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                if (!wasDragged && System.currentTimeMillis() >= suppressGestureUntil) handleCharacterLongPress(e)
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (System.currentTimeMillis() < suppressGestureUntil) return true
                if (wasDragged) {
                    startInertia(velocityX, velocityY)
                } else if (abs(velocityX) > abs(velocityY) && abs(velocityX) > 500f) {
                    handleCharacterSwipe(e2)
                }
                return true
            }
        })

        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                isPinching = true
                wasDragged = true
                suppressGestureUntil = Long.MAX_VALUE
                flingJob?.cancel()
                autoWalkPausedUntil = Long.MAX_VALUE
                characterView?.findViewById<TextView>(R.id.characterHearts)?.visibility = View.GONE
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                // scaleFactor adalah faktor INKREMEN sejak callback terakhir, bukan sejak
                // awal gestur. Mengalikannya dengan scaleStart tiap frame bikin zoom
                // bertambah eksponensial ("ngezoom sendiri").
                val factor = detector.scaleFactor
                if (!factor.isFinite() || factor <= 0f) return true
                applyCharacterScale(characterScale * factor)
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                isPinching = false
                suppressGestureUntil = System.currentTimeMillis() + 350L
                autoWalkPausedUntil = System.currentTimeMillis() + 1200L
                OverlayPrefs.setCharacterScale(this@OverlayService, characterScale)
            }
        })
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
                if (characterView == null) startOverlay()
                val msg = intent.getStringExtra(EXTRA_CHAT_MESSAGE).orEmpty()
                if (msg.isNotBlank()) {
                    handleUserMessage(
                        msg,
                        speakReply = intent.getBooleanExtra(EXTRA_SPEAK_REPLY, false)
                    )
                }
            }
            ACTION_RUN_COMMAND -> {
                if (characterView == null) startOverlay()
                runVoiceCommand(intent)
            }
            ACTION_OPEN_CHAT -> {
                if (characterView == null) startOverlay()
                openChatBar(showKeyboard = true)
            }
            ACTION_OPEN_VOICE -> {
                if (characterView == null) startOverlay()
                openChatBar(showKeyboard = false)
                startOverlayListening()
            }
            ACTION_VOICE_START -> {
                if (characterView == null) startOverlay()
                openChatBar(showKeyboard = false)
                startOverlayListening()
            }
            ACTION_VOICE_STOP -> stopOverlayListening()
            ACTION_VOICE_PERMISSION_DENIED -> {
                if (characterView == null) startOverlay()
                openChatBar(showKeyboard = false)
                updateChatStatus(getString(R.string.voice_permission_denied))
                updateMicButton(false)
            }
            ACTION_FEED -> {
                if (PermissionHelper.canDrawOverlays(this)) startOverlay()
                handleFoodFeed(intent)
            }
            ACTION_VOICE_USER_TALK -> {
                val text = intent.getStringExtra(EXTRA_VOICE_TEXT).orEmpty()
                handleVoiceUserTalk(text)
            }
            ACTION_VOICE_REPLY -> {
                val text = intent.getStringExtra(EXTRA_VOICE_TEXT).orEmpty()
                val expression = intent.getStringExtra(EXTRA_VOICE_EXPRESSION).orEmpty()
                handleVoiceReply(text, expression)
            }
            ACTION_REMINDER -> {
                if (characterView == null && PermissionHelper.canDrawOverlays(this)) startOverlay()
                handleReminder(intent.getStringExtra(EXTRA_REMINDER_TITLE).orEmpty())
            }
            ACTION_STATS_DELTA -> {
                if (characterView == null) startOverlay()
                bumpInteraction(
                    funDelta = intent.getIntExtra(EXTRA_DELTA_FUN, 0),
                    affectionDelta = intent.getIntExtra(EXTRA_DELTA_AFFECTION, 0),
                    moodDelta = intent.getIntExtra(EXTRA_DELTA_MOOD, 0),
                    energyDelta = intent.getIntExtra(EXTRA_DELTA_ENERGY, 0)
                )
            }
            ACTION_APPLY_WARDROBE -> {
                if (characterView == null) startOverlay()
                applyWardrobe()
                showBubble(pick("Gimana, cocok nggak?", "Baju baru, yeay~", "Hehe, aku cantik nggak?"), 4_000)
                showTemporaryExpression("happy", 3_000L)
            }
            ACTION_LIVE_STATE -> {
                updateLiveBadge()
                // Layar baru mulai dibagikan: langsung masuk mode ngobrol (seperti Gemini Live).
                val state = LiveScreenHub.state
                if (lastLiveState == LiveScreenHub.State.OFF && state == LiveScreenHub.State.ACTIVE &&
                    characterView != null && !conversationMode
                ) {
                    openChatBar(showKeyboard = false)
                    enterConversation()
                }
                lastLiveState = state
                if (conversationMode) refreshLiveLabel()
            }
            ACTION_REFRESH_EDGE -> refreshEdgeButton()
            ACTION_CONVERSATION -> {
                if (characterView == null) startOverlay()
                openChatBar(showKeyboard = false)
                enterConversation()
            }
            ACTION_LIVE_COMMENT -> maybeLiveComment()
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

        bindHudActions(hud)
        setupCharacterWebView(charView.findViewById(R.id.characterWebView))
        attachCharacterGestures(charView.findViewById(R.id.characterTouch), charView, charParams)
        charView.findViewById<View>(R.id.characterBubble)?.let { attachDrag(it, charView, charParams) }

        characterView = charView
        characterParams = charParams
        hudView = hud
        applyCharacterScale(characterScale)
        applyDebugVisibility()
        hud.setOnLongClickListener {
            toggleDebugPanel()
            true
        }
        windowManager?.addView(charView, charParams)
        windowManager?.addView(hud, hudParams)

        updateUi()
        applyHudExpanded(!OverlayPrefs.isMinimized(this))
        startTickLoop()
        startDebugLoop()
        startAutoWalk()
        startBlinkLoop()
        startActivityLoop()
        startScreenAwarenessLoop()
        LiveScreenHub.maskProvider = { ownWindowRects() }
        checkMorningWakeUp()
        lastUnlockCount = Wardrobe.unlockedCount(stats.affection)
        updateLiveBadge()
        refreshEdgeButton()
        planPrank()
        serviceScope.launch {
            delay(6_000L)
            refreshWeather()
            updateSpecialDay(announce = true)
        }
    }

    /** Seed fase waktu dan jadwalkan "bangun tidur" sekali sehari bila start saat pagi. */
    private fun checkMorningWakeUp() {
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        behaviorScheduler.seedPhase(hour)
        if (behaviorScheduler.phase(hour) != BehaviorScheduler.TimePhase.MORNING) return
        if (OverlayPrefs.getLastWakeDay(this) == cal.get(Calendar.DAY_OF_YEAR)) return

        OverlayPrefs.setLastWakeDay(this, cal.get(Calendar.DAY_OF_YEAR))
        serviceScope.launch {
            delay(900L)
            if (characterView != null && currentActivity != HikariActivity.TALK) {
                applyDecision(behaviorScheduler.wakeUpDecision(stats, hour), manual = false)
            }
        }
    }

    private fun characterContainer(): View? =
        characterView?.findViewById(R.id.characterContainer)

    private fun characterWebView(): WebView? =
        characterView?.findViewById(R.id.characterWebView)

    private fun characterTouch(): View? =
        characterView?.findViewById(R.id.characterTouch)

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupCharacterWebView(webView: WebView) {
        // Aset (three.js, mesin karakter, hikari.glb) dilayani lewat origin https appassets.
        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView.setBackgroundColor(Color.TRANSPARENT)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = true
        webView.settings.allowContentAccess = true
        @Suppress("DEPRECATION")
        webView.settings.allowFileAccessFromFileURLs = true
        @Suppress("DEPRECATION")
        webView.settings.allowUniversalAccessFromFileURLs = true
        webView.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        webView.isClickable = false
        webView.isFocusable = false
        webView.isLongClickable = false
        webView.addJavascriptInterface(CharacterBridge(), "Android")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

            // Renderer WebView mati (mis. kehabisan memori): jangan ikut menutup aplikasi.
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                try {
                    (view.parent as? android.view.ViewGroup)?.removeView(view)
                    view.destroy()
                } catch (_: Exception) {}
                show3DFallback("renderer 3D berhenti" + if (detail.didCrash()) " (crash)" else " (memori)")
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                view.setBackgroundColor(Color.TRANSPARENT)
                sendToCharacter("setAction", currentActivity.name.lowercase())
                applyWardrobe()
                sendToCharacter("window.hkAccessory", shownSpecial)
            }
        }
        webView.loadUrl("https://appassets.androidplatform.net/assets/hikari3d.html")
    }

    private fun sendToCharacter(fn: String, arg: String) {
        if (use3DFallback) return
        val webView = characterWebView() ?: return
        val safeArg = arg.replace("\\", "\\\\").replace("'", "\\'")
        webView.post { webView.evaluateJavascript("$fn('$safeArg')", null) }
    }

    private fun show3DFallback(reason: String) {
        if (use3DFallback) return
        use3DFallback = true
        android.util.Log.w("HikariOverlay", "3D fallback: $reason")
        serviceScope.launch {
            android.widget.Toast.makeText(
                this@OverlayService,
                "3D gagal, pakai 2D: ${reason.take(120)}",
                android.widget.Toast.LENGTH_LONG
            ).show()
            // Delay hiding WebView so diagnostic status in HTML is visible briefly
            delay(3500)
            characterWebView()?.visibility = View.GONE
            characterView?.findViewById<ImageView>(R.id.characterFallback)?.apply {
                setImageResource(R.drawable.hikari_idle)
                visibility = View.VISIBLE
            }
        }
    }

    private inner class CharacterBridge {
        @JavascriptInterface
        fun on3DError(msg: String) {
            show3DFallback(msg)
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
        val resetSize = view.findViewById<Button>(R.id.btnResetSize)

        toggle.setOnClickListener {
            applyHudExpanded(view.findViewById<View>(R.id.hudPanel).visibility != View.VISIBLE)
        }
        close.setOnClickListener { stopOverlay(); stopSelf() }

        chat.setOnClickListener {
            if (chatView == null) openChatBar(showKeyboard = true) else closeChatBar()
        }

        val voice = view.findViewById<Button>(R.id.btnVoice)
        voice.setOnClickListener {
            openChatBar(showKeyboard = false)
            if (speech.isListening()) stopOverlayListening() else startOverlayListening()
        }

        view.findViewById<Button>(R.id.btnLive)?.setOnClickListener {
            if (LiveScreenHub.isOn) {
                LiveScreenService.send(this, LiveScreenService.ACTION_STOP)
                showBubble("Oke, aku berhenti lihat layarmu.")
            } else {
                openActivity(LiveConsentActivity::class.java)
            }
        }
        view.findViewById<Button>(R.id.btnGame)?.setOnClickListener {
            openActivity(MiniGameActivity::class.java)
        }

        jump.setOnClickListener {
            characterContainer()?.let { playJumpAnimation(it) }
            enterActivity(HikariActivity.JUMP, manual = true)
        }

        walk.setOnClickListener {
            if (currentActivity == HikariActivity.WALK) {
                enterActivity(HikariActivity.IDLE, manual = true)
            } else {
                enterActivity(HikariActivity.WALK, manual = true)
            }
        }

        feed.setOnClickListener {
            val i = Intent(this, FoodActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(i)
        }
        drink.setOnClickListener { enterActivity(HikariActivity.DRINK, manual = true) }
        play.setOnClickListener { enterActivity(HikariActivity.PLAY, manual = true) }
        rest.setOnClickListener { enterActivity(HikariActivity.SLEEP, manual = true) }
        dance.setOnClickListener { enterActivity(HikariActivity.DANCE, manual = true) }

        shuffle.setOnClickListener {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val decision = behaviorScheduler.decide(stats, hour, System.currentTimeMillis())
            applyDecision(decision.copy(speak = true), manual = true)
        }

        resetSize.setOnClickListener {
            characterScale = 1f
            applyCharacterScale(characterScale)
            OverlayPrefs.setCharacterScale(this@OverlayService, characterScale)
            showBubble("Ukuran dikembalikan~")
            vibrate(30L)
        }
    }

    private fun attachCharacterGestures(
        target: View,
        root: View,
        params: WindowManager.LayoutParams
    ) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f

        target.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)

            // Pinch dan jeda setelah pinch tidak boleh jadi tap/drag.
            if (isPinching || event.pointerCount > 1 ||
                System.currentTimeMillis() < suppressGestureUntil
            ) {
                if (event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL
                ) {
                    isDragging = false
                    // Kalau onScaleEnd terlewat (gestur dibatalkan), jangan biarkan
                    // suppressGestureUntil=Long.MAX_VALUE mengunci semua sentuhan.
                    if (isPinching) {
                        isPinching = false
                        suppressGestureUntil = System.currentTimeMillis() + 350L
                        autoWalkPausedUntil = System.currentTimeMillis() + 1_200L
                        OverlayPrefs.setCharacterScale(this@OverlayService, characterScale)
                    }
                }
                return@setOnTouchListener true
            }

            gestureDetector.onTouchEvent(event)

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (prankJob?.isActive == true) {
                        // Ketahuan saat ngumpet: sentuhan ini jadi "BA!", bukan geser/ketuk biasa.
                        prankCaught = true
                        wasDragged = false
                        tapCooldownUntil = System.currentTimeMillis() + 1_500L
                        suppressGestureUntil = System.currentTimeMillis() + 600L
                        return@setOnTouchListener true
                    }
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    wasDragged = false
                    isDragging = true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    // isDragging false = sentuhan awalnya dipakai untuk "ketahuan" saat usil.
                    if (isDragging && (abs(dx) > 8 || abs(dy) > 8)) wasDragged = true
                    if (wasDragged) {
                        val maxX = (resources.displayMetrics.widthPixels - root.width.coerceAtLeast(1)).coerceAtLeast(0)
                        val maxY = (resources.displayMetrics.heightPixels - root.height.coerceAtLeast(1)).coerceAtLeast(0)
                        params.x = (initialX + dx).coerceIn(0, maxX)
                        params.y = (initialY + dy).coerceIn(0, maxY)
                        try { windowManager?.updateViewLayout(root, params) } catch (_: Exception) {}
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragging = false
                    autoWalkPausedUntil = System.currentTimeMillis() + 1_500L
                    if (wasDragged) {
                        OverlayPrefs.savePosition(this@OverlayService, params.x, params.y)
                    }
                }
            }
            true
        }
    }

    private fun handleCharacterTap(e: MotionEvent) {
        val now = System.currentTimeMillis()
        if (now < tapCooldownUntil) return
        // Ketuk saat Hikari bicara = sela: diam dan (di mode ngobrol) langsung mendengarkan.
        if (voiceEnginesReady && voiceEngine.isSpeaking) {
            tapCooldownUntil = now + 350L
            interruptHikari()
            return
        }
        tapCooldownUntil = now + 350L
        bumpInteraction(funDelta = 3, affectionDelta = 1, moodDelta = 2)
        sendTouchToModel("tap", e)
        showHearts("♥")
        if (use3DFallback) characterContainer()?.let { playJumpAnimation(it) }
        showBubble(pickTapLine())
        vibrate(25L)
        playTone()
    }

    /** Ketuk dua kali Hikari = buka bar chat (seperti memanggil asisten). */
    private fun handleCharacterDoubleTap(e: MotionEvent) {
        bumpInteraction(funDelta = 4, affectionDelta = 2, moodDelta = 3)
        sendTouchToModel("double", e)
        showHearts("♥")
        vibrate(30L)
        if (chatView == null) {
            openChatBar(showKeyboard = true)
            showBubble(pick("Iya? Mau ngobrol apa~", "Aku di sini, tanya aja~"))
        } else {
            showBubble(pick("Wah, semangat banget~!", "Hihi~"))
        }
    }

    private fun handleCharacterLongPress(e: MotionEvent) {
        bumpInteraction(affectionDelta = 6, moodDelta = 4)
        sendTouchToModel("long", e)
        showHearts("♥♥♥")
        showBubble(pick("Pelukan hangat... ♥", "Aku senang banget kamu di sini~"))
        vibrate(80L)
    }

    private fun handleCharacterSwipe(e: MotionEvent) {
        bumpInteraction(funDelta = 5, moodDelta = 3)
        sendTouchToModel("swipe", e)
        showHearts("✨")
        showBubble(pick("Wih, kena angin~", "Halo! Aku kaget tadi 😆"))
        vibrate(30L)
    }

    private fun sendTouchToModel(type: String, e: MotionEvent) {
        val fallbackAction = when (type) {
            "double" -> "play"
            "long" -> "happy"
            "swipe" -> "jump"
            else -> "happy"
        }
        if (use3DFallback) {
            setExpression(fallbackAction)
            return
        }
        val bounds = characterTouch()
        val w = bounds?.width?.takeIf { it > 0 } ?: 1
        val h = bounds?.height?.takeIf { it > 0 } ?: 1
        val nx = (e.x / w).coerceIn(0f, 1f)
        val ny = (e.y / h).coerceIn(0f, 1f)
        val safeType = type.replace("\\", "\\\\").replace("'", "\\'")
        val webView = characterWebView() ?: return
        webView.post {
            webView.evaluateJavascript("window.onTouch('$safeType', $nx, $ny)", null)
        }
    }

    private fun showHearts(text: String) {
        val hearts = characterView?.findViewById<TextView>(R.id.characterHearts) ?: return
        hearts.text = text
        hearts.animate().cancel()
        hearts.alpha = 1f
        hearts.translationY = 0f
        hearts.visibility = View.VISIBLE
        hearts.animate()
            .translationY(-46f)
            .alpha(0f)
            .setDuration(900L)
            .withEndAction {
                hearts.visibility = View.GONE
                hearts.alpha = 1f
                hearts.translationY = 0f
            }
            .start()
    }

    private fun vibrate(durationMs: Long) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.let {
                if (it.hasVibrator()) {
                    it.vibrate(
                        VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                }
            }
        } catch (_: Exception) {}
    }

    private fun playTone() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 30)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 70)
            serviceScope.launch {
                try { delay(140L) } finally { tone.release() }
            }
        } catch (_: Exception) {}
    }

    private fun startInertia(velocityX: Float, velocityY: Float) {
        val params = characterParams ?: return
        val view = characterView ?: return
        flingJob?.cancel()
        autoWalkPausedUntil = System.currentTimeMillis() + 1_800L
        var vx = velocityX / 1000f
        var vy = velocityY / 1000f
        flingJob = serviceScope.launch {
            while (isActive && (abs(vx) > 0.15f || abs(vy) > 0.15f)) {
                delay(16L)
                val maxX = (resources.displayMetrics.widthPixels - view.width.coerceAtLeast(1)).coerceAtLeast(0)
                val maxY = (resources.displayMetrics.heightPixels - view.height.coerceAtLeast(1)).coerceAtLeast(0)
                params.x = (params.x + (vx * 16f).toInt()).coerceIn(0, maxX)
                params.y = (params.y + (vy * 16f).toInt()).coerceIn(0, maxY)
                try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
                vx *= 0.92f
                vy *= 0.92f
            }
            OverlayPrefs.savePosition(this@OverlayService, params.x, params.y)
        }
    }

    private fun applyCharacterScale(scale: Float) {
        characterScale = scale.coerceIn(0.6f, 2.0f)
        val params = characterParams ?: return
        val view = characterView ?: return
        val base = dp((140f * characterScale).roundToInt())
        params.width = maxOf(base, bubbleWidth)
        params.height = dp((180f * characterScale).roundToInt()) + bubbleExtra
        characterContainer()?.let { box ->
            box.layoutParams = box.layoutParams.apply { width = base }
            if (bubbleWidth == 0) box.translationX = 0f
        }
        val maxX = (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0)
        val maxY = (resources.displayMetrics.heightPixels - params.height).coerceAtLeast(0)
        params.x = params.x.coerceIn(0, maxX)
        params.y = params.y.coerceIn(0, maxY)
        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
    }

    private fun toggleDebugPanel() {
        debugVisible = !debugVisible
        OverlayPrefs.setDebugVisible(this, debugVisible)
        applyDebugVisibility()
        showBubble(if (debugVisible) "Debug panel aktif" else "Debug panel mati")
        vibrate(20L)
    }

    private fun applyDebugVisibility() {
        characterView?.findViewById<TextView>(R.id.characterDebug)?.visibility =
            if (debugVisible) View.VISIBLE else View.GONE
    }

    private fun startDebugLoop() {
        debugJob?.cancel()
        debugJob = serviceScope.launch {
            while (isActive) {
                delay(700L)
                if (!debugVisible) continue
                val label = characterView?.findViewById<TextView>(R.id.characterDebug) ?: continue
                val webView = characterWebView() ?: continue
                webView.evaluateJavascript(
                    "window.getDiagnostics ? window.getDiagnostics() : 'no-diagnostic'"
                ) { raw ->
                    val diag = raw?.trim('"')?.replace("\\", "") ?: "-"
                    val size = String.format(Locale.US, "%.2f", characterScale)
                    label.text =
                        "$diag | size=${size}x | act=${currentActivity.name}\n" +
                        "why=$debugCause\nresult=$debugResult"
                }
            }
        }
    }

    /**
     * Chat bar mengambang: tetap di atas aplikasi lain, tidak membuka Activity.
     * Jendela dibuat focusable hanya saat bar ini terbuka supaya EditText bisa menerima ketikan.
     */
    private fun openChatBar(showKeyboard: Boolean = true) {
        chatView?.let { existing ->
            if (showKeyboard) focusChatInput(existing)
            return
        }

        val manager = windowManager ?: return
        val inflater = getSystemService(LAYOUT_INFLATER_SERVICE) as? LayoutInflater ?: return
        val view = inflater.inflate(R.layout.overlay_chat_bar, null)
        // Bar ala Gemini: selebar layar, menempel di bawah, ikut naik di atas keyboard.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            x = 0
            y = dp(12)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        val input = view.findViewById<EditText>(R.id.overlayChatInput)
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitOverlayChat()
                true
            } else false
        }
        input.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                closeChatBar()
                true
            } else false
        }

        // Ketik -> tombol kirim muncul menggantikan mic (seperti Gemini).
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                val typing = !s.isNullOrBlank()
                view.findViewById<View>(R.id.btnOverlaySend)?.visibility = if (typing) View.VISIBLE else View.GONE
                view.findViewById<View>(R.id.btnOverlayMic)?.visibility = if (typing) View.GONE else View.VISIBLE
            }
        })

        view.findViewById<View>(R.id.btnOverlaySend).setOnClickListener { submitOverlayChat() }
        view.findViewById<View>(R.id.btnOverlayMic).setOnClickListener {
            if (speech.isListening()) stopOverlayListening() else startOverlayListening()
        }
        view.findViewById<View>(R.id.btnOverlayLive)?.setOnClickListener { enterConversation() }
        view.findViewById<View>(R.id.btnLiveEnd)?.setOnClickListener { endConversation(announce = true) }
        view.findViewById<View>(R.id.btnLiveMute)?.setOnClickListener { toggleConversationMute() }
        view.findViewById<View>(R.id.btnLiveScreen)?.setOnClickListener { toggleScreenShare() }
        view.findViewById<View>(R.id.btnOverlayShareScreen)?.setOnClickListener {
            view.findViewById<View>(R.id.overlayChatActionsScroll)?.visibility = View.GONE
            setMoreIcon(view, false)
            toggleScreenShare()
        }
        // "+" membuka menu; saat menu terbuka ikon jadi "x" untuk menutup MENU saja (bukan bar).
        view.findViewById<View>(R.id.btnOverlayMore)?.setOnClickListener {
            val actions = view.findViewById<View>(R.id.overlayChatActionsScroll)
            val open = actions.visibility != View.VISIBLE
            actions.visibility = if (open) View.VISIBLE else View.GONE
            setMoreIcon(view, open)
        }
        view.findViewById<View>(R.id.btnOverlayVoiceSettings).setOnClickListener {
            openActivity(SettingsActivity::class.java)
        }
        view.findViewById<View>(R.id.btnOverlayHistory)?.setOnClickListener {
            openActivity(com.hikari.pocketcompanion.ui.HistoryActivity::class.java)
        }
        view.findViewById<View>(R.id.btnOverlayThread)?.setOnClickListener {
            historyVisible = !historyVisible
            OverlayPrefs.setChatThreadVisible(this, historyVisible)
            renderChatHistory()
        }
        view.findViewById<View>(R.id.btnOverlaySuggestions)?.setOnClickListener {
            val chips = view.findViewById<View>(R.id.overlayQuickRepliesScroll)
            chips.visibility = if (chips.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        // Ketuk di luar bar = tutup (kecuali mode ngobrol, sedang mendengarkan / mengetik).
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE &&
                !conversationMode &&
                !(voiceEnginesReady && speech.isListening()) &&
                input.text.isNullOrBlank()
            ) {
                closeChatBar()
            }
            false
        }
        attachChatHandleDrag(view.findViewById(R.id.overlayChatHandle), view, params)

        try {
            manager.addView(view, params)
        } catch (e: Exception) {
            android.util.Log.w("HikariOverlay", "Gagal buka chat bar: ${e.message}")
            return
        }
        chatView = view
        chatParams = params
        historyVisible = OverlayPrefs.isChatThreadVisible(this)
        renderQuickReplies()
        renderChatHistory()
        updateLiveBadge()
        edgeView?.visibility = View.GONE
        if (voiceEnginesReady && speech.isListening()) updateMicButton(true)
        if (showKeyboard) focusChatInput(view)
    }

    private fun focusChatInput(view: View) {
        val input = view.findViewById<EditText>(R.id.overlayChatInput) ?: return
        view.post {
            input.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        try { imm.hideSoftInputFromWindow(view.windowToken, 0) } catch (_: Exception) {}
    }

    /** Handle kecil untuk memindahkan chat bar tanpa menimpa posisi karakter. */
    private fun attachChatHandleDrag(
        handle: View,
        root: View,
        params: WindowManager.LayoutParams
    ) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f

        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - touchY).toInt()
                    val maxY = (resources.displayMetrics.heightPixels - root.height.coerceAtLeast(1)).coerceAtLeast(0)
                    // Bar menempel di bawah (gravity BOTTOM): hanya geser naik/turun.
                    params.x = 0
                    params.y = (initialY - dy).coerceIn(0, maxY)
                    try { windowManager?.updateViewLayout(root, params) } catch (_: Exception) {}
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    autoWalkPausedUntil = System.currentTimeMillis() + 2_500L
                    // Geser ke bawah dari posisi paling bawah = tutup bar.
                    if (event.actionMasked == MotionEvent.ACTION_UP &&
                        event.rawY - touchY > dp(70) && params.y <= dp(12)
                    ) {
                        root.post { closeChatBar() }
                    }
                }
            }
            true
        }
    }

    private fun setMoreIcon(view: View, menuOpen: Boolean) {
        view.findViewById<ImageView>(R.id.btnOverlayMore)?.setImageResource(
            if (menuOpen) R.drawable.ic_ui_close else R.drawable.ic_ui_plus
        )
    }

    private fun submitOverlayChat() {
        val view = chatView ?: return
        val input = view.findViewById<EditText>(R.id.overlayChatInput) ?: return
        val text = input.text.toString().trim()
        if (text.isBlank()) {
            updateChatStatus(getString(R.string.overlay_chat_empty))
            return
        }
        if (voiceEnginesReady && speech.isListening()) stopOverlayListening()
        input.text.clear()
        hideKeyboard(view)
        // Balasan dibacakan bila auto-TTS aktif; VoiceEngine tetap mengecek preferensi.
        handleUserMessage(text, speakReply = true)
    }

    private fun closeChatBar(cancelListening: Boolean = true) {
        val view = chatView ?: return
        if (conversationMode) endConversation(announce = false)
        if (cancelListening && voiceEnginesReady && speech.isListening()) {
            speech.cancel()
            speechSpeaking = false
        }
        hideKeyboard(view)
        try { windowManager?.removeView(view) } catch (_: Exception) {}
        chatView = null
        chatParams = null
        historyVisible = false
        if (OverlayPrefs.isEdgeButtonEnabled(this)) edgeView?.visibility = View.VISIBLE
    }

    /**
     * Status kecil di atas kolom ketik. Gaya Gemini: hanya tampil saat ada proses
     * (mendengar, berpikir, melihat layar, error); balasan cukup di bubble Hikari.
     */
    private fun updateChatStatus(text: String) {
        val status = chatView?.findViewById<TextView>(R.id.overlayChatStatus) ?: return
        status.text = text
        val idle = text.isBlank() || text == getString(R.string.overlay_chat_status) ||
            text.startsWith("💬") || text.startsWith("🤖") ||
            (text.startsWith("💭") && !text.contains("berpikir"))
        status.visibility = if (idle) View.GONE else View.VISIBLE
    }

    private fun updateMicButton(listening: Boolean) {
        val mic = chatView?.findViewById<ImageView>(R.id.btnOverlayMic) ?: return
        mic.setImageResource(if (listening) R.drawable.ic_ui_stop else R.drawable.ic_ui_mic)
        mic.contentDescription = getString(
            if (listening) R.string.overlay_chat_mic_stop else R.string.overlay_chat_mic
        )
    }

    /** Pasang callback STT/TTS sekali; engine dibuat malas supaya hemat saat chat biasa. */
    private fun ensureOverlayVoice() {
        if (voiceEnginesReady) return

        voiceEngine.setReadyListener { ok ->
            if (!ok) updateChatStatus(getString(R.string.overlay_chat_tts_unavailable))
        }
        voiceEngine.onSpeakingChanged = { speaking ->
            serviceScope.launch { onHikariSpeakingChanged(speaking) }
        }

        speech.onState = { state ->
            when (state) {
                SpeechInputEngine.State.LISTENING -> {
                    speechSpeaking = true
                    if (conversationMode) refreshLiveLabel()
                    else updateChatStatus(getString(R.string.overlay_chat_listening))
                    updateMicButton(true)
                }
                SpeechInputEngine.State.PROCESSING -> {
                    speechSpeaking = false
                    if (conversationMode) setLiveLabel("Memahami...")
                    else updateChatStatus(getString(R.string.overlay_chat_processing))
                    updateMicButton(false)
                }
                SpeechInputEngine.State.IDLE -> {
                    speechSpeaking = false
                    updateMicButton(false)
                }
            }
        }
        speech.onPartial = { text ->
            if (text.isNotBlank()) {
                if (conversationMode) {
                    // Sela dengan suara: kata-kata baru yang bukan gema suara Hikari.
                    if (voiceEngine.isSpeaking && isUserVoice(text)) interruptHikari(listen = false)
                    if (!voiceEngine.isSpeaking) setLiveLabel("🎤 $text")
                } else {
                    updateChatStatus("🎤 Kamu: $text")
                }
            }
        }
        speech.onText = { text ->
            updateMicButton(false)
            if (conversationMode && voiceEngine.isSpeaking && !isUserVoice(text)) {
                // Yang terdengar cuma suara Hikari sendiri: dengarkan lagi.
                scheduleConversationListen(300L)
            } else {
                conversationMisses = 0
                if (voiceEngine.isSpeaking) voiceEngine.stop()
                handleUserMessage(text, speakReply = true)
            }
        }
        speech.onError = { message ->
            speechSpeaking = false
            updateMicButton(false)
            if (conversationMode) onConversationSpeechError(message) else updateChatStatus(message)
        }

        voiceEnginesReady = true
    }

    /** Mikrofon aktif HANYA setelah tombol mic ditekan dan izin diberikan. */
    private fun startOverlayListening(interruptSpeech: Boolean = true) {
        openChatBar(showKeyboard = false)
        ensureOverlayVoice()
        if (speech.isListening()) return
        if (interruptSpeech) voiceEngine.stop()

        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            updateChatStatus(getString(R.string.overlay_chat_need_permission))
            updateMicButton(false)
            val permissionIntent = Intent(this, MicPermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                startActivity(permissionIntent)
            } catch (e: Exception) {
                updateChatStatus("Gagal meminta izin mikrofon: ${e.message ?: "coba lagi ya"}")
            }
            return
        }
        if (!speech.isAvailable()) {
            updateChatStatus(getString(R.string.overlay_chat_stt_unavailable))
            updateMicButton(false)
            return
        }

        updateChatStatus(getString(R.string.overlay_chat_listening))
        updateMicButton(true)
        speech.start()
    }

    private fun stopOverlayListening() {
        if (voiceEnginesReady && speech.isListening()) speech.cancel()
        speechSpeaking = false
        updateMicButton(false)
        if (chatView != null) updateChatStatus(getString(R.string.overlay_chat_stopped))
    }

    private fun handleUserMessage(text: String, speakReply: Boolean = false) {
        history.add(CompanionMessage(text, MessageSender.USER))
        trimHistory()
        ChatLog.append(this, fromUser = true, text = text)
        appendHistoryLine(true, text)
        LiveScreenService.lastInteractionAt = System.currentTimeMillis()
        conversationListenJob?.cancel()
        if (conversationMode) setLiveLabel("Berpikir...")

        // Pengguna mengajak bicara: hentikan aktivitas mandiri apa pun dan dengarkan.
        val now = System.currentTimeMillis()
        lastUserTalkAt = now
        behaviorScheduler.noteUserTalk(now)
        bumpInteraction(funDelta = 5, affectionDelta = 2, moodDelta = 2, persist = false)

        // Pamit di mode ngobrol: tutup mikrofonnya.
        if (conversationMode && TALK_EXIT.matches(text.trim())) {
            chatReplyJob?.cancel()
            endConversation(announce = false)
            finishChatReply(HybridBrain.Reply(text = "Oke, ngobrolnya udahan dulu ya~ Panggil aku lagi kapan aja!",
                expression = "wave", cause = "pamit", result = "mode ngobrol selesai", source = "perintah lokal"), speakReply = true)
            return
        }

        // 0) Tugas berisiko yang tadi ditunda: User setuju membukanya di Termux.
        val pendingTask = pendingTermuxTask
        if (pendingTask != null && OPEN_TERMUX_REPLY.containsMatchIn(text)) {
            pendingTermuxTask = null
            val opened = AssistantTask.openInTermux(this, pendingTask)
            enterActivity(HikariActivity.TALK, manual = true)
            finishChatReply(HybridBrain.Reply(
                text = if (opened) "Oke, aku buka di Termux. Jawab sendiri pertanyaan y/N dari AI Agent ya~"
                else "Maaf, Termux gagal dibuka. Kalau perlu, izinkan Termux \"tampil di atas aplikasi lain\" lalu coba lagi.",
                expression = if (opened) "happy" else "sad", cause = "Mode Asisten", result = "buka Termux",
                source = "perintah lokal"), speakReply)
            return
        }

        // 1) Perintah lokal: instan, offline, TIDAK pernah dikirim ke AI.
        //    Saat Live aktif, hanya kontrol Live yang lokal; sisanya ke AI vision.
        val liveActive = LiveScreenHub.state == LiveScreenHub.State.ACTIVE && TermuxAgentBridge.isReady(this)
        val command = if (liveActive) {
            AssistantRouter.liveControl(text)?.let {
                HybridBrain.Reply(text = it.reply, expression = it.expression, intent = it.intent,
                    cause = "kontrol Live", result = "aksi ${it.intent}", source = "perintah lokal")
            } ?: hybridBrain.openCommand(text)
        } else hybridBrain.command(text, stats)
        if (command != null) {
            chatReplyJob?.cancel()
            enterActivity(command.activity ?: HikariActivity.TALK, manual = true)
            applyBrainSideEffects(command.intent)
            finishChatReply(command, speakReply)
            return
        }

        // 1b) Mode Asisten: tugas di HP (file, folder, baterai...) -> AI Agent asli dengan run_bash.
        if (AssistantTask.isTask(text) && TermuxAgentBridge.isTermuxInstalled(this)) {
            runAssistantTask(text, speakReply)
            return
        }

        // 2) Obrolan bebas: balasan lokal langsung tampil supaya bubble tidak "ngingat".
        chatReplyJob?.cancel()
        enterActivity(HikariActivity.TALK, manual = true)
        hybridBrain.observe(text)

        val mode = OverlayPrefs.getResponseMode(this)
        val contextSnapshot = history.toList()

        // Layar sedang dibagikan: jawab HANYA dengan melihat layar. Jangan diam-diam pindah ke
        // obrolan biasa (jawabannya jadi tidak nyambung dengan layar); bilang jujur kalau gagal.
        if (LiveScreenHub.isOn) {
            val screenProblem = when {
                !TermuxAgentBridge.isReady(this) -> "AI Agent Termux belum siap"
                LiveScreenHub.state == LiveScreenHub.State.BLOCKED -> "aplikasi ini dilindungi, jadi layarnya aku tutup"
                LiveScreenHub.state == LiveScreenHub.State.PAUSED -> "bagikan layar lagi dijeda"
                else -> null
            }
            if (screenProblem != null) {
                finishChatReply(liveNotice("Maaf, aku nggak bisa lihat layarnya: $screenProblem.", screenProblem), speakReply)
                return
            }
            showBubble("Bentar, aku lihat layarnya dulu~", durationMs = 20_000)
            updateChatStatus("👀 Hikari melihat layar...")
            if (conversationMode) setLiveLabel("Live + layar • melihat layar...")
            showTemporaryExpression("think", 4_000L)
            chatReplyJob = serviceScope.launch {
                var visionError = "layarnya belum ketangkap"
                // Dua kali coba: frame terbaru, lalu (bila gagal) frame segar berikutnya.
                for (attempt in 0 until 2) {
                    if (attempt == 1) {
                        if (conversationMode) setLiveLabel("Live + layar • mencoba lagi...")
                        delay(1_500L)
                    }
                    val frame = LiveScreenHub.latestFrame(maxAgeMs = 60_000L)
                    if (frame == null) {
                        delay(2_000L) // tunggu tangkapan layar berikutnya (tiap 3 dtk)
                        continue
                    }
                    val vision = hybridBrain.askAboutScreen(contextSnapshot, stats, text, frame, LiveScreenHub.currentLabel)
                    if (vision != null) {
                        finishChatReply(vision, speakReply)
                        return@launch
                    }
                    visionError = hybridBrain.lastAiError ?: "tanpa jawaban"
                }
                updateChatStatus("⚠ Live gagal ($visionError)")
                debugCause = "Bagikan Layar Live"
                debugResult = "vision gagal: $visionError"
                finishChatReply(
                    liveNotice("Maaf, aku gagal lihat layarnya barusan. Coba tanya lagi ya~", visionError),
                    speakReply
                )
            }
            return
        }

        if (mode == OverlayPrefs.MODE_FAST) {
            chatReplyJob = serviceScope.launch {
                finishChatReply(hybridBrain.localReply(text, contextSnapshot, stats, cause = "mode Cepat"), speakReply)
            }
            return
        }

        maybeAskTermuxPermission()

        chatReplyJob = serviceScope.launch {
            // serviceScope memakai Main.immediate; rule-based tidak melakukan I/O,
            // jadi bubble terisi pada frame yang sama (tanpa jeda).
            val localReply = hybridBrain.localReply(text, contextSnapshot, stats)
            if (mode == OverlayPrefs.MODE_AI && TermuxAgentBridge.isTermuxInstalled(this@OverlayService)) {
                showBubble("Hmm... bentar ya~", durationMs = 9_000)
                updateChatStatus("💭 Hikari sedang berpikir...")
                showTemporaryExpression("think", 4_000L)
            } else {
                showBubble(localReply.text, durationMs = 9_000)
                updateChatStatus("💭 ${localReply.text}")
            }

            // Coba AI Agent Termux. isAiConfigured() = Termux terpasang; kalau gagal,
            // HybridBrain mengembalikan null dan error disimpan di lastAiError.
            // 3) AI menyusul. Jawaban one-shot dari Termux menggantikan bubble lokal.
            val streamed = StringBuilder()
            var lastRefresh = 0L

            val aiReply = withTimeoutOrNull(AI_STREAM_TIMEOUT_MS) {
                hybridBrain.streamChat(contextSnapshot, stats) { delta ->
                    streamed.append(delta)
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastRefresh >= BUBBLE_STREAM_REFRESH_MS) {
                        lastRefresh = nowMs
                        val partial = streamed.toString()
                        updateBubbleText(partial)
                        updateChatStatus("🤖 $partial")
                    }
                }
            }

            if (aiReply != null) {
                finishChatReply(aiReply, speakReply)
            } else if (hybridBrain.lastAiError == HybridBrain.EMPTY_WANTS_TOOLS) {
                // Model ingin menjalankan perintah di HP: kerjakan lewat Mode Asisten.
                runAssistantTask(text, speakReply)
            } else {
                // AI lambat/gagal: pertahankan balasan lokal yang sudah tampil.
                val error = hybridBrain.lastAiError
                    ?: "timeout ${AI_STREAM_TIMEOUT_MS / 1000} detik"
                updateChatStatus("💭 ${localReply.text}")
                finishChatReply(localReply, speakReply)
                debugCause = hybridBrain.providerLabel()
                debugResult = "gagal dipakai, balasan lokal dipertahankan: $error"
                updateUi()
            }
        }
    }

    /** Tugas yang butuh persetujuan y/N di terminal; dibuka bila User menjawab "buka di Termux". */
    private var pendingTermuxTask: String? = null

    private fun runAssistantTask(text: String, speakReply: Boolean) {
        chatReplyJob?.cancel()
        pendingTermuxTask = null
        maybeAskTermuxPermission()
        enterActivity(HikariActivity.THINK, manual = true)
        showBubble("Oke, aku kerjakan lewat AI Agent ya~", durationMs = 20_000)
        updateChatStatus("🛠 Hikari mengerjakan tugas...")
        if (conversationMode) setLiveLabel("Mengerjakan tugas...")
        showTemporaryExpression("think", 6_000L)
        chatReplyJob = serviceScope.launch {
            val outcome = try {
                AssistantTask.run(this@OverlayService, text)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AssistantTask.Outcome(AssistantTask.Kind.FAILED, e.message ?: e.javaClass.simpleName)
            }
            val cmds = if (outcome.commands.isEmpty()) "" else
                "\n\nPerintah: " + outcome.commands.take(5).joinToString(" ; ")
            val reply = when (outcome.kind) {
                AssistantTask.Kind.DONE -> HybridBrain.Reply(
                    text = outcome.answer + cmds, expression = "happy",
                    cause = "Mode Asisten", result = "tugas selesai", source = "AI Agent (tugas)")
                AssistantTask.Kind.CONFIRM_OFF -> HybridBrain.Reply(
                    text = "Mode Asisten butuh konfirmasi AI Agent menyala dulu, biar perintah berisiko " +
                        "nggak jalan diam-diam. Buka Termux, jalankan ai-agent-chat.sh, ketik /confirm on, lalu suruh aku lagi ya~",
                    expression = "think", cause = "Mode Asisten", result = "konfirmasi AI Agent mati", source = "perintah lokal")
                AssistantTask.Kind.NEEDS_TERMUX -> {
                    pendingTermuxTask = text
                    HybridBrain.Reply(
                        text = "Tugas ini butuh persetujuanmu (perintah berisiko), jadi nggak aku jalankan dari sini." + cmds +
                            "\n\nBalas \"buka di Termux\" kalau mau lanjut di sana.",
                        expression = "think", cause = "Mode Asisten", result = "butuh konfirmasi di Termux", source = "perintah lokal")
                }
                AssistantTask.Kind.FAILED -> HybridBrain.Reply(
                    text = "Maaf, tugasnya gagal: ${outcome.answer}", expression = "sad",
                    cause = "Mode Asisten", result = "gagal", source = "perintah lokal")
            }
            finishChatReply(reply, speakReply)
        }
    }

    /**
     * Izin RUN_COMMAND Termux diminta sekali per sesi overlay, saat pertama kali
     * pengguna mengobrol bebas (mirip izin mikrofon). Ditolak -> tetap otak lokal.
     */
    private fun maybeAskTermuxPermission() {
        if (termuxPermissionAsked) return
        if (!TermuxAgentBridge.isTermuxInstalled(this)) return
        if (TermuxAgentBridge.hasRunCommandPermission(this)) return
        termuxPermissionAsked = true
        try {
            startActivity(
                Intent(this, TermuxPermissionActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            debugResult = "gagal minta izin Termux: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** Simpan balasan final ke riwayat, bubble, TTS, dan debug panel. */
    private fun finishChatReply(reply: HybridBrain.Reply, speakReply: Boolean) {
        history.add(CompanionMessage(reply.text, MessageSender.HIKARI))
        trimHistory()
        ChatLog.append(this, fromUser = false, text = reply.text)
        appendHistoryLine(false, reply.text)

        // Jawaban AI muncul bertahap kata demi kata; balasan lokal langsung utuh.
        if (reply.source.startsWith("AI")) revealBubble(reply.text) else showBubble(reply.text, durationMs = 9_000)
        OverlayPrefs.saveLastMessage(this, reply.text)
        val statusIcon = if (reply.source.startsWith("AI")) "🤖" else "💬"
        updateChatStatus("$statusIcon ${reply.text}")
        debugCause = reply.cause
        debugResult = reply.result

        val expression = reply.expression
            ?: EmotionEngine.toneForSpeech(reply.text, stats).expression
        showTemporaryExpression(expression, 6_000L)

        if (speakReply) {
            ensureOverlayVoice()
            val tone = EmotionEngine.toneForSpeech(reply.text, stats)
                .copy(expression = expression)
            // Di mode ngobrol Hikari selalu menjawab dengan suara (seperti Gemini Live).
            voiceEngine.speak(reply.text, tone, force = conversationMode)
        }
        if (conversationMode) {
            // Kalau suara tidak diputar, langsung dengarkan lagi; kalau diputar, tunggu selesai.
            scheduleConversationListen(if (voiceEngine.isSpeaking) 600L else 1_200L)
        }
        saveStats()
        updateUi()
    }

    private fun trimHistory() {
        while (history.size > HISTORY_LIMIT) history.removeAt(0)
    }

    /** Efek samping perintah yang menyentuh preferensi/service, bukan animasi 3D. */
    private fun applyBrainSideEffects(intent: String) {
        when (intent) {
            CommandRouter.INTENT_VOICE_OFF -> {
                if (voiceEnginesReady && speech.isListening()) speech.cancel()
                if (voiceEnginesReady) voiceEngine.stop()
                OverlayPrefs.setVoiceEnabled(this, false)
                updateMicButton(false)
                updateChatStatus("🔇 Suara dimatikan.")
            }
            CommandRouter.INTENT_VOICE_ON -> {
                OverlayPrefs.setVoiceEnabled(this, true)
                updateChatStatus("🔊 Suara Hikari aktif lagi.")
            }
            CommandRouter.INTENT_SCREEN_PAUSE ->
                if (LiveScreenHub.isOn) LiveScreenService.send(this, LiveScreenService.ACTION_PAUSE)
            CommandRouter.INTENT_SCREEN_STOP ->
                if (LiveScreenHub.isOn) LiveScreenService.send(this, LiveScreenService.ACTION_STOP)
            CommandRouter.INTENT_SETTINGS -> openActivity(SettingsActivity::class.java)
            AssistantRouter.INTENT_OPEN_GAME -> openActivity(MiniGameActivity::class.java)
            AssistantRouter.INTENT_OPEN_WARDROBE -> openActivity(WardrobeActivity::class.java)
            AssistantRouter.INTENT_OPEN_REMINDERS -> Unit
            AssistantRouter.INTENT_CHAT_CLEARED -> renderChatHistory()
            AssistantRouter.INTENT_WEATHER -> refreshWeather()
            AssistantRouter.INTENT_PRANK -> serviceScope.launch {
                delay(2_500L)
                startPeekPrank()
            }
            AssistantRouter.INTENT_LIVE_START -> {
                if (LiveScreenHub.isOn) {
                    LiveScreenService.send(this, LiveScreenService.ACTION_RESUME)
                } else {
                    openActivity(LiveConsentActivity::class.java)
                }
            }
            AssistantRouter.INTENT_LIVE_STOP -> LiveScreenService.send(this, LiveScreenService.ACTION_STOP)
            AssistantRouter.INTENT_LIVE_PAUSE -> LiveScreenService.send(this, LiveScreenService.ACTION_PAUSE)
            AssistantRouter.INTENT_LIVE_RESUME -> LiveScreenService.send(this, LiveScreenService.ACTION_RESUME)
        }
    }

    /** Perintah dari VoiceActivity tetap dieksekusi oleh overlay yang sama. */
    private fun runVoiceCommand(intent: Intent) {
        val activity = CommandRouter.activityFromName(
            intent.getStringExtra(EXTRA_COMMAND_ACTIVITY)
        ) ?: return
        val text = intent.getStringExtra(EXTRA_VOICE_TEXT).orEmpty()
        val cause = intent.getStringExtra(EXTRA_COMMAND_CAUSE).orEmpty()
            .ifBlank { "perintah suara pengguna" }
        val result = intent.getStringExtra(EXTRA_COMMAND_RESULT).orEmpty()
            .ifBlank { "aktivitas ${activity.label} dijalankan" }
        val expression = CommandRouter.sanitizeExpression(
            intent.getStringExtra(EXTRA_COMMAND_EXPRESSION)
        )

        val decision = behaviorScheduler
            .decisionFor(activity, stats, Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
            .copy(cause = cause, result = result, speak = false)
        applyDecision(decision, manual = true)

        if (text.isNotBlank()) {
            showBubble(text, durationMs = 9_000)
            OverlayPrefs.saveLastMessage(this, text)
            updateChatStatus("💬 $text")
        }
        if (expression != null) showTemporaryExpression(expression, 6_000L)
        debugCause = cause
        debugResult = result
        saveStats()
        updateUi()
    }

    /** Pengguna mulai bicara lewat mikrofon: hentikan aktivitas mandiri dan dengarkan. */
    private fun handleVoiceUserTalk(text: String) {
        val now = System.currentTimeMillis()
        lastUserTalkAt = now
        behaviorScheduler.noteUserTalk(now)
        enterActivity(HikariActivity.TALK, manual = true)
        showBubble(
            if (text.isBlank()) "Aku dengerin ya~" else "Aku dengerin: \"$text\"",
            durationMs = 3_000
        )
        showTemporaryExpression("talk", 2_000L)
    }

    /**
     * Balasan VoiceActivity ditampilkan di overlay dengan ekspresi sesuai intonasi.
     * TTS tetap diputar oleh VoiceActivity, jadi tidak ada dua TTS bersamaan.
     */
    private fun handleVoiceReply(text: String, expression: String) {
        if (text.isBlank()) return
        val now = System.currentTimeMillis()
        lastUserTalkAt = now
        behaviorScheduler.noteUserTalk(now)
        enterActivity(HikariActivity.TALK, manual = true)
        showBubble(text, durationMs = 9_000)
        OverlayPrefs.saveLastMessage(this, text)

        val action = expression.ifBlank { "talk" }
        showTemporaryExpression(action, 6_000L)
        debugCause = "percakapan suara"
        debugResult = "ekspresi=$action, bubble=9s"
        saveStats()
        updateUi()
    }

    /**
     * Kesadaran konteks ringan: cek aplikasi depan tiap 10 detik hanya saat layar menyala.
     * Tidak ada pengambilan gambar di sini — hanya packageName + label aplikasi.
     */
    /**
     * Pose "ikut nonton": HANYA saat Live menyala. Bila aplikasi depan adalah aplikasi video
     * (TikTok, YouTube, dll), Hikari balik badan & jongkok menghadap layar; komentar datang dari
     * Live (lihat LiveScreenService). Keluar dari aplikasi video / Live mati -> berdiri lagi.
     */
    private fun startScreenAwarenessLoop() {
        screenJob?.cancel()
        screenJob = serviceScope.launch {
            while (isActive) {
                delay(SCREEN_POLL_MS)
                if (characterView == null) continue
                if (!LiveScreenHub.isOn) {
                    if (currentActivity == HikariActivity.WATCH) enterActivity(HikariActivity.IDLE, manual = true)
                    lastScreenPackage = ""
                    continue
                }
                val app = screenDetector.currentApp(System.currentTimeMillis()) ?: continue
                if (app.packageName == packageName) continue // jendela Hikari sendiri
                val isVideo = app.category == ScreenCategory.VIDEO && !screenDetector.isSensitive(app.packageName)
                if (currentActivity == HikariActivity.WATCH && !isVideo) {
                    enterActivity(HikariActivity.IDLE, manual = true)
                }
                val newApp = app.packageName != lastScreenPackage
                lastScreenPackage = app.packageName
                // Masuk pose nonton saat aplikasi video baru dibuka, atau kembali nonton setelah
                // selesai ngobrol (Hikari diam/IDLE). Aktivitas lain yang sedang jalan dibiarkan.
                if (isVideo && (newApp || currentActivity == HikariActivity.IDLE) &&
                    currentActivity != HikariActivity.WATCH &&
                    currentActivity != HikariActivity.TALK && currentActivity != HikariActivity.SLEEP
                ) {
                    enterActivity(HikariActivity.WATCH, manual = true)
                }
            }
        }
    }

    /** Kotak layar (piksel) semua jendela Hikari yang sedang tampil, untuk ditutup di frame Live. */
    private fun ownWindowRects(): List<android.graphics.Rect> {
        val out = mutableListOf<android.graphics.Rect>()
        val loc = IntArray(2)
        for (v in listOf(characterView, hudView, chatView, edgeView)) {
            if (v == null || !v.isAttachedToWindow || v.visibility != View.VISIBLE || v.width <= 0) continue
            v.getLocationOnScreen(loc)
            out += android.graphics.Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
        }
        return out
    }

    private fun applyScreenReaction(reaction: ScreenReaction) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (reaction.activity != currentActivity) {
            val decision = behaviorScheduler.decisionFor(reaction.activity, stats, hour).copy(
                cause = reaction.cause,
                result = reaction.result,
                durationMs = reaction.durationMs,
                speak = false
            )
            applyDecision(decision, manual = true)
        }
        showBubble(reaction.comment, durationMs = reaction.durationMs)
        showTemporaryExpression(reaction.expression, reaction.durationMs)
        debugCause = reaction.cause
        debugResult = reaction.result
        lastBubbleAt = System.currentTimeMillis()
        OverlayPrefs.saveLastMessage(this, reaction.comment)
    }

    /**
     * Dipanggil hanya setelah AI berhasil mengenali makanan. Makanan tidak dikenal / AI gagal
     * tidak pernah sampai ke sini, jadi Hunger tidak naik tanpa alasan.
     */
    private fun handleFoodFeed(intent: Intent) {
        val categoryName = intent.getStringExtra(EXTRA_FOOD_CATEGORY).orEmpty()
        val category = try {
            FoodCategory.valueOf(categoryName)
        } catch (_: Exception) {
            FoodCategory.UNKNOWN
        }
        if (category == FoodCategory.UNKNOWN) {
            showBubble("Hmm... Hikari belum yakin itu makanan.")
            return
        }

        val label = intent.getStringExtra(EXTRA_FOOD_LABEL)
            ?.takeIf { it.isNotBlank() }
            ?: category.displayName
        val favorite = intent.getBooleanExtra(EXTRA_FOOD_FAVORITE, false)
        val result = FoodRecognitionResult(
            status = RecognitionStatus.SUCCESS,
            label = label,
            category = category,
            confidence = intent.getFloatExtra(EXTRA_FOOD_CONFIDENCE, 0f),
            source = intent.getStringExtra(EXTRA_FOOD_SOURCE).orEmpty().ifBlank { "unknown" }
        )
        val reaction = EmotionEngine.forFood(result, favorite, stats)

        stats = NeedsSystem.feed(stats, category, favorite)
        OverlayPrefs.saveLastInteraction(this, System.currentTimeMillis())
        enterActivity(HikariActivity.EAT, manual = true)
        showBubble(reaction.bubble, durationMs = 4_200L)
        if (reaction.hearts.isNotBlank()) showHearts(reaction.hearts)

        // Animasi makan lebih dulu, lalu ekspresi sesuai makanannya.
        serviceScope.launch {
            delay(1_200L)
            showTemporaryExpression(reaction.expression, 2_400L)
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
        checkWardrobeUnlock()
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

                val now = System.currentTimeMillis()
                val cal = Calendar.getInstance()
                val hour = cal.get(Calendar.HOUR_OF_DAY)
                var justReactedToTime = false
                // Reaksi terhadap perubahan waktu, tapi jangan potong pembicaraan pengguna.
                if (currentActivity != HikariActivity.TALK && now - lastUserTalkAt > 15_000L) {
                    val decision = behaviorScheduler.detectPhaseChange(hour, stats, now)
                    if (decision != null) {
                        if (decision.activity == HikariActivity.WAKE_UP) {
                            OverlayPrefs.setLastWakeDay(
                                this@OverlayService,
                                cal.get(Calendar.DAY_OF_YEAR)
                            )
                        }
                        applyDecision(decision, manual = false)
                        justReactedToTime = true
                    }
                }
                refreshWeather()
                val special = updateSpecialDay(announce = !justReactedToTime)
                if (!justReactedToTime && !special && !maybeBreakReminder() && !maybeGreet(cal) &&
                    !maybeDanceToMusic() && !maybePrank()
                ) maybeSpontaneous()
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
                val character = characterContainer() ?: continue
                if (currentActivity != HikariActivity.WALK || isDragging || prankJob?.isActive == true ||
                    System.currentTimeMillis() < autoWalkPausedUntil
                ) continue

                val screenW = resources.displayMetrics.widthPixels
                val width = view.width.takeIf { it > 0 } ?: dp(140)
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

                if (!isJumping && use3DFallback) {
                    character.scaleX = walkDirection.toFloat()
                    character.translationY = sin(step * 0.35).toFloat() * 4f
                    character.rotation = sin(step * 0.18).toFloat() * 1.5f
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
        if (use3DFallback) {
            characterContainer()?.let { character ->
                character.animate().cancel()
                character.translationY = 0f
                character.rotationY = 0f
                character.rotationX = 0f
                character.rotation = 0f
                character.scaleX = 1f
                character.scaleY = 1f
                character.cameraDistance = 12f * resources.displayMetrics.density
            }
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
            // Overlay mati >= 5 jam lalu dibuka pagi/siang: anggap Hikari sudah tidur semalam.
            val hourNow = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val sleptOvernight = minutes >= 5 * 60 && hourNow in 5..13
            val energyAfter = if (sleptOvernight) maxOf(stats.energy, 90)
            else (stats.energy - minutes / ENERGY_DRAIN_MINUTES).coerceAtLeast(0)
            stats = stats.copy(
                hunger = (stats.hunger - steps * 2).coerceAtLeast(0),
                funLevel = (stats.funLevel - steps * 2).coerceAtLeast(0),
                energy = energyAfter,
                mood = (stats.mood - steps).coerceAtLeast(0)
            ).clamped()
            saveStats()
        }
        OverlayPrefs.saveLastDecay(this, now)
    }

    /** Menit sejak energi terakhir turun (energi turun 1 tiap [ENERGY_DRAIN_MINUTES] menit). */
    private var energyMinutes = 0

    private fun applyPeriodicDecay() {
        // Energi ikut waktu: 100 -> 0 sekitar 15 jam saat bangun; tidur memulihkan 2/menit.
        val energyNow = when (currentActivity) {
            HikariActivity.SLEEP -> (stats.energy + 2).coerceAtMost(100)
            else -> {
                energyMinutes++
                if (energyMinutes >= ENERGY_DRAIN_MINUTES) {
                    energyMinutes = 0
                    (stats.energy - 1).coerceAtLeast(0)
                } else stats.energy
            }
        }
        stats = stats.copy(
            hunger = (stats.hunger - 1).coerceAtLeast(0),
            funLevel = (stats.funLevel - 1).coerceAtLeast(0),
            energy = energyNow,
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
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (random.nextInt(100) < chance &&
            behaviorScheduler.shouldSpeak(now, lastBubbleAt, hour)
        ) {
            val line = brain.spontaneousLine(stats)
            showBubble(line)
            OverlayPrefs.saveLastMessage(this, line)
        }
    }

    private fun showBubble(text: String, durationMs: Long = 3_200, fromReveal: Boolean = false) {
        if (!fromReveal) revealJob?.cancel()
        val bubble = characterView?.findViewById<TextView>(R.id.characterBubble) ?: return
        lastBubbleAt = System.currentTimeMillis()
        bubble.text = text
        bubble.visibility = View.VISIBLE
        fitWindowToBubble(bubble)
        bubbleJob?.cancel()
        // Jawaban panjang tampil lebih lama supaya sempat dibaca.
        // maxOf: durasi > 20 dtk tidak boleh membuat rentang kosong (dulu bikin crash).
        val readMs = (text.length * 65L).coerceIn(durationMs, maxOf(durationMs, 35_000L))
        bubbleJob = serviceScope.launch {
            delay(readMs)
            // Balon bertahan sampai Hikari selesai membacakannya.
            while (isActive && voiceEnginesReady && voiceEngine.isSpeaking) delay(500L)
            bubble.visibility = View.GONE
            fitWindowToBubble(bubble)
        }
    }

    /** Ukuran tambahan jendela karakter untuk bubble (jendela melebar & tumbuh ke atas, Hikari tetap di tempat). */
    private var bubbleExtra = 0
    private var bubbleWidth = 0

    /** Seberapa jauh Hikari terdorong ke bawah karena bubble tidak muat di atas layar. */
    private var bubblePush = 0

    private fun fitWindowToBubble(bubble: TextView) {
        val params = characterParams ?: return
        val view = characterView ?: return
        val box = characterContainer() ?: return
        val screenW = resources.displayMetrics.widthPixels
        val base = dp((140f * characterScale).roundToInt())
        val charH = dp((180f * characterScale).roundToInt())
        var newWidth = 0
        var newExtra = 0
        if (bubble.visibility == View.VISIBLE) {
            // Dulu bubble terjepit di lebar badan (140dp) sehingga teks panjang kepotong.
            val maxW = minOf(dp(250), screenW - dp(16))
            bubble.maxWidth = maxW
            bubble.measure(
                View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            newWidth = maxOf(base, bubble.measuredWidth)
            newExtra = bubble.measuredHeight + dp(6)
        }
        if (newExtra == bubbleExtra && newWidth == bubbleWidth) return

        // Posisi badan Hikari di layar sebelum ukuran jendela diubah.
        val charX = params.x + ((params.width - base) / 2f + box.translationX).roundToInt()
        val charBottom = params.y + params.height - bubblePush
        bubbleExtra = newExtra
        bubbleWidth = newWidth
        params.width = maxOf(base, newWidth)
        params.height = charH + newExtra
        val side = params.width - base
        if (side == 0) {
            params.x = charX
            box.translationX = 0f
        } else {
            params.x = (charX - side / 2).coerceIn(0, (screenW - params.width).coerceAtLeast(0))
            box.translationX = (charX - params.x).coerceIn(0, side) - side / 2f
        }
        val top = charBottom - params.height
        bubblePush = if (newExtra > 0) (dp(4) - top).coerceAtLeast(0) else 0
        params.y = top + bubblePush
        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
    }

    /** Perbarui bubble tanpa memulai timer sembunyi (dipakai saat streaming). */
    private fun updateBubbleText(text: String) {
        val bubble = characterView?.findViewById<TextView>(R.id.characterBubble) ?: return
        if (text.isBlank()) return
        lastBubbleAt = System.currentTimeMillis()
        bubbleJob?.cancel()
        bubble.text = text
        bubble.visibility = View.VISIBLE
        fitWindowToBubble(bubble)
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

    private fun expressionFor(mood: CharacterMood): String = when (mood) {
        CharacterMood.HUNGRY -> "hungry"
        CharacterMood.SLEEPY -> "sleepy"
        CharacterMood.HAPPY, CharacterMood.PLAYFUL -> "happy"
        CharacterMood.TALKING -> "talk"
        CharacterMood.THINKING -> "think"
        else -> "idle"
    }

    private fun visualFor(activity: HikariActivity): String =
        if (activity == HikariActivity.IDLE) {
            expressionFor(stats.dominantMood())
        } else {
            behaviorScheduler.transitionFor(activity)
        }

    private fun restoreExpression(force: Boolean = false) {
        if (!force && System.currentTimeMillis() < expressionLockUntil) return
        setExpression(visualFor(currentActivity))
    }

    private fun startActivityLoop() {
        activityJob?.cancel()
        activityJob = serviceScope.launch {
            while (isActive) {
                delay(120)
                if (characterView == null) continue
                if (System.currentTimeMillis() >= activityEndsAt) {
                    val now = System.currentTimeMillis()
                    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    applyDecision(behaviorScheduler.decide(stats, hour, now), manual = false)
                    continue
                }
                advanceActivityFrame()
            }
        }
    }

    /** Entry point untuk aksi manual (tombol HUD, chat, makan, dan sejenisnya). */
    private fun enterActivity(activity: HikariActivity, manual: Boolean) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        applyDecision(behaviorScheduler.decisionFor(activity, stats, hour), manual = manual)
    }

    /**
     * Satu tempat menerapkan keputusan scheduler: durasi, efek kebutuhan, aksi 3D,
     * bubble transisi, dan pencatatan anti-pengulangan.
     */
    private fun applyDecision(decision: BehaviorScheduler.Decision, manual: Boolean) {
        val nowMs = System.currentTimeMillis()
        val activity = decision.activity

        // Ekspresi sementara (misal reaksi makan) tidak boleh ditimpa aktivitas otomatis.
        if (manual) expressionLockUntil = 0L

        currentActivity = activity
        activityEndsAt = nowMs + decision.durationMs
        activityFrame = 0
        debugCause = decision.cause
        debugResult = decision.result

        behaviorScheduler.note(activity, nowMs)
        stats = activityBrain.effects(activity, stats)
        if (manual || activity == HikariActivity.EAT ||
            activity == HikariActivity.GREET || activity == HikariActivity.WAKE_UP
        ) {
            OverlayPrefs.saveLastInteraction(this, nowMs)
        }
        saveStats()

        if (activity == HikariActivity.WALK) startAutoWalk() else stopAutoWalk()

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val maySpeak = manual || activity == HikariActivity.WAKE_UP ||
            (decision.speak && behaviorScheduler.shouldSpeak(nowMs, lastBubbleAt, hour))
        if (maySpeak) showBubble(lineFor(activity))

        updateUi()
    }

    private fun advanceActivityFrame() {
        if (isJumping || isDragging || currentActivity == HikariActivity.WALK) return
        activityFrame++
        restoreExpression()

        // 3D sudah punya animasi sendiri: jangan sentuh transform container WebGL.
        if (!use3DFallback) return
        val character = characterContainer() ?: return
        val (bob, tilt) = when (currentActivity) {
            HikariActivity.SLEEP, HikariActivity.SIT, HikariActivity.READ, HikariActivity.WATCH,
            HikariActivity.SLEEPY, HikariActivity.DAYDREAM, HikariActivity.WAIT -> 0f to 0f
            HikariActivity.DANCE -> 3f to sin(activityFrame * 0.3).toFloat() * 8f
            HikariActivity.WAVE, HikariActivity.GREET -> 2f to sin(activityFrame * 0.35).toFloat() * 5f
            HikariActivity.EXERCISE -> 3f to sin(activityFrame * 0.4).toFloat() * 4f
            HikariActivity.JUMP, HikariActivity.WAKE_UP -> 2f to 0f
            HikariActivity.LOOK_AROUND -> 1f to sin(activityFrame * 0.10).toFloat() * 3f
            HikariActivity.SING -> 2f to sin(activityFrame * 0.22).toFloat() * 3f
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
        HikariActivity.WATCH -> pick("Aku ikut nonton ya~", "Wah, seru nih~")
        HikariActivity.WAVE -> pick("Hai hai~ 👋", "Halo! Senang ketemu kamu!")
        HikariActivity.CLEAN -> pick("Aku bersih-bersih dulu~", "Rapi itu penting!")
        HikariActivity.EXERCISE -> pick("Satu, dua, tiga! Semangat~", "Aku olahraga biar kuat!")
        HikariActivity.THINK -> pick("Hmm... mikir dulu...", "Aku lagi mikir sesuatu.")
        HikariActivity.TALK -> pick("Aku dengerin kamu~", "Ceritain dong!")
        HikariActivity.JUMP -> pick("Hop!~", "Weeee~!")

        // Autonomous Daily Life System
        HikariActivity.WAKE_UP -> pick("Wah, pagi sudah~ Aku bangun!", "Zzz... eh, sudah bangun nih ☀️")
        HikariActivity.SLEEPY -> pick("Kantuk... sebentar ya 😴", "Mataku berat nih...")
        HikariActivity.LOOK_AROUND -> pick("Hmm, ada apa ya di sekitar?", "Aku lihat-lihat dulu~")
        HikariActivity.SING -> pick("Lalala~ 🎵", "Lagu apa ya yang enak...")
        HikariActivity.DAYDREAM -> pick("...Hikari melamun sebentar~", "Bayanganku kemana ya...")
        HikariActivity.WAIT -> pick("Aku tunggu kamu di sini~", "Santai dulu, aku menunggu.")
        HikariActivity.GREET -> pick("Halo! Senang ketemu kamu~ 👋", "Hai hai~!")
    }

    private fun pick(vararg lines: String): String = lines[random.nextInt(lines.size)]

    private fun fallbackDrawableFor(action: String): Int = when (action) {
        "walk" -> R.drawable.hikari_walk1
        "eat" -> R.drawable.hikari_eat
        "drink" -> R.drawable.hikari_drink
        "sleep" -> R.drawable.hikari_sleep
        "sleepy" -> R.drawable.hikari_sleepy
        "play", "happy" -> R.drawable.hikari_happy
        "dance" -> R.drawable.hikari_dance
        "read" -> R.drawable.hikari_read
        "sit" -> R.drawable.hikari_sit
        "wave" -> R.drawable.hikari_wave
        "clean" -> R.drawable.hikari_clean
        "exercise" -> R.drawable.hikari_exercise
        "think" -> R.drawable.hikari_think
        "talk" -> R.drawable.hikari_talk
        "jump" -> R.drawable.hikari_jump
        "hungry" -> R.drawable.hikari_hungry
        "wakeup" -> R.drawable.hikari_happy
        "lookaround", "wait" -> R.drawable.hikari_idle
        "sing" -> R.drawable.hikari_happy
        "daydream" -> R.drawable.hikari_think
        else -> R.drawable.hikari_idle
    }

    private fun setExpression(action: String) {
        if (currentExpression == action) return
        currentExpression = action
        if (use3DFallback) {
            characterView?.findViewById<ImageView>(R.id.characterFallback)
                ?.setImageResource(fallbackDrawableFor(action))
            return
        }
        sendToCharacter("setAction", action)
    }

    private fun startBlinkLoop() {
        blinkJob?.cancel()
        // 3D model plays full animation clips; blink is handled by model animations where available.
        // Keep loop minimal to avoid interrupting current clip.
    }

    private fun showTemporaryExpression(action: String, durationMs: Long) {
        expressionJob?.cancel()
        expressionLockUntil = System.currentTimeMillis() + durationMs
        setExpression(action)
        expressionJob = serviceScope.launch {
            delay(durationMs)
            expressionLockUntil = 0L
            restoreExpression(force = true)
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
        // Animasi View hanya dipakai fallback 2D. WebGL tidak boleh di-transform (glit).
        if (!use3DFallback) return
        target.animate().cancel()
        isJumping = true
        val baseScaleX = if (walkDirection < 0) -1f else 1f
        val baseCameraDistance = 12f * resources.displayMetrics.density
        target.cameraDistance = baseCameraDistance * 1.15f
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
                                .withEndAction {
                                    target.cameraDistance = baseCameraDistance
                                    isJumping = false
                                }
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

    /** Balasan jujur saat Live layar tidak bisa dipakai; alasannya tampil di label Live / status. */
    private fun liveNotice(message: String, reason: String): HybridBrain.Reply {
        val shortReason = reason.lineSequence().firstOrNull().orEmpty().take(90)
        if (conversationMode) {
            serviceScope.launch {
                delay(50L)
                setLiveLabel("⚠ Live gagal: $shortReason")
            }
        } else {
            updateChatStatus("⚠ Live gagal ($shortReason)")
        }
        return HybridBrain.Reply(
            text = message, expression = "sad", cause = "Bagikan Layar Live",
            result = "Live gagal: $shortReason", source = "Live"
        )
    }

    // ---------------- Jawaban bertahap ----------------

    /** Tampilkan jawaban kata demi kata (Termux mengirim jawaban utuh sekaligus). */
    private fun revealBubble(text: String) {
        revealJob?.cancel()
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size <= 3) {
            showBubble(text, durationMs = 9_000)
            return
        }
        val stepMs = (1_600L / words.size).coerceIn(25L, 70L)
        revealJob = serviceScope.launch {
            val sb = StringBuilder()
            for (word in words) {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(word)
                updateBubbleText(sb.toString())
                delay(stepMs)
            }
            showBubble(text, durationMs = 9_000, fromReveal = true)
        }
    }

    // ---------------- Mode ngobrol terus (Live ala Gemini) ----------------

    private fun enterConversation() {
        val view = chatView ?: run { openChatBar(showKeyboard = false); chatView } ?: return
        conversationMode = true
        conversationMuted = false
        conversationMisses = 0
        view.findViewById<View>(R.id.overlayInputRow)?.visibility = View.GONE
        view.findViewById<View>(R.id.overlayChatActionsScroll)?.visibility = View.GONE
        view.findViewById<View>(R.id.overlayQuickRepliesScroll)?.visibility = View.GONE
        view.findViewById<View>(R.id.overlayChatStatus)?.visibility = View.GONE
        view.findViewById<View>(R.id.overlayLiveRow)?.visibility = View.VISIBLE
        // Ngobrol pakai suara: deretan chat disembunyikan, jawaban cukup lewat balon.
        view.findViewById<View>(R.id.overlayChatHistoryScroll)?.visibility = View.GONE
        setMoreIcon(view, false)
        hideKeyboard(view)
        // Selama ngobrol, bar tidak merebut keyboard/tombol kembali dari aplikasi lain.
        setChatFocusable(false)
        updateMuteIcon()
        refreshLiveLabel()
        showTemporaryExpression("happy", 2_000L)
        startOverlayListening()
    }

    private fun endConversation(announce: Boolean) {
        if (!conversationMode) return
        conversationMode = false
        conversationMuted = false
        conversationListenJob?.cancel()
        if (voiceEnginesReady && speech.isListening()) speech.cancel()
        chatView?.let { view ->
            view.findViewById<View>(R.id.overlayLiveRow)?.visibility = View.GONE
            view.findViewById<View>(R.id.overlayInputRow)?.visibility = View.VISIBLE
        }
        renderChatHistory()
        setChatFocusable(true)
        updateMicButton(false)
        if (announce) showBubble(pick("Oke, ngobrolnya selesai~", "Sampai nanti ya~ panggil aku lagi"), 4_000)
    }

    private fun setChatFocusable(focusable: Boolean) {
        val view = chatView ?: return
        val params = chatParams ?: return
        params.flags = if (focusable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
    }

    private fun toggleConversationMute() {
        conversationMuted = !conversationMuted
        if (conversationMuted) {
            conversationListenJob?.cancel()
            if (voiceEnginesReady && speech.isListening()) speech.cancel()
        } else {
            scheduleConversationListen(200L)
        }
        updateMuteIcon()
        refreshLiveLabel()
    }

    private fun updateMuteIcon() {
        chatView?.findViewById<ImageView>(R.id.btnLiveMute)?.setImageResource(
            if (conversationMuted) R.drawable.ic_ui_mic_off else R.drawable.ic_ui_mic
        )
    }

    private fun toggleScreenShare() {
        if (LiveScreenHub.isOn) {
            LiveScreenService.send(this, LiveScreenService.ACTION_STOP)
            showBubble("Oke, aku berhenti lihat layarmu.", 3_000)
        } else {
            openActivity(LiveConsentActivity::class.java)
        }
    }

    private fun setLiveLabel(text: String) {
        chatView?.findViewById<TextView>(R.id.overlayLiveLabel)?.text = text
    }

    private fun refreshLiveLabel() {
        val prefix = if (LiveScreenHub.state == LiveScreenHub.State.ACTIVE) "Live + layar" else "Live"
        val state = when {
            conversationMuted -> "mic dijeda"
            voiceEnginesReady && voiceEngine.isSpeaking ->
                if (OverlayPrefs.isBargeInEnabled(this)) "Hikari bicara (bicara/ketuk untuk menyela)" else "Hikari bicara"
            chatReplyJob?.isActive == true -> "Berpikir..."
            voiceEnginesReady && speech.isListening() -> "Mendengarkan..."
            else -> "Siap"
        }
        setLiveLabel("$prefix • $state")
    }

    /** Dengarkan lagi setelah jeda singkat, bila mode ngobrol masih aktif dan Hikari tidak sedang berpikir. */
    private fun scheduleConversationListen(delayMs: Long) {
        if (!conversationMode || conversationMuted) return
        conversationListenJob?.cancel()
        conversationListenJob = serviceScope.launch {
            delay(delayMs)
            if (!conversationMode || conversationMuted || chatView == null) return@launch
            if (chatReplyJob?.isActive == true) return@launch
            if (voiceEnginesReady && speech.isListening()) return@launch
            val speaking = voiceEnginesReady && voiceEngine.isSpeaking
            if (speaking && !OverlayPrefs.isBargeInEnabled(this@OverlayService)) return@launch
            // Saat Hikari masih bicara, mic tetap dibuka untuk menyela (tanpa memotong suaranya).
            startOverlayListening(interruptSpeech = false)
            refreshLiveLabel()
        }
    }

    private fun onHikariSpeakingChanged(speaking: Boolean) {
        // Mulut 3D bergerak selama suara Hikari diputar.
        sendToCharacter("setTalking", if (speaking) "1" else "0")
        if (conversationMode) {
            refreshLiveLabel()
            if (speaking) {
                if (OverlayPrefs.isBargeInEnabled(this)) scheduleConversationListen(700L)
            } else {
                scheduleConversationListen(350L)
            }
        } else if (speaking) {
            updateChatStatus(getString(R.string.overlay_chat_speaking))
        } else if (!(voiceEnginesReady && speech.isListening())) {
            updateChatStatus(getString(R.string.overlay_chat_status))
        }
    }

    private fun onConversationSpeechError(message: String) {
        val code = speech.lastErrorCode
        val quiet = code == android.speech.SpeechRecognizer.ERROR_NO_MATCH ||
            code == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        when {
            quiet && voiceEnginesReady && voiceEngine.isSpeaking -> scheduleConversationListen(300L)
            quiet -> {
                conversationMisses++
                if (conversationMisses >= 3) {
                    endConversation(announce = false)
                    showBubble("Aku diam dulu ya~ ketuk tombol Live kalau mau ngobrol lagi.", 6_000)
                } else {
                    scheduleConversationListen(400L)
                }
            }
            code == android.speech.SpeechRecognizer.ERROR_CLIENT ||
                code == android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                conversationMisses++
                if (conversationMisses >= 4) endConversation(announce = true) else scheduleConversationListen(900L)
            }
            else -> {
                endConversation(announce = false)
                updateChatStatus(message)
                showBubble(message, 6_000)
            }
        }
    }

    /** Hentikan suara Hikari; di mode ngobrol langsung dengarkan User. */
    private fun interruptHikari(listen: Boolean = true) {
        if (!voiceEnginesReady) return
        voiceEngine.stop()
        revealJob?.cancel()
        showTemporaryExpression("talk", 1_500L)
        if (conversationMode) {
            refreshLiveLabel()
            if (listen) scheduleConversationListen(150L)
        }
    }

    /**
     * Bedakan suara User dari gema suara Hikari sendiri yang tertangkap mic:
     * bila sebagian besar kata juga ada di kalimat yang sedang diucapkan Hikari, itu gema.
     */
    private fun isUserVoice(heard: String): Boolean {
        val norm = { t: String ->
            t.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").split(Regex("\\s+")).filter { it.length > 1 }
        }
        val words = norm(heard)
        if (words.size < 2) return false
        val spoken = norm(voiceEngine.currentText).toSet()
        if (spoken.isEmpty()) return true
        val overlap = words.count { it in spoken }.toFloat() / words.size
        return overlap < 0.5f
    }

    // ---------------- Tombol pinggir ----------------

    private fun refreshEdgeButton() {
        val manager = windowManager ?: return
        val enabled = OverlayPrefs.isEdgeButtonEnabled(this)
        if (!enabled) {
            edgeView?.let { try { manager.removeView(it) } catch (_: Exception) {} }
            edgeView = null
            edgeParams = null
            return
        }
        if (edgeView != null) return

        val handle = android.widget.FrameLayout(this)
        val pill = View(this)
        pill.setBackgroundResource(R.drawable.bg_edge_handle)
        handle.addView(pill, android.widget.FrameLayout.LayoutParams(dp(6), dp(64), Gravity.CENTER))
        handle.contentDescription = "Buka chat Hikari"
        val params = WindowManager.LayoutParams(
            dp(22), dp(88),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 0
            y = OverlayPrefs.getEdgeY(this@OverlayService, resources.displayMetrics.heightPixels / 3)
        }

        var touchY = 0f
        var startY = 0
        var moved = false
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (!moved) openChatBar(showKeyboard = true)
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                if (!moved) {
                    vibrate(30L)
                    openChatBar(showKeyboard = false)
                    enterConversation()
                }
            }
        })
        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchY = event.rawY
                    startY = params.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dy) > dp(8)) moved = true
                    if (moved) {
                        val maxY = (resources.displayMetrics.heightPixels - params.height).coerceAtLeast(0)
                        params.y = (startY + dy).coerceIn(0, maxY)
                        try { manager.updateViewLayout(handle, params) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (moved) OverlayPrefs.setEdgeY(this@OverlayService, params.y)
                }
            }
            detector.onTouchEvent(event)
            true
        }
        try {
            manager.addView(handle, params)
            edgeView = handle
            edgeParams = params
            if (chatView != null) handle.visibility = View.GONE
        } catch (e: Exception) {
            android.util.Log.w("HikariOverlay", "Tombol pinggir gagal: ${e.message}")
        }
    }

    private fun openActivity(cls: Class<*>) {
        try {
            startActivity(Intent(this, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            debugResult = "gagal membuka ${cls.simpleName}: ${e.message}"
        }
    }

    // ---------------- Riwayat chat & balas cepat ----------------

    /** Deretan obrolan ala SMS di atas bar chat (bisa disembunyikan), dengan jam & tombol Salin. */
    private fun renderChatHistory() {
        val view = chatView ?: return
        val scroll = view.findViewById<View>(R.id.overlayChatHistoryScroll) ?: return
        val list = view.findViewById<android.widget.LinearLayout>(R.id.overlayChatHistory) ?: return
        view.findViewById<ImageView>(R.id.btnOverlayThread)?.alpha = if (historyVisible) 1f else 0.5f
        scroll.visibility = if (historyVisible) View.VISIBLE else View.GONE
        list.removeAllViews()
        if (!historyVisible) return
        scroll.layoutParams = scroll.layoutParams.apply {
            height = (resources.displayMetrics.heightPixels * 0.42f).toInt()
        }
        list.addView(TextView(this).apply {
            text = "Riwayat lengkap ›"
            textSize = 12f
            setTextColor(0xB3FFFFFF.toInt())
            setPadding(dp(6), dp(2), dp(6), dp(6))
            setOnClickListener { openActivity(com.hikari.pocketcompanion.ui.HistoryActivity::class.java) }
        })
        val entries = ChatLog.all(this)
        if (entries.isEmpty()) {
            list.addView(historyLine(false, "Belum ada obrolan. Yuk ngobrol~", 0L))
        } else {
            entries.takeLast(THREAD_MAX).forEach { list.addView(historyLine(it.fromUser, it.text, it.at)) }
        }
        scroll.post { (scroll as? android.widget.ScrollView)?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun appendHistoryLine(fromUser: Boolean, text: String) {
        if (!historyVisible) return
        val view = chatView ?: return
        val list = view.findViewById<android.widget.LinearLayout>(R.id.overlayChatHistory) ?: return
        list.addView(historyLine(fromUser, text, System.currentTimeMillis()))
        while (list.childCount > THREAD_MAX + 1) list.removeViewAt(1)
        val scroll = view.findViewById<android.widget.ScrollView>(R.id.overlayChatHistoryScroll)
        scroll?.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Hikari", text))
        updateChatStatus("📋 Disalin! Tinggal tempel~")
        serviceScope.launch {
            delay(2_500L)
            updateChatStatus("")
        }
    }

    /** Satu gelembung: kamu di kanan, Hikari di kiri; jam + "Salin" di bawahnya. */
    private fun historyLine(fromUser: Boolean, text: String, at: Long): View {
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = if (fromUser) Gravity.END else Gravity.START
        }
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 14f
        tv.setTextColor(Color.WHITE)
        tv.setPadding(dp(12), dp(7), dp(12), dp(7))
        tv.setBackgroundResource(if (fromUser) R.drawable.overlay_input_bg else R.drawable.overlay_bubble_bg)
        tv.maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        tv.setOnLongClickListener { copyToClipboard(text); true }
        box.addView(tv)
        if (at > 0L) {
            val meta = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            meta.addView(TextView(this).apply {
                this.text = java.text.SimpleDateFormat("HH.mm", java.util.Locale("id")).format(java.util.Date(at))
                textSize = 11f
                setTextColor(0x99FFFFFF.toInt())
                setPadding(dp(4), dp(1), dp(4), 0)
            })
            if (!fromUser) {
                meta.addView(TextView(this).apply {
                    this.text = "Salin"
                    textSize = 12f
                    setTextColor(0xFF9EC5FF.toInt())
                    setPadding(dp(8), dp(1), dp(8), dp(2))
                    setOnClickListener { copyToClipboard(text) }
                })
            }
            box.addView(meta)
        }
        val lp = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(6)
        box.layoutParams = lp
        return box
    }

    private fun renderQuickReplies() {
        val row = chatView?.findViewById<android.widget.LinearLayout>(R.id.overlayQuickReplies) ?: return
        row.removeAllViews()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val chips = mutableListOf<String>()
        chips += when (hour) {
            in 4..10 -> "Selamat pagi!"
            in 11..14 -> "Udah makan siang?"
            in 15..18 -> "Capek nih hari ini"
            else -> "Belum ngantuk~"
        }
        chips += listOf("Lagi apa?", "Ceritain sesuatu dong", "Main game yuk", "Kamu ingat apa tentang aku?")
        if (LiveScreenHub.state == LiveScreenHub.State.ACTIVE) chips.add(0, "Lagi lihat apa di layarku?")
        if (stats.hunger < 40) chips += "Ayo makan"
        chips.forEach { label ->
            val chip = TextView(this)
            chip.text = label
            chip.textSize = 11f
            chip.setTextColor(Color.WHITE)
            chip.setBackgroundResource(R.drawable.bg_chip)
            chip.setPadding(dp(10), dp(5), dp(10), dp(5))
            chip.setOnClickListener { handleUserMessage(label, speakReply = true) }
            val lp = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.marginEnd = dp(5)
            row.addView(chip, lp)
        }
    }

    // ---------------- Pengingat ----------------

    private fun handleReminder(title: String) {
        if (characterView == null) return
        val text = "Hei, pengingat: $title!"
        enterActivity(HikariActivity.TALK, manual = true)
        showBubble(text, durationMs = 12_000)
        showTemporaryExpression("wave", 5_000L)
        vibrate(400L)
        ensureOverlayVoice()
        voiceEngine.speak(text, EmotionEngine.toneForSpeech(text, stats), force = true)
        OverlayPrefs.saveLastMessage(this, text)
        ChatLog.append(this, fromUser = false, text = text)
    }

    // ---------------- Sapaan harian ----------------

    /** Sapa sekali per hari per slot: pagi, siang, malam. @return true bila menyapa. */
    private fun maybeGreet(cal: Calendar): Boolean {
        if (!OverlayPrefs.isGreetingsEnabled(this)) return false
        if (currentActivity == HikariActivity.TALK || System.currentTimeMillis() - lastUserTalkAt < 60_000L) return false
        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val slot = when (minutes) {
            in 6 * 60 until 9 * 60 -> "pagi"
            in 11 * 60 + 30 until 13 * 60 -> "siang"
            in 21 * 60 until 22 * 60 -> "malam"
            else -> return false
        }
        val day = cal.get(Calendar.DAY_OF_YEAR)
        if (OverlayPrefs.getGreetingDay(this, slot) == day) return false
        OverlayPrefs.setGreetingDay(this, slot, day)

        val name = com.hikari.pocketcompanion.data.UserMemory.userName(this)
        val call = if (name.isNotBlank()) " $name" else ""
        val upcoming = com.hikari.pocketcompanion.data.ReminderStore.all(this)
            .firstOrNull { it.at > System.currentTimeMillis() && it.at - System.currentTimeMillis() < 12 * 3_600_000L }
        val extra = upcoming?.let { " Jangan lupa: ${it.title}, ${com.hikari.pocketcompanion.data.ReminderStore.formatTime(it.at)}." }.orEmpty()
        val text = when (slot) {
            "pagi" -> pick("Selamat pagi$call! Semangat hari ini ya~", "Pagi$call~ udah sarapan belum?", "Ohayou$call! Hari baru, semangat baru, hehe")
            "siang" -> pick("Siang$call~ jangan lupa makan siang ya!", "Udah jam makan siang nih$call, istirahat dulu yuk~")
            else -> pick("Malam$call~ jangan begadang ya, hehe", "Udah malam$call, istirahat yang cukup ya~")
        } + extra
        enterActivity(HikariActivity.TALK, manual = false)
        showBubble(text, durationMs = 10_000)
        showTemporaryExpression(if (slot == "malam") "sleepy" else "happy", 4_000L)
        ensureOverlayVoice()
        voiceEngine.speak(text, EmotionEngine.toneForSpeech(text, stats))
        OverlayPrefs.saveLastMessage(this, text)
        ChatLog.append(this, fromUser = false, text = text)
        return true
    }

    // ---------------- Cuaca, hari spesial, istirahat, joget, usil ----------------

    /** Boleh menyela dengan kejutan kecil? Tidak saat User ngobrol, chat terbuka, Live, atau Hikari tidur. */
    private fun canPlayAround(): Boolean =
        characterView != null && chatView == null && !conversationMode && !LiveScreenHub.isOn && !isDragging &&
            prankJob?.isActive != true && chatReplyJob?.isActive != true &&
            currentActivity != HikariActivity.TALK && currentActivity != HikariActivity.SLEEP &&
            System.currentTimeMillis() - lastUserTalkAt > 60_000L && isScreenOn()

    private fun isScreenOn(): Boolean =
        (getSystemService(POWER_SERVICE) as? PowerManager)?.isInteractive != false

    private fun refreshWeather() {
        val city = OverlayPrefs.getWeatherCity(this)
        if (city.isBlank()) {
            WeatherClient.isDue(city)
            lastWeatherKind = ""
            if (!OverlayPrefs.wasWeatherAsked(this) && canPlayAround()) {
                OverlayPrefs.setWeatherAsked(this)
                showBubble("Eh, kotamu di mana? Bilang \"kotaku Bandung\" di chat, nanti aku pantau cuacanya~", durationMs = 9_000)
            }
            return
        }
        if (!isScreenOn() || weatherJob?.isActive == true || !WeatherClient.isDue(city)) return
        weatherJob = serviceScope.launch {
            val w = withContext(Dispatchers.IO) { WeatherClient.refresh(city) } ?: return@launch
            if (w.kind == lastWeatherKind) return@launch
            val first = lastWeatherKind.isBlank()
            lastWeatherKind = w.kind
            // Payung/kipas cuma tampil 1 menit saat cuaca berubah (diatur di hikari-fx.js).
            sendToCharacter("window.hkWeather", w.kind)
            val line = when (w.kind) {
                "rain" -> "Hujan nih di ${w.city}~ Untung aku bawa payung"
                "storm" -> "Hiii, ada petir di ${w.city}, aku takut~"
                "hot" -> "Panas banget, ${w.temp} derajat... kipas-kipas dulu~"
                "clear" -> if (first) "" else "Eh, udah cerah lagi~"
                else -> ""
            }
            if (line.isNotBlank() && canPlayAround()) showBubble(line, durationMs = 5_000)
        }
    }

    /** @return true bila barusan mengucapkan salam hari spesial. */
    private fun updateSpecialDay(announce: Boolean): Boolean {
        if (characterView == null) return false
        val today = SpecialDays.at(java.time.LocalDateTime.now())
        // Topi tidur mengalah pada aksesori yang dipilih User di Lemari.
        val hasOwn = Wardrobe.accessory(OverlayPrefs.getAccessory(this)).symbol.isNotBlank()
        val accessory = if (today.accessory == "nightcap" && hasOwn) "" else today.accessory
        if (accessory != shownSpecial) {
            shownSpecial = accessory
            sendToCharacter("window.hkAccessory", accessory)
        }
        val slot = today.slot ?: return false
        val text = today.greeting ?: return false
        if (!announce || !OverlayPrefs.isGreetingsEnabled(this) || !canPlayAround()) return false
        val day = OverlayPrefs.todayKey()
        if (OverlayPrefs.getGreetingDay(this, slot) == day) return false
        OverlayPrefs.setGreetingDay(this, slot, day)
        sayAloud(text, "cheer")
        if (today.confetti) sendToCharacter("window.hkFx", "confetti")
        return true
    }

    private fun sayAloud(text: String, expression: String) {
        enterActivity(HikariActivity.TALK, manual = false)
        showBubble(text, durationMs = 8_000)
        showTemporaryExpression(expression, 5_000L)
        ensureOverlayVoice()
        voiceEngine.speak(text, EmotionEngine.toneForSpeech(text, stats))
        ChatLog.append(this, fromUser = false, text = text)
    }

    /** Dipanggil tiap menit: layar menyala terus 1 jam -> ajak istirahat sebentar. */
    private fun maybeBreakReminder(): Boolean {
        if (!isScreenOn()) {
            screenOnMinutes = 0
            return false
        }
        screenOnMinutes++
        if (screenOnMinutes < BREAK_AFTER_MINUTES || !OverlayPrefs.isBreakReminderEnabled(this) || !canPlayAround()) return false
        screenOnMinutes = 0
        sayAloud(pick("Udah sejam nih natap layar, istirahatin mata bentar yuk~", "Stretching dulu yuk, udah satu jam lho~"), "wave")
        return true
    }

    private fun maybeDanceToMusic(): Boolean {
        if (!OverlayPrefs.isMusicDanceEnabled(this) || !canPlayAround()) return false
        if (voiceEnginesReady && voiceEngine.isSpeaking) return false
        val audio = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return false
        if (!audio.isMusicActive) return false
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val dance = behaviorScheduler.decisionFor(HikariActivity.DANCE, stats, hour)
        applyDecision(dance.copy(durationMs = 40_000L, cause = "ada musik diputar", speak = false), manual = false)
        return true
    }

    private fun planPrank() {
        val minutes = if (OverlayPrefs.getPrankMode(this) == OverlayPrefs.PRANK_OFTEN) 4 + random.nextInt(4) else 15 + random.nextInt(11)
        nextPrankAt = System.currentTimeMillis() + minutes * 60_000L
    }

    private fun maybePrank(): Boolean {
        if (System.currentTimeMillis() < nextPrankAt) return false
        val allowed = OverlayPrefs.getPrankMode(this) != OverlayPrefs.PRANK_OFF && canPlayAround()
        planPrank()
        if (allowed) startPeekPrank()
        return allowed
    }

    /** Ciluk ba: lari ke tepi layar, ngumpet separuh badan, lalu "BA!" saat disentuh (atau kecewa kalau dicuekin). */
    private fun startPeekPrank() {
        val params = characterParams ?: return
        if (characterView == null || use3DFallback || prankJob?.isActive == true || isDragging || LiveScreenHub.isOn) return
        flingJob?.cancel()
        bubbleJob?.cancel()
        characterView?.findViewById<TextView>(R.id.characterBubble)?.let {
            it.visibility = View.GONE
            fitWindowToBubble(it)
        }
        prankCaught = false
        prankJob = serviceScope.launch {
            val width = params.width
            val screenW = resources.displayMetrics.widthPixels
            val homeX = params.x
            val right = homeX + width / 2 > screenW / 2
            val hideX = if (right) screenW - (width * 0.52f).toInt() else -(width * 0.48f).toInt()
            val backX = if (right) screenW - width else 0
            try {
                enterActivity(HikariActivity.WAIT, manual = false)
                holdPose("walk", 20_000L)
                sendToCharacter("window.setFacing", if (right) "70" else "-70")
                slideTo(params, hideX)
                sendToCharacter("window.setPeek", if (right) "16" else "-16")
                sendToCharacter("window.setFacing", if (right) "-40" else "40")
                holdPose("peek", 20_000L)
                val until = System.currentTimeMillis() + 12_000L
                while (isActive && !prankCaught && System.currentTimeMillis() < until) delay(100L)
                sendToCharacter("window.setPeek", "0")
                sendToCharacter("window.setFacing", "0")
                holdPose(if (prankCaught) "cheer" else "daydream", 4_000L)
                slideTo(params, backX)
                if (prankCaught) {
                    sendToCharacter("window.hkFx", "mark")
                    vibrate(40L)
                    bumpInteraction(funDelta = 4, affectionDelta = 1, moodDelta = 3)
                    showBubble(pick("BA!! Kaget nggak? Hehe~", "Ciluk... BA!!", "Ketemu deh aku~ BA!"), 3_000)
                } else {
                    showBubble(pick("Yah... kamu nggak nyariin aku...", "Huft, nggak ada yang nyari aku~"), 3_000)
                }
                delay(2_500L)
            } finally {
                sendToCharacter("window.setPeek", "0")
                sendToCharacter("window.setFacing", "0")
                expressionLockUntil = 0L
                activityEndsAt = 0L
            }
        }
    }

    /** Tahan satu pose supaya tidak ditimpa aktivitas otomatis. */
    private fun holdPose(action: String, durationMs: Long) {
        expressionJob?.cancel()
        val until = System.currentTimeMillis() + durationMs
        expressionLockUntil = until
        activityEndsAt = until
        setExpression(action)
    }

    private suspend fun slideTo(params: WindowManager.LayoutParams, targetX: Int) {
        val from = params.x
        val steps = (abs(targetX - from) / dp(6).coerceAtLeast(1)).coerceIn(12, 70)
        for (i in 1..steps) {
            val view = characterView ?: return
            params.x = from + (targetX - from) * i / steps
            try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
            delay(16L)
        }
    }

    // ---------------- Lemari ----------------

    private fun applyWardrobe() {
        val outfit = Wardrobe.outfit(OverlayPrefs.getOutfit(this))
        val accessory = Wardrobe.accessory(OverlayPrefs.getAccessory(this))
        sendToCharacter("setOutfit", outfit.filter)
        sendToCharacter("setAccessory", accessory.symbol)
    }

    private fun checkWardrobeUnlock() {
        val count = Wardrobe.unlockedCount(stats.affection)
        if (lastUnlockCount >= 0 && count > lastUnlockCount && characterView != null) {
            showBubble("Yeay! Ada baju/aksesori baru kebuka di Lemari~", durationMs = 6_000)
            showTemporaryExpression("happy", 3_000L)
        }
        lastUnlockCount = count
    }

    // ---------------- Bagikan Layar Live ----------------

    private fun updateLiveBadge() {
        val badge = characterView?.findViewById<TextView>(R.id.characterLiveBadge) ?: return
        when (LiveScreenHub.state) {
            LiveScreenHub.State.OFF -> badge.visibility = View.GONE
            LiveScreenHub.State.ACTIVE -> { badge.text = "● LIVE"; badge.visibility = View.VISIBLE }
            LiveScreenHub.State.PAUSED -> { badge.text = "❚❚ LIVE"; badge.visibility = View.VISIBLE }
            LiveScreenHub.State.BLOCKED -> { badge.text = "🔒 LIVE"; badge.visibility = View.VISIBLE }
        }
        chatView?.findViewById<ImageView>(R.id.btnLiveScreen)?.setColorFilter(
            if (LiveScreenHub.state == LiveScreenHub.State.OFF) Color.WHITE else Color.parseColor("#FFFF6B6B")
        )
        hudView?.findViewById<Button>(R.id.btnLive)?.text =
            if (LiveScreenHub.isOn) "Stop Live" else getString(R.string.action_live)
    }

    /** Mode "Teman nonton": komentar singkat saat layar berubah (jeda diatur service). */
    private fun maybeLiveComment() {
        if (characterView == null) return
        if (liveCommentJob?.isActive == true || chatReplyJob?.isActive == true) return
        if (currentActivity == HikariActivity.TALK || System.currentTimeMillis() - lastUserTalkAt < 20_000L) return
        val frame = LiveScreenHub.latestFrame() ?: return
        liveCommentJob = serviceScope.launch {
            val reply = hybridBrain.askAboutScreen(history.toList(), stats, null, frame, LiveScreenHub.currentLabel)
                ?: return@launch
            history.add(CompanionMessage(reply.text, MessageSender.HIKARI))
            trimHistory()
            ChatLog.append(this@OverlayService, fromUser = false, text = reply.text)
            showBubble(reply.text, durationMs = 9_000)
            showTemporaryExpression(EmotionEngine.toneForSpeech(reply.text, stats).expression, 5_000L)
            ensureOverlayVoice()
            voiceEngine.speak(reply.text, EmotionEngine.toneForSpeech(reply.text, stats))
            OverlayPrefs.saveLastMessage(this@OverlayService, reply.text)
        }
    }

    private fun stopOverlay() {
        if (voiceEnginesReady) {
            speech.cancel()
            voiceEngine.stop()
            speechSpeaking = false
        }
        closeChatBar(cancelListening = false)
        tickJob?.cancel(); tickJob = null
        blinkJob?.cancel(); blinkJob = null
        bubbleJob?.cancel(); bubbleJob = null
        activityJob?.cancel(); activityJob = null
        screenJob?.cancel(); screenJob = null
        LiveScreenHub.maskProvider = null
        liveCommentJob?.cancel(); liveCommentJob = null
        conversationMode = false
        conversationListenJob?.cancel(); conversationListenJob = null
        revealJob?.cancel(); revealJob = null
        edgeView?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        edgeView = null
        edgeParams = null
        lastScreenPackage = ""
        debugJob?.cancel(); debugJob = null
        flingJob?.cancel(); flingJob = null
        prankJob?.cancel(); prankJob = null
        weatherJob?.cancel(); weatherJob = null
        lastWeatherKind = ""
        shownSpecial = ""
        bubbleExtra = 0; bubbleWidth = 0; bubblePush = 0
        expressionJob?.cancel(); expressionJob = null
        stopAutoWalk()
        characterView?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        hudView?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        characterView = null
        characterParams = null
        hudView = null
        windowManager = null
        isRunning = false
    }

    override fun onDestroy() {
        saveStats()
        stopOverlay()
        if (voiceEnginesReady) {
            speech.destroy()
            voiceEngine.shutdown()
        }
        serviceScope.cancel()
        super.onDestroy()
    }
}
