package com.hikari.pocketcompanion.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.hikari.pocketcompanion.R

/**
 * Komponen tampilan minimalis Hikari (putih bersih / gelap otomatis):
 * judul, section, baris menu dengan ikon + chevron, kartu, tombol, sakelar, pilihan.
 */
object UiKit {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun color(context: Context, res: Int) = ContextCompat.getColor(context, res)

    /** Pasang halaman bergulir dengan judul; kembalikan wadah isinya. */
    fun page(activity: Activity, title: String, showBack: Boolean = true): LinearLayout {
        val ctx = activity
        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            setBackgroundColor(color(ctx, R.color.ui_bg))
        }
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 20), dp(ctx, 16), dp(ctx, 20), dp(ctx, 32))
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (showBack) {
            header.addView(TextView(ctx).apply {
                text = "←"
                textSize = 22f
                setTextColor(color(ctx, R.color.ui_text))
                setPadding(0, 0, dp(ctx, 14), 0)
                contentDescription = "Kembali"
                setOnClickListener { activity.finish() }
            })
        }
        header.addView(TextView(ctx).apply {
            text = title
            textSize = 22f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(color(ctx, R.color.ui_text))
        })
        body.addView(header)
        scroll.addView(body)
        activity.setContentView(scroll)
        return body
    }

    fun section(parent: ViewGroup, text: String): TextView {
        val ctx = parent.context
        return TextView(ctx).apply {
            this.text = text
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(color(ctx, R.color.ui_subtle))
            setPadding(0, dp(ctx, 24), 0, dp(ctx, 6))
            parent.addView(this)
        }
    }

    fun text(parent: ViewGroup, text: String, caption: Boolean = false): TextView {
        val ctx = parent.context
        return TextView(ctx).apply {
            this.text = text
            textSize = if (caption) 13f else 15f
            setTextColor(color(ctx, if (caption) R.color.ui_subtle else R.color.ui_text))
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(ctx, 4), 0, dp(ctx, 4))
            parent.addView(this)
        }
    }

    fun divider(parent: ViewGroup) {
        val ctx = parent.context
        parent.addView(View(ctx).apply {
            setBackgroundColor(color(ctx, R.color.ui_divider))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1)).apply {
            topMargin = dp(ctx, 8)
            bottomMargin = dp(ctx, 8)
        })
    }

    fun card(parent: ViewGroup): LinearLayout {
        val ctx = parent.context
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 14))
        }
        parent.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(ctx, 12) })
        return card
    }

    class Row(val root: View, val title: TextView, val subtitle: TextView)

    /** Baris menu: ikon, judul, keterangan kecil, chevron. */
    fun row(
        parent: ViewGroup,
        iconRes: Int?,
        title: String,
        subtitle: String? = null,
        onClick: (() -> Unit)? = null
    ): Row {
        val ctx = parent.context
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_row)
            setPadding(dp(ctx, 4), dp(ctx, 12), dp(ctx, 4), dp(ctx, 12))
            isClickable = onClick != null
            if (onClick != null) setOnClickListener { onClick() }
        }
        if (iconRes != null) {
            root.addView(ImageView(ctx).apply {
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(color(ctx, R.color.ui_text))
            }, LinearLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22)).apply { marginEnd = dp(ctx, 16) })
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val titleView = TextView(ctx).apply {
            text = title
            textSize = 16f
            setTextColor(color(ctx, R.color.ui_text))
        }
        val subtitleView = TextView(ctx).apply {
            text = subtitle.orEmpty()
            textSize = 13f
            setTextColor(color(ctx, R.color.ui_subtle))
            visibility = if (subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
        }
        texts.addView(titleView)
        texts.addView(subtitleView)
        root.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (onClick != null) {
            root.addView(ImageView(ctx).apply {
                setImageResource(R.drawable.ic_ui_chevron)
                imageTintList = ColorStateList.valueOf(color(ctx, R.color.ui_subtle))
            }, LinearLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20)))
        }
        parent.addView(root, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return Row(root, titleView, subtitleView)
    }

    fun setSubtitle(row: Row, text: String?) {
        row.subtitle.text = text.orEmpty()
        row.subtitle.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun primaryButton(parent: ViewGroup, text: String, onClick: () -> Unit): MaterialButton {
        val ctx = parent.context
        return MaterialButton(ctx).apply {
            this.text = text
            isAllCaps = false
            textSize = 15f
            cornerRadius = dp(ctx, 14)
            backgroundTintList = ColorStateList.valueOf(color(ctx, R.color.ui_btn))
            setTextColor(color(ctx, R.color.ui_btn_text))
            minHeight = dp(ctx, 52)
            insetTop = 0
            insetBottom = 0
            setOnClickListener { onClick() }
            parent.addView(this, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(ctx, 12) })
        }
    }

    fun secondaryButton(parent: ViewGroup, text: String, onClick: () -> Unit): MaterialButton {
        val ctx = parent.context
        return MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            this.text = text
            isAllCaps = false
            textSize = 14f
            cornerRadius = dp(ctx, 12)
            strokeColor = ColorStateList.valueOf(color(ctx, R.color.ui_divider))
            strokeWidth = dp(ctx, 1)
            setTextColor(color(ctx, R.color.ui_text))
            insetTop = 0
            insetBottom = 0
            setOnClickListener { onClick() }
            parent.addView(this, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(ctx, 8) })
        }
    }

    fun switchRow(
        parent: ViewGroup,
        title: String,
        subtitle: String?,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): SwitchCompat {
        val ctx = parent.context
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 4), dp(ctx, 10), 0, dp(ctx, 10))
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(ctx).apply {
            text = title
            textSize = 16f
            setTextColor(color(ctx, R.color.ui_text))
        })
        if (!subtitle.isNullOrBlank()) {
            texts.addView(TextView(ctx).apply {
                text = subtitle
                textSize = 13f
                setTextColor(color(ctx, R.color.ui_subtle))
            })
        }
        root.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = SwitchCompat(ctx).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        root.addView(sw)
        parent.addView(root)
        return sw
    }

    /** Pilihan tunggal berderet (mis. preset suara, mode respons). */
    fun choices(
        parent: ViewGroup,
        options: List<Pair<String, String>>,
        selected: String,
        onSelect: (String) -> Unit
    ): RadioGroup {
        val ctx = parent.context
        val group = RadioGroup(ctx).apply { orientation = RadioGroup.VERTICAL }
        options.forEachIndexed { index, (id, label) ->
            val rb = RadioButton(ctx).apply {
                this.id = View.generateViewId()
                text = label
                textSize = 15f
                setTextColor(color(ctx, R.color.ui_text))
                buttonTintList = ColorStateList.valueOf(color(ctx, R.color.ui_text))
                tag = id
                setPadding(dp(ctx, 6), dp(ctx, 6), 0, dp(ctx, 6))
            }
            group.addView(rb)
            if (id == selected || (index == 0 && options.none { it.first == selected })) rb.isChecked = true
        }
        group.setOnCheckedChangeListener { g, checkedId ->
            val tag = g.findViewById<RadioButton>(checkedId)?.tag as? String ?: return@setOnCheckedChangeListener
            onSelect(tag)
        }
        parent.addView(group)
        return group
    }

    /** Slider dengan label yang ikut berubah. */
    fun slider(
        parent: ViewGroup,
        min: Int,
        max: Int,
        value: Int,
        label: (Int) -> String,
        onChange: (Int) -> Unit
    ): SeekBar {
        val ctx = parent.context
        val labelView = TextView(ctx).apply {
            text = label(value)
            textSize = 15f
            setTextColor(color(ctx, R.color.ui_text))
            setPadding(dp(ctx, 4), dp(ctx, 10), 0, 0)
        }
        parent.addView(labelView)
        val seek = SeekBar(ctx).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            progressTintList = ColorStateList.valueOf(color(ctx, R.color.ui_text))
            thumbTintList = ColorStateList.valueOf(color(ctx, R.color.ui_text))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    labelView.text = label(progress + min)
                    if (fromUser) onChange(progress + min)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        parent.addView(seek)
        return seek
    }

    /** Wadah horizontal untuk beberapa tombol sejajar. */
    fun hbox(parent: ViewGroup): LinearLayout {
        val ctx = parent.context
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        parent.addView(box, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return box
    }

    fun weighted(view: View, marginDp: Int = 4) {
        val ctx = view.context
        view.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(ctx, marginDp)
            marginEnd = dp(ctx, marginDp)
        }
    }

    @Suppress("unused")
    fun spacer(parent: ViewGroup, heightDp: Int) {
        parent.addView(FrameLayout(parent.context), LinearLayout.LayoutParams(1, dp(parent.context, heightDp)))
    }
}
