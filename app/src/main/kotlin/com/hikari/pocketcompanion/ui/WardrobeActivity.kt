package com.hikari.pocketcompanion.ui

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.hikari.pocketcompanion.R
import com.hikari.pocketcompanion.model.Wardrobe
import com.hikari.pocketcompanion.service.OverlayService
import com.hikari.pocketcompanion.util.OverlayPrefs

/** Lemari Hikari: baju & aksesori yang terbuka sesuai affection. */
class WardrobeActivity : AppCompatActivity() {

    private lateinit var body: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    private fun render() {
        body = UiKit.page(this, "Lemari Hikari")
        val affection = OverlayPrefs.getStats(this).affection
        UiKit.text(body, "Affection Hikari sekarang $affection%. Makin dekat, makin banyak baju yang terbuka~",
            caption = true)

        UiKit.section(body, "Baju")
        val currentOutfit = OverlayPrefs.getOutfit(this)
        Wardrobe.outfits.forEach { outfit ->
            val unlocked = affection >= outfit.minAffection
            val subtitle = when {
                outfit.id == currentOutfit -> "Sedang dipakai"
                unlocked -> "Ketuk untuk pakai"
                else -> "Terkunci • butuh affection ${outfit.minAffection}%"
            }
            UiKit.row(body, if (unlocked) R.drawable.ic_ui_star else R.drawable.ic_ui_heart, outfit.label, subtitle,
                if (unlocked && outfit.id != currentOutfit) ({
                    OverlayPrefs.setOutfit(this, outfit.id)
                    applyToOverlay()
                    render()
                }) else null)
        }

        UiKit.section(body, "Aksesori")
        val currentAccessory = OverlayPrefs.getAccessory(this)
        Wardrobe.accessories.forEach { acc ->
            val unlocked = affection >= acc.minAffection
            val subtitle = when {
                acc.id == currentAccessory -> "Sedang dipakai"
                unlocked -> "Ketuk untuk pakai"
                else -> "Terkunci • butuh affection ${acc.minAffection}%"
            }
            val title = if (acc.symbol.isBlank()) acc.label else "${acc.symbol}  ${acc.label}"
            UiKit.row(body, null, title, subtitle,
                if (unlocked && acc.id != currentAccessory) ({
                    OverlayPrefs.setAccessory(this, acc.id)
                    applyToOverlay()
                    render()
                }) else null)
        }
    }

    private fun applyToOverlay() {
        if (!OverlayService.isRunning) return
        try {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_APPLY_WARDROBE))
        } catch (_: Exception) {}
    }
}
