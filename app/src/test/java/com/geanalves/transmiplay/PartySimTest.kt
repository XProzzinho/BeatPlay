package com.geanalves.transmiplay

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Socket
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Simulação da festa com uma TV de mentira:
 * 1) a fila acaba e a música para no fim (DJ automático desligado);
 * 2) alguém pede uma música depois disso: ela tem que começar sozinha (antes ficava parada na fila);
 * 3) com o DJ automático ligado, quando a fila acaba ele escolhe outra e continua tocando (sem pausar).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PartySimTest {
    /** anda o relógio do app (o Robolectric só avança o tempo quando a gente manda) */
    private fun run(ms: Long) {
        var left = ms
        while (left > 0) {
            val step = minOf(250L, left)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            Thread.sleep(15)
            left -= step
        }
    }

    private fun waitFor(maxMs: Long, cond: () -> Boolean): Boolean {
        var t = 0L
        while (t < maxMs) { if (cond()) return true; run(250); t += 250 }
        return cond()
    }

    @Test fun festaNaoPausaNoFim() {
        Robolectric.buildActivity(MainActivity::class.java, android.content.Intent(android.content.Intent.ACTION_MAIN)).setup()
        run(1500)
        // TV de mentira: conecta e guarda tudo o que o celular manda pra ela
        val got = CopyOnWriteArrayList<String>()
        val tv = Socket("127.0.0.1", Proto.CONTROL_PORT)
        PrintWriter(tv.getOutputStream(), true).println("{\"t\":\"hello\",\"name\":\"TV de Teste\"}")
        Thread { try { BufferedReader(InputStreamReader(tv.getInputStream())).forEachLine { got += it } } catch (_: Exception) {} }
            .apply { isDaemon = true }.start()
        assertTrue("a TV de teste não conectou", waitFor(5000) { Hub.tvs.any { it.name == "TV de Teste" } })

        Party.setOn(true)
        Party.autoDj = false
        val g = Party.group
        val s = Hub.sessionFor(g)

        // 1) uma música curta (35 s) e a fila vazia: no fim ela para
        val a = Hub.Item("youtube", "aaaaaaaaaaa", "Cantor A - Musica A", durMs = 35_000, by = "Ana")
        Hub.enqueueIn(g, a)
        assertTrue("a primeira não começou", waitFor(8000) { s.current === a && s.playing })
        assertTrue("a TV não recebeu a música", waitFor(3000) { got.any { it.contains("aaaaaaaaaaa") } })
        assertTrue("a primeira não acabou", waitFor(45_000) { !s.playing && s.endedHandled })

        // 2) pedido depois que tudo parou: tem que começar na hora
        val b = Hub.Item("youtube", "bbbbbbbbbbb", "Cantor B - Musica B", durMs = 35_000, by = "Léo")
        Hub.enqueueIn(g, b)
        assertTrue("o pedido ficou parado na fila depois do fim", waitFor(8000) { s.current === b && s.playing })
        assertEquals(0, s.queue.size)

        // 3) DJ automático ligado: quando a fila acaba, ele escolhe outra e continua
        Party.autoDj = true
        assertTrue("o DJ automático deixou parar no fim", waitFor(90_000) {
            val c = s.current
            c != null && c !== b && c.auto && s.playing
        })
        assertFalse(s.current?.url == b.url)
        tv.close()
    }
}
