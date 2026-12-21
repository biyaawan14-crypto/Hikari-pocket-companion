package com.hikari.pocketcompanion.engine

import com.hikari.pocketcompanion.model.CharacterStats
import com.hikari.pocketcompanion.model.HikariActivity
import kotlin.random.Random

/**
 * Behavior Scheduler untuk Autonomous Daily Life System.
 *
 * Setiap keputusan menyimpan:
 * - cause     : mengapa aktivitas dipilih (kebutuhan / jadwal / emosi),
 * - durationMs: berapa lama berjalan,
 * - transition: aksi 3D yang dipakai saat masuk aktivitas,
 * - result    : efek kebutuhan yang diharapkan,
 * - speak     : apakah Hikari boleh bersuara (bubble) untuk aktivitas ini.
 *
 * Kelas ini sengaja murni (tidak tahu UI/Context/3D) supaya bisa dipakai ulang
 * dan diuji terpisah. Semua state dijaga di sini agar loop overlay tetap tipis.
 */
class BehaviorScheduler(private val random: Random = Random.Default) {

    data class Decision(
        val activity: HikariActivity,
        val cause: String,
        val durationMs: Long,
        val transition: String,
        val result: String,
        val speak: Boolean,
        val priority: Int = 0
    )

    enum class TimePhase(val label: String) {
        NIGHT("malam"),
        MORNING("pagi"),
        DAY("siang"),
        EVENING("sore")
    }

    private val recent = mutableListOf<HikariActivity>()
    private val cooldownUntil = mutableMapOf<HikariActivity, Long>()
    private var lastPhase: TimePhase? = null

    companion object {
        private const val MAX_RECENT = 4
        private const val MIN_SPEAK_GAP_MS = 25_000L
    }

    /** 05-07 pagi, 08-16 siang, 17-21 sore, selebihnya malam. */
    fun phase(hour: Int): TimePhase = when (hour) {
        in 5..7 -> TimePhase.MORNING
        in 8..16 -> TimePhase.DAY
        in 17..21 -> TimePhase.EVENING
        else -> TimePhase.NIGHT
    }

    /** Jadwal tidur utama: 22.00 - 04.59. */
    fun isSleepTime(hour: Int): Boolean = hour in 22..23 || hour in 0..4

    /** Dipanggil sekali saat overlay start supaya tidak memicu "bangun" palsu. */
    fun seedPhase(hour: Int) {
        lastPhase = phase(hour)
    }

    /** Catat aktivitas yang baru saja berjalan (dipakai anti-pengulangan). */
    fun note(activity: HikariActivity, nowMs: Long) {
        recent.remove(activity)
        recent.add(activity)
        while (recent.size > MAX_RECENT) recent.removeAt(0)

        val cooldownMs = when (activity) {
            HikariActivity.WAKE_UP -> 12L * 60 * 60 * 1000
            HikariActivity.GREET -> 6L * 60 * 1000
            HikariActivity.SLEEP -> 2L * 60 * 1000
            HikariActivity.EAT,
            HikariActivity.PLAY,
            HikariActivity.DANCE,
            HikariActivity.SING -> 2L * 60 * 1000
            else -> 60L * 1000
        }
        cooldownUntil[activity] = nowMs + cooldownMs
    }

    /** Pengguna mengajak bicara: hentikan aktivitas berjalan dan jangan langsung menyapa lagi. */
    fun noteUserTalk(nowMs: Long) {
        note(HikariActivity.TALK, nowMs)
        cooldownUntil[HikariActivity.GREET] = nowMs + 45L * 1000
    }

    /**
     * Gerbang anti-ganggu. Bubble hanya boleh muncul kalau jedanya cukup,
     * tidak sedang malam, dan tidak setiap aktivitas.
     */
    fun shouldSpeak(nowMs: Long, lastBubbleMs: Long, hour: Int): Boolean {
        if (nowMs - lastBubbleMs < MIN_SPEAK_GAP_MS) return false
        if (phase(hour) == TimePhase.NIGHT) return false
        return random.nextInt(100) < 55
    }

