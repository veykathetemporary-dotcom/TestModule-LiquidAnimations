package dev.fluidui.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.roundToInt

// Small building blocks so every screen shares one glass look.

fun Context.px(dp: Int): Int = (dp * resources.displayMetrics.density).roundToInt()

fun Context.glass(radius: Int = 22, strong: Boolean = false) = GradientDrawable().apply {
    cornerRadius = px(radius).toFloat()
    setColor(if (strong) 0x3DFFFFFF else 0x14FFFFFF)
    setStroke(px(1), if (strong) 0x66FFFFFF else 0x29FFFFFF)
}

fun Context.label(value: String, size: Float = 14f, color: Int = 0xFFE9EEF8.toInt(), bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

fun Context.hint(value: String) = label(value, 13f, 0xFF9AA6BD.toInt())

fun Context.pill(value: String, selected: Boolean = false, onClick: () -> Unit) =
    label(value, 14f).apply {
        background = glass(20, selected)
        setPadding(px(16), px(10), px(16), px(10))
        gravity = android.view.Gravity.CENTER
        minHeight = px(44)
        isSelected = selected
        setOnClickListener { onClick() }
    }

fun LinearLayout.add(view: View, top: Int = 0) {
    addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.px(top) })
}

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Context.card(title: String, build: LinearLayout.() -> Unit) = column().apply {
    background = glass()
    setPadding(px(18), px(16), px(18), px(16))
    add(label(title, 16f, bold = true))
    build()
}

fun Context.slider(
    title: String,
    min: Float,
    max: Float,
    step: Float,
    value: Float,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
): View = column().apply {
    val caption = label("$title  ·  ${format(value)}")
    add(caption)
    add(
        SeekBar(context).apply {
            this.max = ((max - min) / step).roundToInt()
            progress = ((value - min) / step).roundToInt()
            contentDescription = title
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = min + progress * step
                    caption.text = "$title  ·  ${format(v)}"
                    onChange(v)
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        },
        6,
    )
}
