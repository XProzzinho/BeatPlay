package com.geanalves.transmiplay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Desenho de cada estilo da festa (o mesmo aparece na TV do Início e nos botões de escolher). */
object Cenas {
    private const val W = 320f
    private const val H = 180f

    /** desenha a cena [estilo] ocupando a área toda */
    fun desenha(c: Canvas, estilo: String, area: RectF) {
        c.save()
        c.clipRect(area)
        val k = max(area.width() / W, area.height() / H)
        c.translate(area.centerX() - W * k / 2, area.centerY() - H * k / 2)
        c.scale(k, k)
        Pincel(c).cena(estilo)
        c.restore()
    }

    private class Pincel(val c: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun cor(s: String, a: Float = 1f) { p.color = Color.parseColor(s); p.alpha = (255 * a).toInt(); p.style = Paint.Style.FILL }
        fun traco(s: String, w: Float, a: Float = 1f) { cor(s, a); p.style = Paint.Style.STROKE; p.strokeWidth = w; p.strokeCap = Paint.Cap.ROUND }
        fun fundo(s: String) { cor(s); c.drawRect(0f, 0f, W, H, p) }
        fun ret(x: Float, y: Float, w: Float, h: Float, r: Float = 0f) = c.drawRoundRect(x, y, x + w, y + h, r, r, p)
        fun bola(x: Float, y: Float, r: Float) = c.drawCircle(x, y, r, p)
        fun linha(x1: Float, y1: Float, x2: Float, y2: Float) = c.drawLine(x1, y1, x2, y2, p)
        fun forma(vararg v: Float) {
            val f = Path().apply { moveTo(v[0], v[1]); for (i in 2 until v.size step 2) lineTo(v[i], v[i + 1]); close() }
            c.drawPath(f, p)
        }
        fun feixe(x: Float, y: Float, a: Float, b: Float, s: String, al: Float) { cor(s, al); forma(x, y, a, H, b, H) }
        fun globo(x: Float, y: Float, r: Float, claro: String, risco: String) {
            traco(claro, 2f); linha(x, 0f, x, y - r)
            cor(claro); bola(x, y, r)
            traco(risco, 1.6f)
            for (i in -1..1) { val dy = r * 0.5f * i; val m = kotlin.math.sqrt(r * r - dy * dy); linha(x - m, y + dy, x + m, y + dy) }
            linha(x, y - r, x, y + r)
            c.drawOval(x - r * 0.55f, y - r, x + r * 0.55f, y + r, p)
        }
        /** varal com itens pendurados, de uma ponta à outra */
        fun varal(y: Float, queda: Float, n: Int, fio: String, item: (Int, Float, Float) -> Unit) {
            traco(fio, 2f)
            c.drawPath(Path().apply { moveTo(0f, y); quadTo(W / 2, y + queda * 2, W, y) }, p)
            for (i in 0 until n) { val t = (i + 0.5f) / n; item(i, W * t, y + 4 * queda * t * (1 - t)) }
        }

        fun cena(e: String) = when (e) {
            "rodeio" -> {
                fundo("#5A2E18"); traco("#43200F", 3f); for (x in 0..6) linha(x * 54f, 0f, x * 54f, H)
                cor("#F2C230"); bola(160f, 100f, 58f)
                cor("#2B140A"); c.drawOval(84f, 106f, 236f, 138f, p)
                c.drawPath(Path().apply { moveTo(118f, 120f); cubicTo(120f, 70f, 138f, 56f, 160f, 70f); cubicTo(182f, 56f, 200f, 70f, 202f, 120f); close() }, p)
                cor("#C2410C"); ret(119f, 104f, 82f, 9f)
                varal(14f, 12f, 9, "#2B140A") { _, x, y -> cor("#FFE08A"); bola(x, y + 5, 6f) }
            }
            "verao" -> {
                fundo("#FF8A5C"); cor("#FF5F7E"); ret(0f, 0f, W, 50f)
                cor("#FFE08A"); bola(170f, 88f, 40f); cor("#0E8FA8"); ret(0f, 92f, W, 88f)
                traco("#FFE08A", 4f); linha(135f, 104f, 205f, 104f); linha(145f, 116f, 195f, 116f); linha(155f, 128f, 185f, 128f)
                cor("#F2CF94"); c.drawPath(Path().apply { moveTo(0f, 146f); cubicTo(90f, 126f, 200f, 166f, 320f, 140f); lineTo(W, H); lineTo(0f, H); close() }, p)
                traco("#4A2545", 7f); c.drawPath(Path().apply { moveTo(52f, 152f); quadTo(54f, 96f, 72f, 60f) }, p)
                traco("#4A2545", 8f)
                for ((x, y) in listOf(20f to 66f, 28f to 36f, 112f to 34f, 120f to 72f)) c.drawPath(Path().apply { moveTo(72f, 60f); quadTo((72 + x) / 2, minOf(y, 50f) - 10, x, y) }, p)
                Unit
            }
            "palco" -> {
                fundo("#0B1A3F"); feixe(50f, 8f, 110f, 180f, "#FFF3C4", .35f); feixe(270f, 8f, 140f, 210f, "#FFF3C4", .35f); feixe(160f, 8f, 120f, 200f, "#FFF3C4", .35f)
                traco("#4464A8", 8f); linha(0f, 8f, W, 8f); cor("#FFD65A"); bola(50f, 13f, 8f); bola(160f, 13f, 8f); bola(270f, 13f, 8f)
                cor("#27407C"); forma(30f, 140f, 290f, 140f, 320f, 180f, 0f, 180f)
                cor("#050B1F"); bola(160f, 76f, 10f); forma(148f, 90f, 172f, 90f, 176f, 140f, 144f, 140f); traco("#050B1F", 7f); linha(169f, 96f, 187f, 78f)
            }
            "disco" -> {
                fundo("#3B0A45")
                val cs = listOf("#FF4FA3", "#FFD60A", "#22D3EE", "#A855F7", "#FB923C")
                for (l in 0..2) for (i in 0..7) { cor(cs[(i * 2 + l * 3) % 5]); val a = 102f + l * 26; val b = a + 26
                    fun x(n: Int, y: Float) = 160 + (n - 4) * (24 + (y - 102) * .62f)
                    forma(x(i, a), a, x(i + 1, a), a, x(i + 1, b) - 1, b - 1, x(i, b), b - 1) }
                globo(160f, 52f, 30f, "#F5E9FF", "#8B5CA6")
            }
            "funk" -> {
                fundo("#0A5C43"); cor("#FFD60A"); ret(0f, 0f, W, 30f)
                for ((x, y) in listOf(18f to 20f, 116f to 38f, 214f to 20f)) {
                    cor("#07120E"); ret(x, y, 88f, 170f, 4f)
                    for (dy in listOf(42f, 108f)) { traco("#FFD60A", 6f); bola(x + 44, y + dy, 27f); cor("#FF4FA3"); bola(x + 44, y + dy, 10f) }
                }
            }
            "arraia" -> {
                fundo("#15245C"); cor("#FFF3C4"); for ((x, y) in listOf(30f to 70f, 80f to 96f, 250f to 74f, 290f to 104f, 214f to 100f)) bola(x, y, 2.2f)
                val cs = listOf("#EF4444", "#FFD60A", "#22C55E", "#38BDF8", "#FB923C")
                for (l in 0..1) varal(10f + l * 26, 10f, 10, "#DDE4FF") { i, x, y -> cor(cs[(i + l) % 5]); forma(x - 11, y, x + 11, y, x + 11, y + 22, x, y + 14, x - 11, y + 22) }
                cor("#F97316"); c.drawPath(Path().apply { moveTo(126f, 156f); cubicTo(118f, 120f, 152f, 118f, 160f, 82f); cubicTo(172f, 116f, 204f, 122f, 194f, 156f); close() }, p)
                cor("#FFD60A"); c.drawPath(Path().apply { moveTo(142f, 156f); cubicTo(140f, 134f, 158f, 132f, 162f, 112f); cubicTo(168f, 132f, 182f, 136f, 178f, 156f); close() }, p)
                traco("#6B3A1E", 10f); linha(116f, 164f, 204f, 152f); linha(116f, 152f, 204f, 164f)
            }
            "samba" -> {
                fundo("#0B6B3A"); cor("#0F8A4B"); for (i in 0..5) c.drawOval(i * 62f - 30, -24f, i * 62f + 34, 40f, p)
                cor("#F2C230"); bola(160f, 104f, 62f); cor("#FFF6DC"); bola(160f, 104f, 48f)
                cor("#C98A12"); for (i in 0..7) { val a = i * Math.PI / 4 + .39; bola(160 + 55 * cos(a).toFloat(), 104 + 55 * sin(a).toFloat(), 5f) }
                cor("#8A4B16"); ret(40f, 70f, 40f, 110f, 6f); cor("#FFF6DC"); ret(36f, 64f, 48f, 12f, 5f); cor("#8A4B16"); ret(242f, 84f, 44f, 96f, 6f); cor("#FFF6DC"); ret(238f, 78f, 52f, 12f, 5f)
            }
            "niver" -> {
                fundo("#FFE3EC"); val cs = listOf("#FF4FA3", "#38BDF8", "#FFD60A", "#A855F7", "#34D399")
                for ((i, v) in listOf(50f to 70f, 104f to 42f, 216f to 46f, 270f to 76f).withIndex()) { traco("#B08AA0", 1.5f); linha(v.first, v.second + 26, v.first - 4, 180f); cor(cs[i]); c.drawOval(v.first - 21, v.second - 26, v.first + 21, v.second + 26, p) }
                cor("#A855F7"); ret(112f, 128f, 96f, 52f, 6f); cor("#FFFFFF"); ret(112f, 124f, 96f, 14f, 7f); cor("#FF4FA3"); ret(130f, 100f, 60f, 26f, 5f)
                traco("#38BDF8", 5f); linha(160f, 82f, 160f, 98f); cor("#FB923C"); c.drawOval(155f, 66f, 165f, 81f, p)
            }
            "rave" -> {
                fundo("#07041F"); for (i in 0..3) { traco(if (i % 2 == 0) "#22D3EE" else "#FF4FA3", 4f, .8f); bola(160f, 84f, 22f + i * 22) }
                val hs = floatArrayOf(40f, 74f, 52f, 96f, 66f, 110f, 80f, 58f, 100f, 70f, 48f, 84f, 38f)
                hs.forEachIndexed { i, h -> cor(if (i % 2 == 0) "#A855F7" else "#22D3EE"); ret(8f + i * 23.6f, H - h * .72f, 17f, h, 3f) }
            }
            "luzes" -> {
                fundo("#0A0A1C"); feixe(40f, 0f, 60f, 130f, "#EF4444", .55f); feixe(120f, 0f, 30f, 100f, "#FFD60A", .45f); feixe(200f, 0f, 200f, 280f, "#22C55E", .45f); feixe(280f, 0f, 180f, 260f, "#38BDF8", .55f)
                val cs = listOf("#FFD60A", "#FF4FA3", "#38BDF8", "#34D399"); for (i in 0..21) { cor(cs[i % 4]); ret((i * 53 % 310).toFloat(), (i * 37 % 120).toFloat() + 14, 7f, 4f, 1f) }
            }
            "neon" -> {
                fundo("#0B0418"); traco("#A855F7", 3f); for (i in 0..5) linha(0f, 20f + i * 12, W, 150f - i * 22)
                traco("#22D3EE", 3f); for (i in 0..5) linha(0f, 150f - i * 22, W, 20f + i * 12)
                traco("#FF4FA3", 5f); c.drawRoundRect(10f, 10f, 310f, 170f, 14f, 14f, p)
            }
            "laser" -> {
                fundo("#03110A"); traco("#4ADE80", 2.4f); for (i in 0..10) linha(160f, 126f, i * 32f, 0f)
                cor("#0D2B1B"); ret(80f, 124f, 160f, 56f, 8f); traco("#4ADE80", 4f); bola(116f, 152f, 16f); bola(204f, 152f, 16f); linha(160f, 140f, 160f, 164f)
            }
            "claro" -> {
                fundo("#F2F7FF"); cor("#CFE0FF"); bola(280f, 20f, 70f); cor("#DDE9FF"); bola(30f, 170f, 80f)
                cor("#2563EB"); bola(160f, 86f, 42f); cor("#FFFFFF"); forma(148f, 64f, 148f, 108f, 184f, 86f)
            }
            else -> { // balada
                fundo("#1A0838"); feixe(160f, -10f, 20f, 90f, "#7C3AED", .55f); feixe(160f, -10f, 110f, 170f, "#FF4FA3", .5f); feixe(160f, -10f, 190f, 250f, "#22D3EE", .4f); feixe(160f, -10f, 270f, 340f, "#7C3AED", .55f)
                globo(160f, 50f, 25f, "#D8C9FF", "#7C3AED")
            }
        }
    }

