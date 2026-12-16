package com.geanalves.transmiplay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Tema roxo do BeatPlay: fundo roxo-noite, cartões lisos sem borda, letra Lexend (feita pra ler fácil). */
object Neon {
    val bgTop = Color.parseColor("#150D2E")
    val bgMid = bgTop
    val bgBottom = Color.parseColor("#1B1239")   // barra de baixo
    val card = Color.parseColor("#231845")
    val fundoFolha = Color.parseColor("#1B1239") // janelas que sobem de baixo
    val cardHi = Color.parseColor("#32245F")
    val stroke = Color.parseColor("#49377F")
    val purple = Color.parseColor("#7C3AED")     // botão principal
    val purple2 = purple
    val lilac = Color.parseColor("#B99BFF")      // ícones e textos de destaque
    val blue = Color.parseColor("#A855F7")
    val green = Color.parseColor("#16A34A")
    val greenLight = Color.parseColor("#4ADE80")
    val greenDark = Color.parseColor("#12352B")
    val red = Color.parseColor("#D92D4A")
    val redLight = Color.parseColor("#FF7B86")
    val soft = Color.parseColor("#C1B5E3")       // texto secundário
    val white = Color.parseColor("#F8F5FF")      // texto principal
    val onAccent = Color.WHITE
    val track = cardHi

    private var fNormal: Typeface? = null
    private var fForte: Typeface? = null
    private fun fonte(ctx: Context, nome: String, peso: Int) =
        try { Typeface.createFromAsset(ctx.assets, "fontes/$nome.ttf") } catch (_: Exception) { Typeface.create("sans-serif", peso) }
    fun normal(ctx: Context): Typeface = fNormal ?: fonte(ctx, "lexend_regular", Typeface.NORMAL).also { fNormal = it }
    fun forte(ctx: Context): Typeface = fForte ?: fonte(ctx, "lexend_forte", Typeface.BOLD).also { fForte = it }

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun background() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(bgTop, bgMid, bgBottom))

    fun cardBg(ctx: Context, color: Int = card, radius: Int = 18, strokeColor: Int = stroke, strokeW: Int = 0) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(ctx, radius).toFloat()
            if (strokeW > 0) setStroke(dp(ctx, strokeW), strokeColor)
        }

    /** cartão neon clean: fundo escuro com um toque da cor e borda fina colorida */
    fun neonBg(ctx: Context, cor: Int, radius: Int = 20, on: Boolean = false) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.argb(if (on) 70 else 38, Color.red(cor), Color.green(cor), Color.blue(cor)), Color.argb(if (on) 30 else 10, Color.red(cor), Color.green(cor), Color.blue(cor))),
    ).apply {
        cornerRadius = dp(ctx, radius).toFloat()
        setStroke(dp(ctx, if (on) 2 else 1), Color.argb(if (on) 255 else 170, Color.red(cor), Color.green(cor), Color.blue(cor)))
    }

    fun buttonBg(ctx: Context, radius: Int = 18) = cardBg(ctx, purple, radius)

    fun circle(color: Int, strokeColor: Int = 0, strokeW: Int = 0) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(color); if (strokeW > 0) setStroke(strokeW, strokeColor)
    }

    fun text(ctx: Context, s: CharSequence, size: Float = 15f, color: Int = white, bold: Boolean = false) =
        TextView(ctx).apply {
            text = s; textSize = size; setTextColor(color)
            typeface = if (bold) forte(ctx) else normal(ctx)
        }

    fun icon(ctx: Context, res: Int, tint: Int = white, pad: Int = 8, onClick: (() -> Unit)? = null) =
        ImageView(ctx).apply {
            setImageResource(res); setColorFilter(tint)
            setPadding(dp(ctx, pad), dp(ctx, pad), dp(ctx, pad), dp(ctx, pad))
            if (onClick != null) {
                setOnClickListener { onClick() }
                setBackgroundResource(android.R.drawable.list_selector_background)
            }
        }

    /** botão grande com ícone */
    fun bigButton(ctx: Context, label: String, iconRes: Int?, onClick: () -> Unit): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = buttonBg(ctx)
            setPadding(dp(ctx, 18), dp(ctx, 14), dp(ctx, 18), dp(ctx, 14))
            isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
            if (iconRes != null) addView(icon(ctx, iconRes, onAccent, 0), LinearLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22)))
            minimumHeight = dp(ctx, 56)
            addView(text(ctx, label, 16f, onAccent, true).apply { setPadding(dp(ctx, 10), 0, 0, 0) })
        }

    /** "Transmi" branco + "play" roxo */
    fun brand(ctx: Context, first: String, second: String, size: Float): TextView {
        val sp = android.text.SpannableStringBuilder(first + second)
        sp.setSpan(android.text.style.ForegroundColorSpan(lilac), first.length, first.length + second.length, 0)
        return text(ctx, sp, size, white, true)
    }

    /** chave liga/desliga redondinha */
    class Toggle(ctx: Context, initial: Boolean, private val onChange: (Boolean) -> Unit) : View(ctx) {
        var on = initial
            set(v) { field = v; invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { setOnClickListener { on = !on; onChange(on) }; isFocusable = true }
        override fun onInitializeAccessibilityNodeInfo(i: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(i); i.className = "android.widget.Switch"; i.isCheckable = true; i.isChecked = on
        }
        override fun onDraw(c: Canvas) {
            val h = height.toFloat(); val w = width.toFloat()
            p.color = if (on) green else stroke
            c.drawRoundRect(RectF(0f, 0f, w, h), h / 2, h / 2, p)
            p.color = Color.WHITE
            val r = h / 2 - h * 0.12f
            c.drawCircle(if (on) w - h / 2 else h / 2, h / 2, r, p)
        }
    }
}
