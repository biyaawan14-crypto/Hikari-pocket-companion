package com.hikari.pocketcompanion.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.util.OverlayPrefs
import kotlin.random.Random

/** Mini game bareng Hikari: suit, tebak angka, kuis. Menang/main menambah fun & affection. */
class MiniGameActivity : AppCompatActivity() {

    private lateinit var body: LinearLayout
    private lateinit var area: LinearLayout
    private val random = Random.Default

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = UiKit.page(this, "Main bareng Hikari")
        UiKit.text(body, "Pilih permainan. Tiap main bikin Hikari senang~", caption = true)
        val tabs = UiKit.hbox(body)
        listOf("Suit" to ::showSuit, "Tebak angka" to ::showGuess, "Kuis" to ::showQuiz).forEach { (label, fn) ->
            val b = UiKit.secondaryButton(tabs, label) { fn() }
            UiKit.weighted(b, 3)
        }
        area = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(area)
        when (intent.getStringExtra(EXTRA_GAME)) {
            "guess" -> showGuess()
            "quiz" -> showQuiz()
            else -> showSuit()
        }
    }

    // ---------------- Suit ----------------
    private var suitWins = 0
    private var suitLosses = 0

    private fun showSuit() {
        area.removeAllViews()
        UiKit.section(area, "Suit (batu - gunting - kertas)")
        val card = UiKit.card(area)
        val result = UiKit.text(card, "Pilih jurusmu!")
        val score = UiKit.text(card, "Skor kamu $suitWins - $suitLosses Hikari", caption = true)
        val row = UiKit.hbox(area)
        val moves = listOf("Batu ✊", "Gunting ✌", "Kertas ✋")
        moves.forEachIndexed { index, label ->
            val b = UiKit.primaryButton(row, label) {
                val hikari = random.nextInt(3)
                val text = when {
                    index == hikari -> { reward(fun_ = 3); "Hikari juga ${moves[hikari]}. Seri! Lagi yuk~" }
                    // batu(0) > gunting(1), gunting(1) > kertas(2), kertas(2) > batu(0)
                    (index + 1) % 3 == hikari -> {
                        suitWins++; reward(fun_ = 6, affection = 2)
                        "Hikari pilih ${moves[hikari]}... yaah kamu menang! Hebat~"
                    }
                    else -> {
                        suitLosses++; reward(fun_ = 5, affection = 1)
                        "Hikari pilih ${moves[hikari]}. Yeay aku menang, hehe!"
                    }
                }
                result.text = text
                score.text = "Skor kamu $suitWins - $suitLosses Hikari"
            }
            UiKit.weighted(b, 3)
        }
    }

    // ---------------- Tebak angka ----------------
    private var secret = 0
    private var tries = 0

    private fun showGuess() {
        area.removeAllViews()
        secret = random.nextInt(1, 51)
        tries = 0
        UiKit.section(area, "Tebak angka 1 - 50")
        val card = UiKit.card(area)
        val hintView = UiKit.text(card, "Aku sudah pilih satu angka. Coba tebak!")
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Angka tebakanmu"
            textSize = 18f
        }
        area.addView(input)
        UiKit.primaryButton(area, "Tebak") {
            val guess = input.text.toString().toIntOrNull()
            if (guess == null || guess !in 1..50) {
                hintView.text = "Masukkan angka 1 sampai 50 ya~"
                return@primaryButton
            }
            tries++
            input.text.clear()
            hintView.text = when {
                guess < secret -> "Lebih besar dari $guess!"
                guess > secret -> "Lebih kecil dari $guess!"
                else -> {
                    reward(fun_ = if (tries <= 5) 12 else 8, affection = if (tries <= 5) 4 else 2)
                    "Benar! Angkanya $secret, kamu tebak dalam $tries kali. Keren~"
                }
            }
        }
        UiKit.secondaryButton(area, "Main lagi") { showGuess() }
    }

    // ---------------- Kuis ----------------
    private data class Question(val q: String, val options: List<String>, val answer: Int)

    private val questions = listOf(
        Question("Ibu kota Indonesia saat ini?", listOf("Jakarta", "Bandung", "Surabaya"), 0),
        Question("Planet terbesar di tata surya?", listOf("Mars", "Jupiter", "Bumi"), 1),
        Question("Hewan yang bisa tidur sambil berdiri?", listOf("Kucing", "Kuda", "Ikan"), 1),
        Question("Berapa hasil 7 x 8?", listOf("54", "56", "64"), 1),
        Question("Warna campuran biru + kuning?", listOf("Hijau", "Ungu", "Oranye"), 0),
        Question("Gunung tertinggi di Indonesia?", listOf("Rinjani", "Semeru", "Puncak Jaya"), 2),
        Question("Satu minggu ada berapa hari?", listOf("5", "7", "10"), 1),
        Question("Danau terbesar di Indonesia?", listOf("Toba", "Sentani", "Singkarak"), 0),
        Question("Hewan nasional Indonesia (satwa langka) dari Pulau Komodo?", listOf("Badak", "Komodo", "Orangutan"), 1),
        Question("Alat musik dari Jawa Barat yang terbuat dari bambu?", listOf("Angklung", "Sasando", "Tifa"), 0),
        Question("Berapa sisi segi enam?", listOf("5", "6", "8"), 1),
        Question("Lagu kebangsaan Indonesia?", listOf("Indonesia Raya", "Halo-Halo Bandung", "Garuda Pancasila"), 0)
    )
    private var quizOrder = listOf<Int>()
    private var quizIndex = 0
    private var quizScore = 0

    private fun showQuiz() {
        quizOrder = questions.indices.shuffled(random).take(5)
        quizIndex = 0
        quizScore = 0
        renderQuestion()
    }

    private fun renderQuestion() {
        area.removeAllViews()
        if (quizIndex >= quizOrder.size) {
            UiKit.section(area, "Hasil kuis")
            val card = UiKit.card(area)
            UiKit.text(card, "Skor kamu $quizScore dari ${quizOrder.size}! " +
                if (quizScore >= 4) "Pintar banget~" else "Lumayan, lain kali pasti lebih baik!")
            reward(fun_ = 4 + quizScore * 2, affection = if (quizScore >= 4) 3 else 1)
            UiKit.primaryButton(area, "Main lagi") { showQuiz() }
            return
        }
        val q = questions[quizOrder[quizIndex]]
        UiKit.section(area, "Pertanyaan ${quizIndex + 1} dari ${quizOrder.size}")
        val card = UiKit.card(area)
        UiKit.text(card, q.q)
        val feedback = UiKit.text(area, "", caption = true).apply { visibility = View.GONE }
        val buttons = mutableListOf<View>()
        q.options.forEachIndexed { i, option ->
            buttons += UiKit.secondaryButton(area, option) {
                buttons.forEach { it.isEnabled = false }
                if (i == q.answer) quizScore++
                feedback.visibility = View.VISIBLE
                feedback.text = if (i == q.answer) "Benar!" else "Kurang tepat, jawabannya ${q.options[q.answer]}."
                area.postDelayed({
                    quizIndex++
                    renderQuestion()
                }, 1200L)
            }
        }
    }

    private fun reward(fun_: Int, affection: Int = 0) {
        applyStatsDelta(this, funDelta = fun_, affectionDelta = affection, moodDelta = fun_ / 2, energyDelta = -1)
    }

    companion object {
        const val EXTRA_GAME = "extra_game"

        /** Ubah status Hikari dari luar overlay: lewat service bila aktif, kalau tidak langsung ke prefs. */
        fun applyStatsDelta(
            context: Context,
            funDelta: Int = 0,
            affectionDelta: Int = 0,
            moodDelta: Int = 0,
            energyDelta: Int = 0
        ) {
            if (OverlayService.isRunning) {
                try {
                    context.startService(Intent(context, OverlayService::class.java).apply {
                        action = OverlayService.ACTION_STATS_DELTA
                        putExtra(OverlayService.EXTRA_DELTA_FUN, funDelta)
                        putExtra(OverlayService.EXTRA_DELTA_AFFECTION, affectionDelta)
                        putExtra(OverlayService.EXTRA_DELTA_MOOD, moodDelta)
                        putExtra(OverlayService.EXTRA_DELTA_ENERGY, energyDelta)
                    })
                    return
                } catch (_: Exception) {}
            }
            val s = OverlayPrefs.getStats(context)
            OverlayPrefs.saveStats(context, s.copy(
                funLevel = (s.funLevel + funDelta).coerceIn(0, 100),
                affection = (s.affection + affectionDelta).coerceIn(0, 100),
                mood = (s.mood + moodDelta).coerceIn(0, 100),
                energy = (s.energy + energyDelta).coerceIn(0, 100)
            ))
        }
    }
}
