package com.geanalves.transmiplay

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Porta pro SoundBeat (app de música): ele manda as músicas e os comandos,
 * o BeatPlay toca nas TVs e devolve o que está tocando.
 * O SB Painel usa a mesma porta pra escolher o estilo da festa e os anúncios da TV.
 * Só apps assinados com a mesma chave conseguem usar, mais o SoundBeat com a chave nova dele (certificado conferido).
 */
class RemoteService : Service() {
    private val clients = CopyOnWriteArrayList<Messenger>()
    private val ui = Handler(Looper.getMainLooper())
    private val watcher: () -> Unit = { sendState() }
    private val tick = object : Runnable { override fun run() { sendState(); ui.postDelayed(this, 1000) } }

    private val inbox = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(m: Message) {
            // só aceita apps assinados com a mesma chave (o SoundBeat), não importa a ordem que foram instalados
            if (!confiavel(m.sendingUid)) return
            when (m.what) {
                OLA -> m.replyTo?.let { if (it !in clients) clients += it; sendState() }
                TCHAU -> m.replyTo?.let { clients.remove(it) }
                CMD -> comando(m.data ?: Bundle())
                ESTILO -> {   // com "estilo" troca; sem, só pergunta. Sempre responde com a lista e o que está valendo
                    m.data?.getString("estilo")?.let { Party.setStyle(it) }
                    m.replyTo?.let { mandaEstilos(it) }
                }
                ANUNCIO -> anuncio(Bundle(m.data ?: Bundle()), m.replyTo)
            }
        }
    })

    override fun onCreate() {
        super.onCreate()
        Hub.start(applicationContext)
        // mesmo jeito de quando abre o BeatPlay: fica "ligado" (notificação) pro Android não cortar a rede das TVs
        try { TransmitService.start(applicationContext) } catch (_: Exception) {}
        Hub.watchers += watcher
        ui.post(tick)
    }

    override fun onDestroy() {
        Hub.watchers -= watcher
        ui.removeCallbacks(tick)
        arquivos.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = inbox.binder

    private val confiaveis = HashSet<Int>()
    private fun confiavel(uid: Int): Boolean {
        if (uid < 0 || uid in confiaveis) return uid >= 0
        val ok = try {
            packageManager.checkSignatures(uid, android.os.Process.myUid()) == android.content.pm.PackageManager.SIGNATURE_MATCH || soundBeatChaveNova(uid)
        } catch (_: Exception) { false }
        if (ok) confiaveis += uid
        return ok
    }

    /** o SoundBeat passou a ter chave própria (dez/2026): aceita ele pelo nome do pacote + certificado conferido */
    @Suppress("DEPRECATION")
    private fun soundBeatChaveNova(uid: Int): Boolean {
        val pkgs = packageManager.getPackagesForUid(uid) ?: return false
        if (SOUNDBEAT !in pkgs) return false
        val certs = if (android.os.Build.VERSION.SDK_INT >= 28)
            packageManager.getPackageInfo(SOUNDBEAT, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        else packageManager.getPackageInfo(SOUNDBEAT, android.content.pm.PackageManager.GET_SIGNATURES).signatures
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return (certs ?: return false).any { c -> md.digest(c.toByteArray()).joinToString("") { "%02X".format(it) } in CERT_SOUNDBEAT }
    }

    private fun comando(b: Bundle) {
        when (b.getString("acao")) {
            "tocar" -> {
                val ids = b.getStringArrayList("ids") ?: return
                val tits = b.getStringArrayList("titulos") ?: arrayListOf()
                val durs = b.getLongArray("durs") ?: LongArray(0)
                val itens = ids.mapIndexed { i, id ->
                    Hub.Item("youtube", id, tits.getOrNull(i) ?: "YouTube", durMs = durs.getOrNull(i) ?: 0L,
                        thumb = "https://i.ytimg.com/vi/$id/hqdefault.jpg", by = Hub.SOUNDBEAT)
                }
                if (itens.isEmpty()) return
                Hub.limpaFundo()
                Hub.playItem(itens[0])
                itens.drop(1).forEach { Hub.enqueue(it) }
            }
            "poe" -> {   // só acrescenta na fila, sem mexer no que está tocando
                val ids = b.getStringArrayList("ids") ?: return
                val tits = b.getStringArrayList("titulos") ?: arrayListOf()
                val durs = b.getLongArray("durs") ?: LongArray(0)
                val itens = ids.mapIndexed { i, id ->
                    Hub.Item("youtube", id, tits.getOrNull(i) ?: "YouTube", durMs = durs.getOrNull(i) ?: 0L,
                        thumb = "https://i.ytimg.com/vi/$id/hqdefault.jpg", by = Hub.SOUNDBEAT)
                }
                if (b.getBoolean("frente")) itens.reversed().forEach { Hub.enqueueFront(it) } else itens.forEach { Hub.enqueue(it) }
            }
            "pausa" -> if (Hub.playing) Hub.togglePlay()
            "continua" -> if (!Hub.playing) Hub.togglePlay()
            "prox" -> Hub.next()
            "ant" -> Hub.prev()
            "ir" -> Hub.seek(b.getLong("ms"))
            "parar" -> { Hub.clearQueue(); Hub.stopAll() }
            "vol" -> Hub.volAll(b.getInt("delta"))
            // começa ou encerra o modo festa (QR code na TV)
            "festa" -> {
                Party.setOn(b.getBoolean("on"))
                Thread { try { Party.pushToTvs() } catch (_: Exception) {} }.start()
            }
        }
        ui.postDelayed({ sendState() }, 300)
    }

    /** "poe" (imagem em "img"), "liga" (id + ativo), "tira" (id) ou nada = só pergunta. Sempre responde com a lista */
    private fun anuncio(b: Bundle, volta: Messenger?) = arquivos.execute {
        val id = b.getString("id") ?: ""
        var ok = true
        when (b.getString("acao")) {
            "poe" -> @Suppress("DEPRECATION") b.getParcelable<ParcelFileDescriptor>("img").let { pfd ->
                ok = pfd != null && try { ParcelFileDescriptor.AutoCloseInputStream(pfd).use { Anuncios.poe(it) } } catch (_: Exception) { false }
            }
            "liga" -> Anuncios.liga(id, b.getBoolean("ativo"))
            "tira" -> Anuncios.tira(id)
        }
        if (volta == null) return@execute
        val l = Anuncios.lista()
        val imgs = ArrayList<ParcelFileDescriptor>()
        try {
            l.forEach { a -> imgs += ParcelFileDescriptor.open(Anuncios.arquivo(a.id), ParcelFileDescriptor.MODE_READ_ONLY) }
            volta.send(Message.obtain(null, ANUNCIOS).apply { data = Bundle().apply {
                putBoolean("ok", ok)
                putStringArrayList("ids", ArrayList(l.map { it.id }))
                putBooleanArray("ativos", BooleanArray(l.size) { l[it].ativo })
                putParcelableArrayList("imgs", imgs)
            } })
        } catch (_: Exception) {} finally { imgs.forEach { try { it.close() } catch (_: Exception) {} } }
    }
    private val arquivos = java.util.concurrent.Executors.newSingleThreadExecutor()

    private fun mandaEstilos(para: Messenger) {
        val d = Bundle().apply {
            putString("estilo", Party.style)
            putStringArrayList("chaves", ArrayList(Party.STYLES.map { it.first }))
            putStringArrayList("nomes", ArrayList(Party.STYLES.map { it.second }))
            putStringArrayList("descricoes", ArrayList(Party.STYLES.map { it.third }))
        }
        try { para.send(Message.obtain(null, ESTILOS).apply { data = d }) } catch (_: RemoteException) {}
    }

    private fun sendState() {
        if (clients.isEmpty()) return
        val c = Hub.current
        val d = Bundle().apply {
            putString("id", if (c?.kind == "youtube") c.url else "")
            putString("titulo", c?.title ?: "")
            putLong("pos", if (c != null) Hub.position() else 0L)
            putLong("dur", c?.durMs ?: 0L)
            putBoolean("tocando", Hub.playing)
            putStringArrayList("tvs", ArrayList(Hub.groupTvs().filter { it.enabled }.map { it.name }))
            putBoolean("festa", Party.on)
            putString("festaUrl", if (Party.on) Party.url() ?: "" else "")
            putInt("pedidos", Hub.pedidos)
            putStringArrayList("fila", ArrayList(Hub.queue.map { if (it.kind == "youtube") it.url else "" }))
        }
        for (cl in clients) {
            try { cl.send(Message.obtain(null, ESTADO).apply { data = d }) } catch (_: RemoteException) { clients.remove(cl) }
        }
    }

    companion object { const val OLA = 1; const val TCHAU = 2; const val CMD = 3; const val ESTILO = 4; const val ANUNCIO = 5; const val ESTADO = 10; const val ESTILOS = 11; const val ANUNCIOS = 12 }
    private val SOUNDBEAT = "com.geanalves.soundbeat"
    /** SHA-256 do certificado da chave nova do SoundBeat (sai no log da compilação dele) */
    private val CERT_SOUNDBEAT = setOf("F69B258CB9F8062DBA910DE813338B7C08CDF787AC448B969841EB58D406CCA8")
}
