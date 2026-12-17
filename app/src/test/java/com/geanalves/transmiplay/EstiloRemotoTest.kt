package com.geanalves.transmiplay

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** o SB Painel pergunta e troca o estilo da festa pela porta do RemoteService */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EstiloRemotoTest {
    @Test fun perguntaETroca() {
        val porta = Messenger(Robolectric.buildService(RemoteService::class.java).create().get().onBind(null))
        val respostas = ArrayList<Bundle>()
        val eu = Messenger(object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(m: Message) { if (m.what == RemoteService.ESTILOS) respostas += m.data }
        })
        fun pede(estilo: String?): Bundle {
            porta.send(Message.obtain(null, RemoteService.ESTILO).apply {
                replyTo = eu; data = Bundle().apply { if (estilo != null) putString("estilo", estilo) }
            })
            shadowOf(Looper.getMainLooper()).idle()
            return respostas.last()
        }
        val r = pede(null)
        assertEquals("balada", r.getString("estilo"))
        assertEquals(Party.STYLES.size, r.getStringArrayList("chaves")!!.size)
        assertEquals(Party.STYLES.size, r.getStringArrayList("nomes")!!.size)
        assertEquals("samba", pede("samba").getString("estilo"))
        assertEquals("samba", Party.style)
        assertEquals("samba", pede("naoexiste").getString("estilo"))   // estilo que não existe é ignorado
    }
}
