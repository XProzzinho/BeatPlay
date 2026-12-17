package com.geanalves.transmiplay

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** anúncios pela internet: o aparelho se registra, baixa os dele e os gerais, e sem internet fica com os últimos */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NuvemTest {
    private val docs = java.util.concurrent.ConcurrentHashMap<String, JSONObject>()
    private val commits = CopyOnWriteArrayList<JSONObject>()
    private val baixados = CopyOnWriteArrayList<String>()

    /** um Firestore de mentira, bem pequeno */
    private fun banco(): ServerSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also { ss ->
        thread(isDaemon = true) {
            try { while (true) ss.accept().use { s ->
                val i = s.getInputStream().buffered()
                fun linha(): String { val b = StringBuilder(); while (true) { val c = i.read(); if (c < 0 || c == 10) break; if (c != 13) b.append(c.toChar()) }; return b.toString() }
                val (met, cam) = linha().split(" "); var tam = 0
                while (true) { val h = linha(); if (h.isEmpty()) break; if (h.startsWith("content-length:", true)) tam = h.substringAfter(':').trim().toInt() }
                val corpo = ByteArray(tam).also { var g = 0; while (g < tam) g += i.read(it, g, tam - g) }
                var cod = 200; var r = "{}"
                if (met == "POST") {
                    val w = JSONObject(String(corpo)).getJSONArray("writes").getJSONObject(0); commits += w
                    docs.getOrPut(w.getJSONObject("update").getString("name").substringAfter("/documents/")) { JSONObject().put("fields", JSONObject()) }
                } else {
                    val k = cam.substringAfter("/documents/"); if (k.startsWith("anuncios/")) baixados += k
                    val d = docs[k]; if (d == null) cod = 404 else r = d.toString()
                }
                s.getOutputStream().write("HTTP/1.1 $cod X\r\nContent-Length: ${r.toByteArray().size}\r\nConnection: close\r\n\r\n$r".toByteArray())
            } } catch (_: Exception) {}
        }
    }
    private fun lista(vararg v: String) = JSONObject().put("arrayValue", JSONObject().put("values", JSONArray(v.map { JSONObject().put("stringValue", it) })))
    private fun doc(vararg c: Pair<String, JSONObject>) = JSONObject().put("fields", JSONObject(c.toMap()))
    private fun imagem(n: Int) = doc("img" to JSONObject().put("bytesValue", Base64.encodeToString(byteArrayOf(-1, -40, -1, n.toByte(), 9), Base64.NO_WRAP)))

    @Test fun recebeOsDeleEOsGerais() {
        Hub.start(RuntimeEnvironment.getApplication())
        val ss = banco()
        Nuvem.servidor = "http://127.0.0.1:${ss.localPort}"; Nuvem.projeto = "teste"
        listOf("meu", "geral1", "geral2", "outro").forEachIndexed { i, n -> docs["anuncios/$n"] = imagem(i) }
        docs["config/anuncios"] = doc("gerais" to lista("geral1", "geral2"), "parados" to lista("geral2"))

        // primeira vez: se registra e recebe os gerais que não estão parados
        assertTrue(Nuvem.sincroniza())
        assertEquals(32, Nuvem.id.length)
        assertFalse(commits[0].getJSONObject("currentDocument").getBoolean("exists"))
        assertEquals(listOf("geral1"), Nuvem.ativos())
        assertEquals(listOf("geral1"), Anuncios.msgLista().getJSONArray("ids").let { a -> (0 until a.length()).map { a.getString(it) } })

        // o dono põe um só dele e volta o geral2: o dele vem primeiro, e nada é baixado de novo
        docs["clientes/${Nuvem.id}"] = doc("anuncios" to lista("meu"))
        docs["config/anuncios"] = doc("gerais" to lista("geral1", "geral2"))
        assertTrue(Nuvem.sincroniza())
        assertEquals(listOf("meu", "geral1", "geral2"), Nuvem.ativos())
        assertEquals(3, baixados.size)
        assertEquals(5, Anuncios.arquivo("meu")!!.length().toInt())

        // canto do vídeo: sem nenhum próprio usa os da tela cheia; com um só desse cliente, é só ele (e não vai pra tela cheia)
        fun cantos() = Anuncios.msgLista().getJSONArray("cantos").let { a -> (0 until a.length()).map { a.getString(it) } }
        assertEquals(listOf("meu", "geral1", "geral2"), cantos())
        docs["clientes/${Nuvem.id}"] = doc("anuncios" to lista("meu"), "cantos" to lista("outro"))
        assertTrue(Nuvem.sincroniza())
        assertEquals(listOf("outro"), cantos())
        assertEquals(listOf("meu", "geral1", "geral2"), Nuvem.ativos())
        assertEquals(4, Anuncios.msgLista().getJSONArray("ids").length())
        // parou o do canto: o canto fica vazio, não volta pros da tela cheia
        docs["clientes/${Nuvem.id}"] = doc("anuncios" to lista("meu"), "cantos" to lista("outro"), "parados" to lista("outro"))
        assertTrue(Nuvem.sincroniza()); assertTrue(cantos().isEmpty())
        docs["clientes/${Nuvem.id}"] = doc("anuncios" to lista("meu"))
        assertTrue(Nuvem.sincroniza()); assertEquals(3, cantos().size)

        // o dono desmarcou o geral1 pra este cliente: os outros continuam
        docs["clientes/${Nuvem.id}"] = doc("anuncios" to lista("meu"), "fora" to lista("geral1"))
        assertTrue(Nuvem.sincroniza()); assertEquals(listOf("meu", "geral2"), Nuvem.ativos())
        // um escolhido pra alguns clientes ("outro") chega por aqui, e para quando o dono para ele em todos
        docs["clientes/${Nuvem.id}"] = doc("anuncios" to lista("meu", "outro"))
        docs["config/anuncios"] = doc("gerais" to lista("geral1", "geral2"), "alguns" to lista("outro"))
        assertTrue(Nuvem.sincroniza()); assertEquals(listOf("meu", "outro", "geral1", "geral2"), Nuvem.ativos())
        docs["config/anuncios"] = doc("gerais" to lista("geral1", "geral2"), "alguns" to lista("outro"), "parados" to lista("outro"))
        assertTrue(Nuvem.sincroniza()); assertEquals(listOf("meu", "geral1", "geral2"), Nuvem.ativos())
        // canto escolhido só pra outros clientes: aqui o canto fica vazio
        docs["clientes/${Nuvem.id}"] = doc("anuncios" to lista("meu"))
        docs["config/anuncios"] = doc("gerais" to lista("geral1", "geral2"), "algunsCantos" to lista("outro"))
        assertTrue(Nuvem.sincroniza()); assertTrue(cantos().isEmpty()); assertEquals(3, Nuvem.ativos().size)
        docs["config/anuncios"] = doc("gerais" to lista("geral1", "geral2"))
        assertTrue(Nuvem.sincroniza()); assertEquals(3, cantos().size)

        // sem internet: continua com os últimos
        ss.close(); assertFalse(Nuvem.sincroniza())
        assertEquals(listOf("meu", "geral1", "geral2"), Nuvem.ativos())

        // apagou tudo: some do aparelho
        val ss2 = banco(); Nuvem.servidor = "http://127.0.0.1:${ss2.localPort}"
        docs["clientes/${Nuvem.id}"] = doc(); docs.remove("config/anuncios")
        assertTrue(Nuvem.sincroniza())
        assertTrue(Nuvem.ativos().isEmpty()); assertEquals(null, Anuncios.arquivo("meu"))
        ss2.close()
    }
}
