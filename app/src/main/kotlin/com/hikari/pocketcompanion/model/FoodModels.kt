package com.hikari.pocketcompanion.model

/**
 * Kategori makanan yang dikenal Hikari. Nilai gizi di sini adalah bonus kecil di atas
 * efek aktivitas EAT yang sudah ada di ActivityBrain, bukan angka kalori nyata.
 */
enum class FoodCategory(
    val displayName: String,
    val emoji: String,
    val satiety: Int,
    val joy: Int,
    val affection: Int
) {
    DONUT("Donat", "🍩", 18, 12, 3),
    PIZZA("Pizza", "🍕", 30, 15, 4),
    VEGETABLES("Sayuran", "🥦", 14, 3, 0),
    FRUIT("Buah", "🍎", 16, 10, 2),
    RICE("Nasi", "🍚", 28, 8, 2),
    BREAD("Roti", "🍞", 20, 8, 2),
    MEAT("Daging", "🍗", 30, 12, 3),
    DESSERT("Dessert", "🍰", 16, 14, 3),
    DRINK("Minuman", "🥤", 6, 6, 1),
    OTHER("Makanan", "🍽️", 18, 7, 1),
    UNKNOWN("Tidak dikenal", "❓", 0, 0, 0)
}

enum class RecognitionStatus {
    SUCCESS,     // AI berhasil dan yakin bahwa ini makanan
    NOT_FOOD,    // AI berhasil, tapi bukan makanan
    UNAVAILABLE, // AI/model tidak siap; jangan klaim apa pun
    ERROR        // AI eksternal/local gagal
}

data class FoodLabelConfidence(
    val text: String,
    val confidence: Float
)

data class FoodRecognitionResult(
    val status: RecognitionStatus,
    val label: String = "",
    val category: FoodCategory = FoodCategory.UNKNOWN,
    val confidence: Float = 0f,
    val message: String = "",
    val source: String = "local",
    val rawLabels: List<FoodLabelConfidence> = emptyList()
) {
    val isFeedable: Boolean get() = status == RecognitionStatus.SUCCESS
}

data class FoodEntry(
    val label: String,
    val category: FoodCategory,
    val confidence: Float,
    val timestampMs: Long,
    val source: String
)

data class FavoriteFood(
    val label: String,
    val category: FoodCategory,
    val count: Int
)
