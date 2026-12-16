package com.geanalves.transmiplay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.PrintWriter
import java.net.Socket
import java.time.Duration

/** Gera prints das telas (só pra conferir o visual). Rode com -Dshots=1 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {
    private fun shot(v: View, name: String) {
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val dir = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun rolagem(v: View): android.widget.ScrollView? = when (v) {
        is android.widget.ScrollView -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { rolagem(v.getChildAt(it)) }
        else -> null
    }

    private fun idle(ms: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        Thread.sleep(50)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun screens() {
        if (System.getProperty("shots").isNullOrEmpty()) return
        val ctrl = Robolectric.buildActivity(MainActivity::class.java,
            android.content.Intent(android.content.Intent.ACTION_MAIN)).setup()
        val a = ctrl.get()
        val root = a.window.decorView.rootView
        idle(200)
        shot(root, "0_abertura")
        idle(2500)
        // TVs de mentira se conectando
        val tvs = listOf("TV da Sala", "TV do Quarto", "TV da Cozinha").map { n ->
            Socket("127.0.0.1", Proto.CONTROL_PORT).also { s ->
                PrintWriter(s.getOutputStream(), true).println("{\"t\":\"hello\",\"name\":\"$n\"}")
            }
        }
        Thread.sleep(600); idle(300)
        fun campo(n: String) = MainActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(a)
        fun chama(n: String, vararg v: Int) = MainActivity::class.java.getDeclaredMethod(n, *Array(v.size) { Int::class.java })
            .apply { isAccessible = true }.invoke(a, *v.toTypedArray())
        fun folha() = campo("folha") as android.app.Dialog?
        fun acha(v: View, txt: String): View? = when {
            v is android.widget.TextView && v.text.toString() == txt -> generateSequence<View>(v) { it.parent as? View }.first { it.hasOnClickListeners() }
            v is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { acha(v.getChildAt(it), txt) }
            else -> null
        }
        fun toca(txt: String, em: View = root) { requireNotNull(acha(em, txt)) { "não achei o botão: $txt" }.performClick(); Thread.sleep(250); idle(300) }
        fun folhaShot(nome: String, rolar: Int = 0) {
            idle(400); val dv = folha()!!.window!!.decorView
            if (rolar > 0) { rolagem(dv)!!.scrollTo(0, rolar); idle(100) }
            shot(dv, nome)
        }
        val home = (campo("pages") as List<*>)[0] as android.widget.ScrollView

        shot(root, "1_inicio_parado")
        Hub.playItem(Hub.Item("media", "https://x/gangstar.mp3", "GANGSTAR - Oruam", durMs = 200_000))
        Hub.enqueue(Hub.Item("media", "https://x/b.mp3", "Nosso Quadro - Ana Castela", durMs = 180_000, by = "Duda"))
        Hub.enqueue(Hub.Item("media", "https://x/c.mp3", "Posturado e Calmo - Léo Santana", durMs = 190_000, by = "Rafa"))
        Thread.sleep(500); idle(2500)
        shot(root, "2_inicio_tocando")
        home.scrollTo(0, 100000); idle(100); shot(root, "2b_inicio_fim"); home.scrollTo(0, 0)

        // os botões novos fazem as mesmas ações de sempre
        check(Hub.playing); toca("Pausar"); check(!Hub.playing); toca("Tocar"); check(Hub.playing)
        val p0 = Hub.position(); toca("+ 10 s"); check(Hub.position() > p0 + 8000)
        toca("TV da Sala", root.let { chama("abrirOnde"); idle(300); folha()!!.window!!.decorView }); check(!Hub.tvs.first { it.name == "TV da Sala" }.enabled)
        toca("Transmitir para todas", folha()!!.window!!.decorView); check(Hub.tvs.all { it.enabled }); check(folha() == null)

        chama("selectTab", 2); idle(300); shot(root, "3_musicas")
        Library.create("Sertanejo"); toca("Playlists"); chama("refresh"); idle(200); shot(root, "3b_playlists"); toca("Fila da TV")
        toca("Próxima", home.also { chama("selectTab", 0) }); check(Hub.current?.title?.startsWith("Nosso Quadro") == true)

        chama("abrirOnde"); folhaShot("4_onde"); folha()!!.dismiss()
        for ((i, n) in listOf("5_link", "5b_arquivos", "5c_som", "5d_espelhar", "6_festa").withIndex()) { chama("selectSource", i); folhaShot(n); if (i == 4) { folhaShot("6b_festa_estilos", 520); folhaShot("6c_festa_fim", 100000) } }
        toca("Praia / verão", folha()!!.window!!.decorView); check(Party.style == "verao")
        toca("Encerrar a festa", folha()!!.window!!.decorView); check(!Party.on)
        toca("Começar a festa", folha()!!.window!!.decorView); check(Party.on)
        folha()!!.dismiss(); chama("selectTab", 3); idle(300); shot(root, "7_ajustes")
        val aj = (campo("pages") as List<*>)[3] as android.widget.ScrollView
        val antes = Party.limit; toca("+"); check(Party.limit == antes + 1); toca("−"); check(Party.limit == antes)
        aj.scrollTo(0, 2100); idle(100); shot(root, "7b_ajustes"); aj.scrollTo(0, 100000); idle(100); shot(root, "7c_ajustes")
        chama("selectTab", 0); idle(200); shot(root, "8_inicio_praia")
        toca("Parar tudo"); check(Hub.current == null)
        // um grupo a mais, com outra TV e uma Smart TV
        Hub.addGroup("Quarto"); Hub.selectGroup("Principal")
        Hub.moveTv(Hub.tvs.first { it.name == "TV do Quarto" }, "Quarto")
        Cast.devices += Cast.Dlna("uuid:teste", "Samsung 50 da Varanda", "http://127.0.0.1:9/ctl")
        Thread.sleep(300); idle(300); chama("abrirOnde"); folhaShot("9_grupos"); folhaShot("9b_grupos", 100000); folha()!!.dismiss()
        val open = MainActivity::class.java.getDeclaredMethod("openSpeaker", Hub.TvConn::class.java).apply { isAccessible = true }
        PrintWriter(tvs[0].getOutputStream(), true).println(
            "{\"t\":\"bt\",\"msg\":\"Som da TV saindo na JBL Flip 5\",\"state\":{\"has\":true,\"perm\":true,\"on\":true,\"scanning\":false," +
                "\"connected\":[{\"addr\":\"A1\",\"name\":\"JBL Flip 5\"}]," +
                "\"paired\":[{\"addr\":\"A1\",\"name\":\"JBL Flip 5\"},{\"addr\":\"A2\",\"name\":\"Caixa da Cozinha\"}]," +
                "\"found\":[{\"addr\":\"A3\",\"name\":\"Philco PBS50\"}],\"pending\":\"\"}}")
        Thread.sleep(500); idle(300)
        open.invoke(a, Hub.tvs.first { it.name == "TV da Sala" }); idle(400)
        val sd = campo("speakerDlg")!!
        val dialog = sd.javaClass.getDeclaredField("dialog").apply { isAccessible = true }.get(sd) as android.app.Dialog
        shot(dialog.window!!.decorView, "9c_caixa_de_som"); dialog.dismiss()

        tvs.forEach { it.close() }
    }
}