    /**
     * Pilih aktivitas mandiri berikutnya berdasarkan kebutuhan, jadwal, dan emosi.
     * Urutan prioritas: kebutuhan kritis -> jadwal waktu -> penyesuaian emosi.
     */
    fun decide(stats: CharacterStats, hour: Int, nowMs: Long): Decision {
        // Energi turun ikut waktu (penuh ~15 jam). Siang hari baru ngantuk bila benar-benar habis.
        val criticalEnergy = stats.energy < 10
        val criticalHunger = stats.hunger < 20
        val criticalFun = stats.funLevel < 20

        val pairs = mutableListOf<Pair<HikariActivity, Int>>()

        // 1. Kebutuhan
        when {
            criticalEnergy -> pairs += HikariActivity.SLEEP to 8
            stats.energy < 20 -> {
                pairs += HikariActivity.SLEEPY to 5
                pairs += HikariActivity.SIT to 4
            }
        }
        when {
            criticalHunger -> pairs += HikariActivity.EAT to 7
            stats.hunger < 35 -> pairs += HikariActivity.EAT to 3
        }
        when {
            criticalFun -> pairs += HikariActivity.PLAY to 7
            stats.funLevel < 40 -> {
                pairs += HikariActivity.PLAY to 4
                pairs += HikariActivity.SING to 3
            }
        }

        // 2. Jadwal waktu
        when (phase(hour)) {
            TimePhase.NIGHT -> {
                pairs += HikariActivity.SLEEP to 10
                pairs += HikariActivity.SLEEPY to 3
                pairs += HikariActivity.DAYDREAM to 1
            }
            TimePhase.MORNING -> {
                pairs += HikariActivity.WAKE_UP to 4
                pairs += HikariActivity.GREET to 4
                pairs += HikariActivity.LOOK_AROUND to 3
                pairs += HikariActivity.EAT to 2
            }
            TimePhase.DAY -> {
                pairs += HikariActivity.WALK to 4
                pairs += HikariActivity.LOOK_AROUND to 3
                pairs += HikariActivity.READ to 3
                pairs += HikariActivity.PLAY to 3
                pairs += HikariActivity.SIT to 2
                pairs += HikariActivity.DANCE to 2
                pairs += HikariActivity.SING to 2
                pairs += HikariActivity.THINK to 2
                pairs += HikariActivity.CLEAN to 1
                pairs += HikariActivity.EXERCISE to 1
                pairs += HikariActivity.DAYDREAM to 2
                pairs += HikariActivity.WAIT to 2
            }
            TimePhase.EVENING -> {
                pairs += HikariActivity.SIT to 4
                pairs += HikariActivity.READ to 3
                pairs += HikariActivity.SING to 3
                pairs += HikariActivity.DAYDREAM to 3
                pairs += HikariActivity.WAIT to 3
                pairs += HikariActivity.WALK to 2
                if (hour >= 20) pairs += HikariActivity.SLEEPY to 4
            }
        }

        // 3. Emosi
        if (stats.affection > 70) {
            pairs += HikariActivity.GREET to 3
            pairs += HikariActivity.WAVE to 2
        }
        if (stats.mood >= 75) {
            pairs += HikariActivity.DANCE to 2
            pairs += HikariActivity.SING to 2
        }
        if (stats.mood < 40) {
            pairs += HikariActivity.DAYDREAM to 2
            pairs += HikariActivity.SIT to 2
        }

        val chosen = pickWeighted(
            pairs,
            nowMs,
            ignoreCooldown = criticalEnergy || criticalHunger || criticalFun
        ) ?: HikariActivity.IDLE
        return buildDecision(chosen, stats, hour, nowMs)
    }

    /**
     * Reaksi terhadap pergantian fase waktu. Null kalau fase tidak berubah
     * (atau scheduler belum di-seed).
     */
    fun detectPhaseChange(
        hour: Int,
        stats: CharacterStats,
        nowMs: Long = System.currentTimeMillis()
    ): Decision? {
        val current = phase(hour)
        val previous = lastPhase ?: return null
        lastPhase = current
        if (current == previous) return null

        return when {
            previous == TimePhase.NIGHT && current == TimePhase.MORNING ->
                wakeUpDecision(stats, hour, nowMs)

            current == TimePhase.NIGHT && previous != TimePhase.NIGHT ->
                buildDecision(HikariActivity.SLEEPY, stats, hour, nowMs).copy(
                    speak = false,
                    durationMs = 6_000L
                )

            current == TimePhase.EVENING && previous == TimePhase.DAY ->
                buildDecision(HikariActivity.SIT, stats, hour, nowMs).copy(speak = false)

            else -> null
        }
    }