    /** a cena como fundo de um botão, com cantos redondos e borda verde quando está escolhida */
    class Quadro(private val ctx: Context, private val estilo: String, private val escolhido: Boolean) : Drawable() {
        override fun draw(c: Canvas) {
            val r = Neon.dp(ctx, 12).toFloat(); val b = RectF(bounds)
            c.save(); c.clipPath(Path().apply { addRoundRect(b, r, r, Path.Direction.CW) })
            desenha(c, estilo, b); c.restore()
            if (escolhido) {
                val w = Neon.dp(ctx, 3).toFloat(); b.inset(w / 2, w / 2)
                c.drawRoundRect(b, r - w / 2, r - w / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w; color = Neon.greenLight })
            }
        }
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(f: ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}

/** A TV do Início: mostra no celular o que está passando nas televisões. */
class TvPreview(ctx: Context) : View(ctx) {
    var estilo = "balada"; set(v) { if (field != v) { field = v; fundo = null; invalidate() } }
    /** capa do vídeo que está tocando (sem capa, aparece o estilo da festa) */
    var capa: Bitmap? = null; set(v) { if (field !== v) { field = v; fundo = null; invalidate() } }
    var estado = ""; set(v) { if (field != v) { field = v; descreve(); invalidate() } }
    var titulo = ""; set(v) { if (field != v) { field = v; descreve(); invalidate() } }
    var tocando = false; set(v) { if (field != v) { field = v; invalidate() } }
    var apagada = true; set(v) { if (field != v) { field = v; invalidate() } }

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val txt = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var fundo: BitmapShader? = null

