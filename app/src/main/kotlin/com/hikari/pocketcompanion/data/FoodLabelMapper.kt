package com.hikari.pocketcompanion.data

import com.hikari.pocketcompanion.model.FoodCategory
import com.hikari.pocketcompanion.model.FoodLabelConfidence
import com.hikari.pocketcompanion.model.FoodRecognitionResult
import com.hikari.pocketcompanion.model.RecognitionStatus
import java.util.Locale

/**
 * Mengubah label dari ML Kit / AI eksternal menjadi keputusan makanan.
 * Kunci: tidak pernah mengklaim "makanan" hanya karena ada label board/plate/table.
 */
object FoodLabelMapper {

    private const val CATEGORY_THRESHOLD = 0.52f
    private const val GENERIC_FOOD_THRESHOLD = 0.45f

    private data class Rule(
        val keywords: List<String>,
        val category: FoodCategory,
        val displayName: String
    )

    private val RULES = listOf(
        Rule(listOf("donut", "doughnut", "donat"), FoodCategory.DONUT, "Donat"),
        Rule(listOf("pizza", "piza"), FoodCategory.PIZZA, "Pizza"),
        Rule(
            listOf("vegetable", "broccoli", "carrot", "salad", "spinach", "cucumber", "lettuce", "sayur", "wortel", "brokoli"),
            FoodCategory.VEGETABLES,
            "Sayuran"
        ),
        Rule(
            listOf("fruit", "apple", "banana", "orange", "grape", "strawberry", "buah", "apel", "pisang"),
            FoodCategory.FRUIT,
            "Buah"
        ),
        Rule(listOf("rice", "nasi", "onigiri", "bento"), FoodCategory.RICE, "Nasi"),
        Rule(listOf("bread", "sandwich", "toast", "croissant", "roti"), FoodCategory.BREAD, "Roti"),
        Rule(listOf("meat", "steak", "chicken", "burger", "sausage", "daging", "ayam"), FoodCategory.MEAT, "Daging"),
        Rule(listOf("cake", "cookie", "ice cream", "chocolate", "dessert", "kue", "es krim"), FoodCategory.DESSERT, "Dessert"),
        Rule(listOf("drink", "coffee", "juice", "milk", "tea", "minuman", "kopi", "susu"), FoodCategory.DRINK, "Minuman")
    )

    private val GENERIC_FOOD_KEYWORDS = listOf(
        "food", "makanan", "meal", "dish", "snack", "dessert",
        "breakfast", "lunch", "dinner", "cuisine", "snack food"
    )

    fun map(rawLabels: List<FoodLabelConfidence>, source: String): FoodRecognitionResult {
        if (rawLabels.isEmpty()) {
            return FoodRecognitionResult(
                status = RecognitionStatus.UNAVAILABLE,
                message = "AI tidak mengembalikan label apa pun.",
                source = source
            )
        }

        val labels = rawLabels.map { it.copy(confidence = normalizeConfidence(it.confidence)) }

        var best: Pair<Rule, FoodLabelConfidence>? = null
        for (label in labels) {
            val text = normalize(label.text)
            for (rule in RULES) {
                if (rule.keywords.any { keyword -> text.contains(keyword) } &&
                    label.confidence >= CATEGORY_THRESHOLD
                ) {
                    if (best == null || label.confidence > best!!.second.confidence) {
                        best = rule to label
                    }
                }
            }
        }

        if (best != null) {
            val (rule, label) = best!!
            return FoodRecognitionResult(
                status = RecognitionStatus.SUCCESS,
                label = rule.displayName,
                category = rule.category,
                confidence = label.confidence,
                message = "",
                source = source,
                rawLabels = labels
            )
        }

        val genericFood = labels
            .filter { label -> GENERIC_FOOD_KEYWORDS.any { normalize(label.text).contains(it) } }
            .maxByOrNull { it.confidence }

        return if (genericFood != null && genericFood.confidence >= GENERIC_FOOD_THRESHOLD) {
            FoodRecognitionResult(
                status = RecognitionStatus.SUCCESS,
                label = "Makanan",
                category = FoodCategory.OTHER,
                confidence = genericFood.confidence,
                message = "",
                source = source,
                rawLabels = labels
            )
        } else {
            FoodRecognitionResult(
                status = RecognitionStatus.NOT_FOOD,
                label = "",
                category = FoodCategory.UNKNOWN,
                confidence = labels.maxOf { it.confidence },
                message = "AI selesai, tapi tidak ada label makanan yang meyakinkan.",
                source = source,
                rawLabels = labels
            )
        }
    }

    fun unavailable(message: String, source: String): FoodRecognitionResult = FoodRecognitionResult(
        status = RecognitionStatus.UNAVAILABLE,
        message = message,
        source = source
    )

    fun error(message: String, source: String): FoodRecognitionResult = FoodRecognitionResult(
        status = RecognitionStatus.ERROR,
        message = message,
        source = source
    )

    private fun normalize(value: String): String =
        value.lowercase(Locale.US).trim().replace('_', ' ')

    private fun normalizeConfidence(value: Float): Float = when {
        value <= 0f -> 0f
        value > 1f -> (value / 100f).coerceIn(0f, 1f)
        else -> value.coerceIn(0f, 1f)
    }
}