    /** Dipakai saat overlay baru start pada pagi hari yang belum pernah bangun. */
    fun wakeUpDecision(
        stats: CharacterStats,
        hour: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Decision = buildDecision(HikariActivity.WAKE_UP, stats, hour, nowMs).copy(
        speak = true,
        durationMs = 5_000L
    )

    /** Keputusan manual untuk tombol HUD; tetap punya cause & result yang jelas. */
    fun decisionFor(
        activity: HikariActivity,
        stats: CharacterStats,
        hour: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Decision = buildDecision(activity, stats, hour, nowMs).copy(speak = true)

    /** Satu sumber kebenaran pemetaan aktivitas -> aksi 3D. */
    fun transitionFor(activity: HikariActivity): String = when (activity) {
        HikariActivity.IDLE -> "idle"
        HikariActivity.WALK -> "walk"
        HikariActivity.EAT -> "eat"
        HikariActivity.DRINK -> "drink"
        HikariActivity.SLEEP -> "sleep"
        HikariActivity.PLAY -> "play"
        HikariActivity.DANCE -> "dance"
        HikariActivity.READ -> "read"
        HikariActivity.SIT -> "sit"
        HikariActivity.WATCH -> "watch"
        HikariActivity.WAVE -> "wave"
        HikariActivity.CLEAN -> "clean"
        HikariActivity.EXERCISE -> "exercise"
        HikariActivity.THINK -> "think"
        HikariActivity.TALK -> "talk"
        HikariActivity.JUMP -> "jump"
        HikariActivity.WAKE_UP -> "wakeup"
        HikariActivity.SLEEPY -> "sleepy"
        HikariActivity.LOOK_AROUND -> "lookaround"
        HikariActivity.SING -> "sing"
        HikariActivity.DAYDREAM -> "daydream"
        HikariActivity.WAIT -> "wait"
        HikariActivity.GREET -> "wave"
    }

    private fun pickWeighted(
        pairs: List<Pair<HikariActivity, Int>>,
        nowMs: Long,
        ignoreCooldown: Boolean
    ): HikariActivity? {
        val ready = pairs.filter { (activity, weight) ->
            weight > 0 && (ignoreCooldown || nowMs >= (cooldownUntil[activity] ?: 0L))
        }
        // Hindari aktivitas yang baru saja dipakai; pool utuh dipakai kalau semua sedang cooldown.
        val withoutRepeat = ready.filter { (activity, _) -> activity !in recent }
        val pool = if (withoutRepeat.isNotEmpty()) withoutRepeat else ready
        if (pool.isEmpty()) return null

        var roll = random.nextInt(pool.sumOf { it.second })
        for ((activity, weight) in pool) {
            roll -= weight
            if (roll < 0) return activity
        }
        return pool.last().first
    }

    private fun buildDecision(
        activity: HikariActivity,
        stats: CharacterStats,
        hour: Int,
        nowMs: Long
    ): Decision {
        val urgent = when (activity) {
            HikariActivity.SLEEP -> stats.energy < 12
            HikariActivity.SLEEPY -> stats.energy < 20
            HikariActivity.EAT -> stats.hunger < 25
            HikariActivity.PLAY -> stats.funLevel < 25
            else -> false
        }

        val base = activity.durationMs
        val duration = when (activity) {
            // Tidur malam panjang (energi pulih 2/menit, animasi ambil bantal tidak berulang terus);
            // tidur siang singkat.
            HikariActivity.SLEEP -> if (isSleepTime(hour)) 30L * 60 * 1000 else 3L * 60 * 1000
            HikariActivity.WAIT -> 12_000L
            else -> (base * (0.85 + random.nextDouble(0.3))).toLong()
        }

        val speak = when (activity) {
            HikariActivity.WAKE_UP, HikariActivity.GREET -> true
            HikariActivity.EAT, HikariActivity.SLEEPY, HikariActivity.SLEEP -> urgent
            HikariActivity.WAIT,
            HikariActivity.DAYDREAM,
            HikariActivity.LOOK_AROUND,
            HikariActivity.SIT,
            HikariActivity.WATCH,
            HikariActivity.READ,
            HikariActivity.IDLE -> false
            else -> random.nextInt(100) < 25
        }

        return Decision(
            activity = activity,
            cause = causeFor(activity, stats, hour, urgent),
            durationMs = duration,
            transition = transitionFor(activity),
            result = resultFor(activity),
            speak = speak,
            priority = when {
                urgent -> 3
                phase(hour) == TimePhase.NIGHT || phase(hour) == TimePhase.MORNING -> 2
                else -> 1
            }
        )
    }

    private fun causeFor(
        activity: HikariActivity,
        stats: CharacterStats,
        hour: Int,
        urgent: Boolean
    ): String = when (activity) {
        HikariActivity.WAKE_UP -> "jadwal bangun pagi"
        HikariActivity.SLEEPY ->
            if (urgent) "energi rendah, mulai mengantuk" else "menjelang jadwal tidur"
        HikariActivity.SLEEP ->
            if (isSleepTime(hour)) "jadwal tidur malam" else "butuh istirahat (energi rendah)"
        HikariActivity.EAT -> if (urgent) "Hunger rendah, butuh makan" else "waktu makan"
        HikariActivity.DRINK -> "butuh minum"
        HikariActivity.PLAY -> "Fun rendah, butuh hiburan"
        HikariActivity.WAIT -> "menunggu pengguna tanpa mengganggu"
        HikariActivity.GREET -> "afeksi tinggi / sapaan pagi"
        HikariActivity.LOOK_AROUND -> "penasaran dengan sekeliling"
        HikariActivity.SING -> "mood ceria, ingin bernyanyi"
        HikariActivity.DAYDREAM -> "pikiran melayang sejenak"
        HikariActivity.SIT -> "istirahat duduk santai"
        HikariActivity.WATCH -> "User membuka aplikasi video"
        HikariActivity.READ -> "butuh aktivitas tenang"
        HikariActivity.DANCE -> "mood tinggi, ingin menari"
        HikariActivity.WALK -> "jalan-jalan sebentar"
        HikariActivity.THINK -> "sedang berpikir"
        HikariActivity.CLEAN -> "merapikan sekitar"
        HikariActivity.EXERCISE -> "butuh gerak aktif"
        HikariActivity.JUMP -> "melompat kecil"
        HikariActivity.TALK -> "pengguna mengajak bicara"
        HikariActivity.IDLE -> "tidak ada aktivitas mendesak"
        HikariActivity.WAVE -> "afeksi tinggi, melambaikan tangan"
    }

    private fun resultFor(activity: HikariActivity): String = when (activity) {
        HikariActivity.WAKE_UP -> "Energy naik, mood segar"
        HikariActivity.SLEEPY -> "Istirahat ringan"
        HikariActivity.SLEEP -> "Energy pulih"
        HikariActivity.EAT -> "Hunger naik"
        HikariActivity.DRINK -> "Hunger & energy naik"
        HikariActivity.PLAY -> "Fun naik, mood naik"
        HikariActivity.DANCE -> "Fun naik, mood naik, energy turun"
        HikariActivity.SING -> "Fun naik, mood naik"
        HikariActivity.READ -> "Fun naik, tenang"
        HikariActivity.SIT -> "Energy pulih perlahan"
        HikariActivity.WATCH -> "Fun naik, ikut nonton"
        HikariActivity.LOOK_AROUND -> "Fun naik sedikit"
        HikariActivity.DAYDREAM -> "Mood lebih tenang"
        HikariActivity.WAIT -> "Affection naik sedikit"
        HikariActivity.GREET -> "Affection naik, mood naik"
        HikariActivity.WALK -> "Fun naik, energy turun"
        HikariActivity.THINK -> "Fun naik sedikit"
        HikariActivity.TALK -> "Fun naik, affection naik"
        HikariActivity.CLEAN -> "Fun naik, mood naik"
        HikariActivity.EXERCISE -> "Fun naik, energy turun"
        HikariActivity.JUMP -> "Fun naik"
        HikariActivity.WAVE -> "Affection naik"
        HikariActivity.IDLE -> "Santai tanpa perubahan besar"
    }
}
