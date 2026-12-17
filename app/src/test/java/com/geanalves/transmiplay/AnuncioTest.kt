package com.geanalves.transmiplay

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.PrintWriter
import java.net.Socket
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/** anúncios: o SB Painel põe as imagens, e cada troca de música manda um pra TV e segura a música 10 segundos */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnuncioTest {
    private fun run(ms: Long) { var l = ms; while (l > 0) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)); Thread.sleep(15); l -= 250 } }
    private fun espera(cond: () -> Boolean): Boolean { repeat(120) { if (cond()) return true; run(250) }; return cond() }

    @Test fun anuncioEntreAsMusicas() {
        val porta = Messenger(Robolectric.buildService(RemoteService::class.java).create().get().onBind(null))
        val respostas = CopyOnWriteArrayList<Bundle>()
        val eu = Messenger(object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(m: Message) { if (m.what == RemoteService.ANUNCIOS) respostas += m.data }
        })
        fun pede(b: Bundle): Bundle {
            val n = respostas.size
            porta.send(Message.obtain(null, RemoteService.ANUNCIO).apply { replyTo = eu; data = b })
            assertTrue("sem resposta", espera { respostas.size > n })
            return respostas.last()
        }
        fun poe(txt: String): Bundle {
            val f = File.createTempFile("anuncio", ".jpg").apply { writeText(txt) }
            return pede(Bundle().apply { putString("acao", "poe"); putParcelable("img", ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)) })
        }
        assertEquals(0, pede(Bundle()).getStringArrayList("ids")!!.size)
        poe("imagem um"); val ids = poe("imagem dois").getStringArrayList("ids")!!
        assertEquals(2, ids.size)

        val got = CopyOnWriteArrayList<JSONObject>()
        val tv = Socket("127.0.0.1", Proto.CONTROL_PORT)
        Thread { try { tv.getInputStream().bufferedReader().forEachLine { got += JSONObject(it) } } catch (_: Exception) {} }.apply { isDaemon = true }.start()
        PrintWriter(tv.getOutputStream(), true).println("{\"t\":\"hello\",\"name\":\"TV\"}")
        assertTrue("a TV não recebeu a lista", espera { got.any { it.optString("t") == "anuncios" && it.getJSONArray("ids").length() == 2 } })
        // a TV baixa a imagem do celular
        assertArrayEquals("imagem um".toByteArray(), java.net.URL("http://127.0.0.1:${Proto.HTTP_PORT}/anuncio/${ids[0]}").readBytes())

        fun toca(v: String): JSONObject {
            val ini = Hub.now()
            Hub.playItem(Hub.Item("youtube", v, v, durMs = 200_000))
            assertTrue(espera { got.any { it.optString("t") == "load" && it.optString("url") == v } })
            val l = got.first { it.optString("t") == "load" && it.optString("url") == v }
            assertTrue("não começou", espera { got.any { it.optString("t") == "state" && it.optInt("id") == l.getInt("id") && it.optBoolean("playing") } })
            val s = got.first { it.optString("t") == "state" && it.optInt("id") == l.getInt("id") && it.optBoolean("playing") }
            assertEquals("a música começa do zero", 0L, s.getLong("pos"))
            l.put("espera", s.getLong("at") - ini)
            return l
        }
        val um = toca("aaaaaaaaaaa"); val dois = toca("bbbbbbbbbbb"); val tres = toca("ccccccccccc")
        assertEquals(listOf(ids[0], ids[1], ids[0]), listOf(um, dois, tres).map { it.optString("anuncio") })
        assertTrue("esperou ${um.getLong("espera")}", um.getLong("espera") in 9_500..12_000)

        // um parado: só passa o outro. Sem nenhum: volta ao normal
        pede(Bundle().apply { putString("acao", "liga"); putString("id", ids[0]); putBoolean("ativo", false) })
        assertEquals(ids[1], toca("ddddddddddd").optString("anuncio"))
        assertEquals(1, pede(Bundle().apply { putString("acao", "tira"); putString("id", ids[1]) }).getStringArrayList("ids")!!.size)
        val sem = toca("eeeeeeeeeee")
        assertFalse(sem.has("anuncio")); assertTrue(sem.getLong("espera") < 8_000)
        tv.close()
    }
}
