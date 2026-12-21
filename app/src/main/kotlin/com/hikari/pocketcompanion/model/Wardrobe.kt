package com.hikari.pocketcompanion.model

/**
 * Lemari Hikari. Baju = material "Outfit" di model 3D diwarnai ulang (filter CSS
 * pada teksturnya); aksesori = hiasan kecil di atas kepala. Terbuka dari affection.
 */
object Wardrobe {
    data class Outfit(val id: String, val label: String, val filter: String, val minAffection: Int)
    data class Accessory(val id: String, val label: String, val symbol: String, val minAffection: Int)

    val outfits = listOf(
        Outfit("asli", "Seragam asli", "none", 0),
        Outfit("sakura", "Sakura", "hue-rotate(-18deg) saturate(0.8) brightness(1.45)", 30),
        Outfit("laut", "Biru laut", "hue-rotate(200deg) saturate(1.1) brightness(1.15)", 45),
        Outfit("hutan", "Hijau hutan", "hue-rotate(115deg) saturate(0.9) brightness(1.1)", 60),
        Outfit("malam", "Ungu malam", "hue-rotate(255deg) saturate(1.0) brightness(1.0)", 75),
        Outfit("salju", "Putih salju", "grayscale(1) brightness(1.9)", 90)
    )

    val accessories = listOf(
        Accessory("none", "Tanpa aksesori", "", 0),
        Accessory("pita", "Pita", "🎀", 25),
        Accessory("bunga", "Bunga", "🌸", 50),
        Accessory("bintang", "Bintang", "⭐", 65),
        Accessory("mahkota", "Mahkota", "👑", 85)
    )

    fun outfit(id: String): Outfit = outfits.firstOrNull { it.id == id } ?: outfits.first()
    fun accessory(id: String): Accessory = accessories.firstOrNull { it.id == id } ?: accessories.first()

    /** Jumlah item yang terbuka pada affection tertentu (untuk notifikasi "baju baru kebuka"). */
    fun unlockedCount(affection: Int): Int =
        outfits.count { affection >= it.minAffection } + accessories.count { affection >= it.minAffection }
}
