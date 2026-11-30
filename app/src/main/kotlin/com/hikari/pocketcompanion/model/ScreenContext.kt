package com.hikari.pocketcompanion.model

/**
 * Kategori konteks layar. Hanya informasi umum (jenis aplikasi / objek visual)
 * yang dipakai — tidak pernah isi pesan, password, atau teks pribadi.
 */
enum class ScreenCategory(val label: String) {
    VIDEO("menonton video"),
    GAME("bermain game"),
    READING("membaca"),
    MESSAGING("berchat"),
    MUSIC("mendengar musik"),
    BROWSING("menjelajah web"),
    SHOPPING("belanja"),
    MAPS("navigasi"),
    WORK("bekerja"),
    OTHER("aktivitas lain"),
    UNKNOWN("layar")
}

/** Hasil deteksi aplikasi depan lewat UsageStats (butuh izin Usage Access dari pengguna). */
data class ForegroundApp(
    val packageName: String,
    val label: String,
    val category: ScreenCategory
)

/** Label generik dari ML Kit. Teks asli layar tidak pernah dibaca atau disimpan. */
data class VisualLabel(
    val text: String,
    val confidence: Float
)

data class VisualContext(val labels: List<VisualLabel>) {
    val isEmpty: Boolean get() = labels.isEmpty()
}

/**
 * Satu reaksi Hikari terhadap konteks layar.
 * Aktivitas memakai enum yang sudah ada supaya tidak ada animasi 3D baru yang belum teruji.
 */
data class ScreenReaction(
    val comment: String,
    val activity: HikariActivity,
    val expression: String,
    val cause: String,
    val result: String,
    val durationMs: Long
)
