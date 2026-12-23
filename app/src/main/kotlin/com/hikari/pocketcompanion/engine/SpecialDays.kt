package com.hikari.pocketcompanion.engine

import java.time.LocalDateTime
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/** Aksesori & ucapan menurut waktu/hari spesial (tahun baru, 17 Agustus, Ramadan, Lebaran, larut malam). */
object SpecialDays {
    /** [accessory]: party/flag/ketupat/crescent/nightcap atau kosong. [slot] = kunci "sekali sehari". */
    data class Today(val accessory: String, val slot: String? = null, val greeting: String? = null, val confetti: Boolean = false)

    fun at(now: LocalDateTime): Today {
        val h = now.hour
        val date = now.toLocalDate()
        if (date.monthValue == 1 && date.dayOfMonth == 1)
            return Today("party", "newyear", "Selamat tahun baru! Semoga tahun ini makin seru ya~", true)
        if (date.monthValue == 12 && date.dayOfMonth == 31 && h >= 18)
            return if (h >= 20) Today("party", "nye", "Malam tahun baru~ nanti kita hitung mundur bareng ya!") else Today("party")
        if (date.monthValue == 8 && date.dayOfMonth == 17)
            return Today("flag", "merdeka", "Dirgahayu Indonesia! Merdeka!!", true)

        val (hm, hd) = try {
            val d = HijrahDate.from(date)
            d.get(ChronoField.MONTH_OF_YEAR) to d.get(ChronoField.DAY_OF_MONTH)
        } catch (_: Exception) {
            0 to 0
        }
        if (hm == 10 && hd <= 3)
            return Today("ketupat", "fitri", "Selamat Idul Fitri~ Minal aidin wal faizin, mohon maaf lahir dan batin ya~", true)
        if (hm == 12 && hd in 10..13) return Today("ketupat", "adha", "Selamat Hari Raya Idul Adha~", true)
        if (hm == 9) return when {
            h == 17 && now.minute >= 40 || h == 18 && now.minute < 20 -> Today("crescent", "bukber", "Bentar lagi buka puasa~ semangat, dikit lagi!")
            h == 3 || h == 2 && now.minute >= 30 -> Today("crescent", "sahur", "Sahur dulu yuk~ biar kuat puasanya!")
            else -> Today("crescent", "ramadan", "Marhaban ya Ramadan~ semangat puasanya ya!")
        }
        return Today(if (h >= 22 || h < 5) "nightcap" else "")
    }
}