    private fun descreve() { contentDescription = "Na TV: $estado. $titulo" }

    override fun onMeasure(w: Int, h: Int) {
        val lw = MeasureSpec.getSize(w)
        setMeasuredDimension(lw, (lw * 9 / 16 + 8 * d).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { fundo = null }

    private fun tela() = RectF(5 * d, 5 * d, width - 5 * d, height - 13 * d)

    /** monta a imagem uma vez só; depois a animação só repete ela */
    private fun montaFundo(r: RectF): BitmapShader {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val im = capa
        if (im == null) Cenas.desenha(c, estilo, r) else {
            val k = max(r.width() / im.width, r.height() / im.height)
            c.save(); c.clipRect(r)
            c.drawBitmap(im, Matrix().apply { setScale(k, k); postTranslate(r.centerX() - im.width * k / 2, r.centerY() - im.height * k / 2) }, p)
            c.restore()
        }
        return BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        if (width == 0 || height == 0) return
        val preto = Color.parseColor("#05030D")
        p.shader = null; p.style = Paint.Style.FILL; p.alpha = 255
        // pé e moldura
        p.color = preto
        c.drawRoundRect(width / 2f - 46 * d, height - 16 * d, width / 2f + 46 * d, height.toFloat(), 8 * d, 8 * d, p)
        val moldura = RectF(0f, 0f, width.toFloat(), height - 8 * d)
        p.color = Neon.stroke; c.drawRoundRect(moldura, 15 * d, 15 * d, p)
        moldura.inset(d, d); p.color = preto; c.drawRoundRect(moldura, 14 * d, 14 * d, p)
        // imagem
        val r = tela()
        val f = fundo ?: montaFundo(r).also { fundo = it }
        p.shader = f; p.alpha = if (apagada) 46 else 255
        c.drawRoundRect(r, 9 * d, 9 * d, p)
        p.alpha = 255
        // sombra pro texto ficar sempre legível
        p.shader = LinearGradient(0f, r.bottom - 118 * d, 0f, r.bottom - 30 * d, Color.TRANSPARENT, Color.argb(235, 5, 3, 13), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, 9 * d, 9 * d, p)
        p.shader = null

        val x = r.left + 13 * d
        txt.typeface = Neon.forte(context); txt.textSize = 19 * sp; txt.color = Color.WHITE
        val l = StaticLayout.Builder.obtain(titulo, 0, titulo.length, txt, (r.width() - 26 * d).toInt())
            .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        val topo = r.bottom - 12 * d - l.height
        c.save(); c.translate(x, topo); l.draw(c); c.restore()

        var ex = x
        val base = topo - 7 * d
        if (tocando) {
            p.color = Color.parseColor("#FF4FA3")
            val t = android.os.SystemClock.uptimeMillis() / 1000f
            for (i in 0..2) {
                val h = 12 * d * (0.35f + 0.65f * kotlin.math.abs(sin(t * 4.2f + i * 1.3f)))
                c.drawRect(x + i * 5 * d, base - h, x + (i * 5 + 3) * d, base, p)
            }
            ex += 22 * d
            postInvalidateDelayed(66)
        }
        txt.typeface = Neon.normal(context); txt.textSize = 14 * sp; txt.color = Color.parseColor("#E9E1FF")
        c.drawText(estado, ex, base, txt)
    }
}
