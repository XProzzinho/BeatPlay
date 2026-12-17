package com.geanalves.transmiplay

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** o SoundBeat começa a festa, e os pedidos dos amigos tocam antes da playlist dele */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FestaRemotaTest {
    private var estado = Bundle()
    private fun run(ms: Long) { var l = ms; while (l > 0) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(15); l -= 100 } }
    private fun espera(oQue: String, cond: () -> Boolean) { repeat(80) { if (cond()) return; run(100) }; assertTrue(oQue, cond()) }

    @Test fun pedidosNaFrenteDaPlaylist() {
        val porta = Messenger(Robolectric.buildService(RemoteService::class.java).create().get().onBind(null))
        val eu = Messenger(object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(m: Message) { if (m.what == RemoteService.ESTADO) estado = m.data }
        })
        porta.send(Message.obtain(null, RemoteService.OLA).apply { replyTo = eu })
        fun cmd(acao: String, f: Bundle.() -> Unit = {}) = porta.send(Message.obtain(null, RemoteService.CMD).apply { data = Bundle().apply { putString("acao", acao); f() } })
        fun toca(vararg ids: String) = cmd("tocar") { putStringArrayList("ids", arrayListOf(*ids)) }
        fun pedido(id: String, quem: String) = Hub.enqueueIn(Party.group, Hub.Item("youtube", id, id, durMs = 200_000, by = quem))
        fun fila() = Hub.queue.map { it.url }

        cmd("festa") { putBoolean("on", false) }
        espera("não encerrou") { estado.containsKey("festa") && !estado.getBoolean("festa") }
        cmd("festa") { putBoolean("on", true) }
        espera("não começou") { estado.getBoolean("festa") }

        toca("p1", "p2", "p3"); espera("playlist") { Hub.current?.url == "p1" && fila() == listOf("p2", "p3") }
        pedido("ana", "Ana"); pedido("leo", "Léo")
        espera("pedidos na frente, na ordem: ${fila()}") { fila() == listOf("ana", "leo", "p2", "p3") }
        espera("conta os pedidos") { estado.getInt("pedidos") == 2 }
        cmd("poe") { putStringArrayList("ids", arrayListOf("p4")) }
        espera("playlist continua no fim") { fila() == listOf("ana", "leo", "p2", "p3", "p4") }
        cmd("prox"); espera("o próximo é o pedido") { Hub.current?.url == "ana" && fila().first() == "leo" }
        // trocou de playlist: o pedido que falta não se perde
        toca("n1", "n2"); espera("pedido ficou: ${fila()}") { Hub.current?.url == "n1" && fila() == listOf("leo", "n2") }
        // sem festa, volta ao normal: limpa tudo
        cmd("festa") { putBoolean("on", false) }; run(300)
        toca("z1", "z2"); espera("sem festa limpa tudo: ${fila()}") { Hub.current?.url == "z1" && fila() == listOf("z2") }
        espera("estado final") { estado.getInt("pedidos") == 0 && !estado.getBoolean("festa") && estado.getString("id") == "z1" }
    }
}
