package com.geanalves.transmiplay

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Modo festa: os amigos abrem uma página no celular deles (mesmo Wi-Fi, pelo QR code)
 * e põem links ou músicas do próprio celular na fila.
 */
object Party {
    private const val MAX_UPLOAD = 150L * 1024 * 1024
    private fun prefs() = Hub.app.getSharedPreferences("transmiplay", Context.MODE_PRIVATE)

    // ---- mais procuradas: conta o que os convidados pesquisam (fica salvo no celular)
    private val buscas: LinkedHashMap<String, Int> by lazy {
        val m = LinkedHashMap<String, Int>()
        try { val o = JSONObject(prefs().getString("festa_buscas", "{}") ?: "{}"); o.keys().forEach { m[it] = o.optInt(it) } } catch (_: Exception) {}
        m
    }
    private val SUGESTOES_PADRAO = listOf("Piseiro", "Sertanejo", "Funk", "Pagode", "Forró", "Henrique e Juliano", "Ana Castela", "Zé Neto e Cristiano", "Gusttavo Lima", "Matheus e Kauan")
    private fun contaBusca(q: String) {
        val t = q.trim().replace(Regex("\\s+"), " ")
        if (t.length < 3 || t.startsWith("http")) return
        synchronized(buscas) {
            val k = buscas.keys.firstOrNull { it.equals(t, true) } ?: t.replaceFirstChar { it.uppercase() }
            buscas[k] = (buscas[k] ?: 0) + 1
            if (buscas.size > 200) buscas.entries.sortedBy { it.value }.take(50).forEach { buscas.remove(it.key) }
            prefs().edit().putString("festa_buscas", JSONObject(buscas as Map<*, *>).toString()).apply()
        }
    }
    private fun maisProcuradas(): List<String> {
        val top = synchronized(buscas) { buscas.entries.sortedByDescending { it.value }.map { it.key }.take(10) }
        return (top + SUGESTOES_PADRAO.filter { p -> top.none { it.equals(p, true) } }).take(10)
    }

    // festa ligada por padrão: o QR já aparece na tela inicial do BeatTV
    // ("party_on2": quem tinha encerrado a festa numa versão antiga volta com ela ligada)
    val on: Boolean get() = prefs().getBoolean("party_on2", true)

    /** grupo de TVs que recebe as músicas da festa */
    val group: String get() = prefs().getString("party_group", null)?.takeIf { it in Hub.groups } ?: Hub.active.group
    @Volatile var added = 0; private set

    /** estilos da tela de festa na TV: chave, nome, descrição (quem escolhe é o dono, no SB Painel, pelo RemoteService) */
    val STYLES = listOf(
        Triple("balada", "🪩 Balada neon", "Neon rosa e azul piscando, chão quadriculado andando e o QR brilhando"),
        Triple("rodeio", "🤠 Sertanejo / rodeio", "Madeira, chapéu e varal de lampadinhas piscando"),
        Triple("verao", "🌴 Praia / verão", "Pôr do sol, mar mexendo e coqueiros balançando"),
        Triple("palco", "🎤 Palco de show", "Holofotes balançando, confete caindo e o QR no telão"),
        Triple("disco", "🕺 Disco anos 80", "Globo espelhado, pista colorida piscando e letra retrô"),
        Triple("funk", "🔊 Baile funk", "Grafite colorido e caixas de som pulsando no grave"),
        Triple("arraia", "🔥 Arraiá", "Bandeirinhas balançando, estrelas e fogueira acesa"),
        Triple("samba", "🥁 Pagode / samba", "Verde e dourado, folhas e instrumentos no ritmo"),
        Triple("niver", "🎂 Aniversário", "Claro e alegre, com balões subindo"),
        Triple("rave", "🎧 Rave eletrônica", "Equalizador gigante, anéis de luz e flash"),
        Triple("luzes", "Show de luzes", "Palco escuro, luzes coloridas e confete"),
        Triple("neon", "Neon roxo", "Laser roxo e ciano, bordas brilhando"),
        Triple("laser", "Laser verde", "Estilo balada eletrônica, painel de DJ"),
        Triple("claro", "Claro", "Branco e azul, igual ao app"),
    )
    val style: String get() = prefs().getString("party_style", "balada") ?: "balada"
    fun setStyle(s: String) {
        if (STYLES.none { it.first == s }) return
        prefs().edit().putString("party_style", s).apply()
        Thread { try { pushToTvs() } catch (_: Exception) {} }.start()
        Hub.notifyUi()
    }

    fun setOn(v: Boolean) {
        prefs().edit().putBoolean("party_on2", v).putString("party_group", Hub.active.group).apply()
        if (!v) dir().listFiles()?.forEach { f -> if (Hub.allSessions().none { it.current?.url?.endsWith(f.name) == true }) f.delete() }
        Hub.notifyUi()
    }

    // ---------------------------------------------------------------- Wi-Fi da festa (um por rede)

    /** rede em que o celular está agora, pelo começo do IP (ex.: "192.168.0") */
    fun netKey(): String? = Hub.localIp()?.substringBeforeLast('.')

    private fun wifiNets(): JSONObject = try { JSONObject(prefs().getString("wifi_nets", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }

    /** nome e senha salvos pra rede de agora (null = rede desconhecida: a TV não mostra QR de Wi-Fi) */
    fun wifiHere(): JSONObject? = netKey()?.let { wifiNets().optJSONObject(it) }

    fun savedWifis(): List<Pair<String, String>> = wifiNets().let { j -> j.keys().asSequence().map { it to j.optJSONObject(it)!!.optString("ssid") }.toList() }

    fun saveWifi(ssid: String, pass: String) {
        val k = netKey() ?: return
        val all = wifiNets()
        if (ssid.isBlank()) all.remove(k) else all.put(k, JSONObject().put("ssid", ssid.take(64)).put("pass", pass.take(64)))
        prefs().edit().putString("wifi_nets", all.toString()).apply()
        Thread { try { pushToTvs() } catch (_: Exception) {} }.start()
    }

    private fun wifiQr(w: JSONObject?): String {
        val ssid = w?.optString("ssid").orEmpty()
        if (ssid.isBlank()) return ""
        val pass = w?.optString("pass").orEmpty()
        fun esc(v: String) = v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:").replace("\"", "\\\"")
        return if (pass.isEmpty()) "WIFI:T:nopass;S:${esc(ssid)};;" else "WIFI:T:WPA;S:${esc(ssid)};P:${esc(pass)};;"
    }

    fun url(): String? = Hub.localIp()?.let { "http://$it:${Proto.HTTP_PORT}/festa" }

    // ---------------------------------------------------------------- ajustes da festa

    /** DJ automático: quando a fila acaba, escolhe a próxima sozinho */
    var autoDj: Boolean
        get() = prefs().getBoolean("party_auto", true)
        set(v) { prefs().edit().putBoolean("party_auto", v).apply(); Hub.notifyUi() }
    /** quantas músicas cada pessoa pode ter na fila ao mesmo tempo */
    var limit: Int
        get() = prefs().getInt("party_limit", 3)
        set(v) { prefs().edit().putInt("party_limit", v.coerceIn(1, 20)).apply(); Hub.notifyUi() }
    /** limite de músicas por pessoa ligado? (desligado = cada um põe quantas quiser) */
    var limitOn: Boolean
        get() = prefs().getBoolean("party_limit_on", true)
        set(v) { prefs().edit().putBoolean("party_limit_on", v).apply(); Hub.notifyUi() }
    /** ADMINISTRADOR: senha ligada? (desligada = ninguém vira administrador pela página da festa) */
    var adminOn: Boolean
        get() = prefs().getBoolean("party_admin_on", true)
        set(v) { prefs().edit().putBoolean("party_admin_on", v).apply(); Hub.notifyUi() }
    /** a senha certa? (só vale com o administrador ligado) */
    fun senhaOk(p: String?) = adminOn && p != null && p.isNotEmpty() && p == pin
    /** o dono escolhe a própria senha (4 a 8 números) */
    fun setPin(p: String): Boolean {
        val n = p.trim(); if (!n.matches(Regex("\\d{4,8}"))) return false
        prefs().edit().putString("party_pin", n).apply(); Hub.notifyUi(); return true
    }
    /** senha do administrador da festa (pular, tirar, subir música pela página) */
    val pin: String get() = prefs().getString("party_pin", null) ?: (1000 + java.util.Random().nextInt(9000)).toString().also {
        prefs().edit().putString("party_pin", it).apply()
    }
    fun newPin() { prefs().edit().putString("party_pin", (1000 + java.util.Random().nextInt(9000)).toString()).apply(); Hub.notifyUi() }

    // ---------------------------------------------------------------- quem pediu, repetidas e ranking

    private val who = java.util.WeakHashMap<Hub.Item, String>()          // quem mandou cada música (nome ou celular)
    private val played = LinkedHashMap<String, Long>()                     // música -> quando tocou
    private val people = LinkedHashMap<String, Int>()                      // nome -> quantas pediu (na festa de hoje)
    private val bestLiked = LinkedHashMap<String, Int>()                   // música -> mais curtidas que teve
    /** as músicas mais pedidas da festa (página da festa: "Top músicas") */
    private class Pedida(val item: Hub.Item, var vezes: Int)
    private val pedidas = LinkedHashMap<String, Pedida>()
    private const val REPEAT_MS = 45 * 60_000L

    private fun keyOf(it: Hub.Item) = if (it.kind == "youtube") "yt:${it.url}" else it.url

    fun notePlayed(item: Hub.Item) = synchronized(played) {
        played[keyOf(item)] = System.currentTimeMillis()
        if (played.size > 200) played.remove(played.keys.first())
    }

    /** confere se pode pôr na fila: limite por pessoa e sem música repetida (null = pode) */
    private fun guard(item: Hub.Item, id: String, admin: Boolean): String? {
        val s = Hub.sessionFor(group)
        val k = keyOf(item)
        if (s.current?.let { keyOf(it) } == k) return "Essa está tocando agora! 🎶"
        if (s.queue.any { keyOf(it) == k }) return "Essa já está na fila 😉"
        if (admin) return null
        val last = synchronized(played) { played[k] }
        if (last != null && System.currentTimeMillis() - last < REPEAT_MS) return "Essa tocou agora há pouco. Escolhe outra!"
        val mine = s.queue.count { q -> synchronized(who) { who[q] } == id }
        if (limitOn && mine >= limit) return "Você já tem $mine música${if (mine == 1) "" else "s"} na fila. Espera uma tocar pra pedir outra!"
        return null
    }

    private fun idOf(by: String?, ip: String) = by?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "ip:$ip"

    /** põe o pedido na fila (depois de conferir), guarda quem pediu e conta no ranking */
    private fun addRequest(item: Hub.Item, by: String?, ip: String, admin: Boolean): String? {
        guard(item, idOf(by, ip), admin)?.let { return it }
        synchronized(who) { who[item] = idOf(by, ip) }
        if (by != null) synchronized(people) { people[by] = (people[by] ?: 0) + 1 }
        synchronized(pedidas) {
            val k = keyOf(item)
            pedidas[k]?.let { it.vezes++ } ?: run { pedidas[k] = Pedida(item, 1) }
            if (pedidas.size > 300) pedidas.remove(pedidas.entries.minByOrNull { it.value.vezes }!!.key)
        }
        Hub.enqueueIn(group, item)
        justAdded(item)
        return null
    }

    // ---------------------------------------------------------------- DJ automático

    @Volatile private var autoBusy = false
    @Volatile private var autoFor = -1
    @Volatile private var autoRetryAt = 0L
    /** se não achar nada parecido: procura dessas (e se nem isso der, repete uma das mais tocadas) */
    private val AUTO_FALLBACK = listOf("sertanejo mais tocadas", "funk mais tocadas", "pagode mais tocados", "forró mais tocados", "piseiro mais tocados")

    /** a fila vai acabar: escolhe uma música parecida ou das mais tocadas.
     *  force = a música já acabou e não tem nada na fila: tenta de novo na hora */
    fun autoNext(cur: Hub.Item, force: Boolean = false) {
        if (autoBusy) return
        if (!force && (autoFor == cur.qid || System.currentTimeMillis() < autoRetryAt)) return
        autoBusy = true; autoFor = cur.qid
        Thread {
            try {
                val s = Hub.sessionFor(group)
                val skip = HashSet<String>().apply {
                    synchronized(played) { played.filterValues { System.currentTimeMillis() - it < REPEAT_MS }.keys.forEach { add(it) } }
                    s.queue.forEach { add(keyOf(it)) }; add(keyOf(cur))
                }
                var pick: Hub.Item? = null
                // metade das vezes: das mais tocadas da casa
                val top = Library.mostPlayed(60).map { it.song }.filter { it.kind == "youtube" && "yt:${it.url}" !in skip }
                if (top.size >= 5 && Math.random() < 0.5) pick = top.take(15).random().toItem()
                // senão: parecida com a que está tocando (mesmo cantor)
                if (pick == null) {
                    val artist = DjIa.speakable(cur.title).substringBefore(" - ").substringBefore(" | ").trim()
                        .split(' ').take(4).joinToString(" ")
                    val found = try { MusicAi.search("$artist música", 10) } catch (_: Exception) { emptyList() }
                    found.filter { "yt:${it.id}" !in skip && !it.title.equals(cur.title, true) }.take(5).randomOrNull()?.let {
                        pick = Hub.Item("youtube", it.id, it.title.take(80), durMs = it.durMs, thumb = MusicAi.cover(it.id), by = Hub.AUTO_DJ)
                    }
                }
                if (pick == null && top.isNotEmpty()) pick = top.random().toItem()
                // nada parecido nem histórico: pega uma das mais tocadas do Brasil
                if (pick == null) for (q in AUTO_FALLBACK.shuffled()) {
                    val f = try { MusicAi.search(q, 10) } catch (_: Exception) { emptyList() }
                    f.filter { "yt:${it.id}" !in skip && it.durMs in 60_000..600_000 }.randomOrNull()?.let {
                        pick = Hub.Item("youtube", it.id, it.title.take(80), durMs = it.durMs, thumb = MusicAi.cover(it.id), by = Hub.AUTO_DJ)
                    }
                    if (pick != null) break
                }
                // último recurso: repete uma das que já tocaram aqui
                if (pick == null) pick = Library.mostPlayed(60).map { it.song }.filter { it.kind == "youtube" && it.url != cur.url }.randomOrNull()?.toItem()
                val p = pick
                if (p == null) { autoFor = -1; autoRetryAt = System.currentTimeMillis() + 15_000 } // sem internet: tenta de novo daqui a pouco
                else {
                    val item = if (p.auto) p else p.copy(by = Hub.AUTO_DJ)
                    if (Hub.sessionFor(group).queue.isEmpty()) Hub.enqueueIn(group, item)
                }
            } catch (_: Exception) {
                autoFor = -1; autoRetryAt = System.currentTimeMillis() + 15_000
            } finally { autoBusy = false }
        }.start()
    }

    // ---------------------------------------------------------------- ranking da festa (aparece na TV)

    private fun rankJson(): JSONObject {
        val ppl = synchronized(people) { people.entries.sortedByDescending { it.value }.take(3) }
        val songs = synchronized(bestLiked) { bestLiked.entries.filter { it.value > 0 }.sortedByDescending { it.value }.take(3) }
        return JSONObject()
            .put("people", JSONArray().apply { ppl.forEach { put(JSONObject().put("n", it.key).put("c", it.value)) } })
            .put("songs", JSONArray().apply { songs.forEach { put(JSONObject().put("t", it.key).put("l", it.value)) } })
    }

    private fun dir() = File(Hub.app.cacheDir, "festa").apply { mkdirs() }

    fun fileUri(name: String): Uri? {
        val n = java.net.URLDecoder.decode(name, "UTF-8")
        if (n.contains('/') || n.startsWith(".")) return null
        val f = File(dir(), n)
        return if (f.exists()) Uri.fromFile(f) else null
    }

    fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "m4a", "aac" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "jpg" -> "image/jpeg"
        else -> "audio/mpeg"
    }

    private fun param(q: String, name: String): String? =
        q.split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.let { java.net.URLDecoder.decode(it, "UTF-8") }

    private fun send(out: OutputStream, status: String, mime: String, body: ByteArray) {
        out.write(("HTTP/1.1 $status\r\nContent-Type: $mime\r\nContent-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
        out.write(body); out.flush()
    }

    private fun json(out: OutputStream, j: JSONObject, status: String = "200 OK") =
        send(out, status, "application/json; charset=utf-8", j.toString().toByteArray())

    fun handle(out: OutputStream, method: String, path: String, query: String, inp: InputStream, bodyLen: Long, ip: String = "") {
        if (path == "/festa" || path == "/festa/") {
            val html = Hub.app.assets.open("festa.html").use { it.readBytes() }
            send(out, "200 OK", "text/html; charset=utf-8", html)
            return
        }
        // a fonte do SoundBeat (Space Grotesk) pra página da festa
        if (path.startsWith("/festa/fonte/")) {
            val nome = path.substringAfterLast('/')
            if (nome in setOf("SpaceGrotesk-Regular.ttf", "SpaceGrotesk-Medium.ttf", "SpaceGrotesk-Bold.ttf")) {
                val f = Hub.app.assets.open("fonts/$nome").use { it.readBytes() }
                send(out, "200 OK", "font/ttf", f)
            } else send(out, "404 Not Found", "text/plain", ByteArray(0))
            return
        }
        if (!on) { json(out, JSONObject().put("on", false).put("erro", "O modo festa está desligado no celular."), "403 Forbidden"); return }
        when (path) {
            "/festa/estado" -> {
                val s = Hub.sessionFor(group)
                val me = param(query, "v") ?: ""
                val q = JSONArray()
                s.queue.forEach {
                    q.put(JSONObject().put("title", it.title).put("by", it.by ?: "").put("thumb", thumbOf(it))
                        .put("q", it.qid).put("likes", it.likes).put("liked", me.isNotEmpty() && me in it.voters).put("auto", it.auto))
                }
                json(out, JSONObject().put("on", true).put("group", group).put("host", Hub.deviceName()).put("limit", if (limitOn) limit else 0).put("noOwner", !adminOn).put("locked", Hub.tvLock)
                    .put("now", s.current?.let { JSONObject().put("title", it.title).put("by", it.by ?: "").put("playing", s.playing).put("thumb", thumbOf(it))
                        .put("pos", s.position()).put("dur", it.durMs) })
                    .put("queue", q))
            }
            "/festa/top" -> {
                // top músicas pedidas e ranking de quem mais pediu
                val ms = synchronized(pedidas) { pedidas.values.sortedByDescending { it.vezes }.take(20).map { it.item to it.vezes } }
                val ps = synchronized(people) { people.entries.sortedByDescending { it.value }.take(20).map { it.key to it.value } }
                json(out, JSONObject().put("ok", true)
                    .put("musicas", JSONArray().apply { ms.forEach { (it, c) -> put(JSONObject().put("title", it.title).put("thumb", thumbOf(it)).put("c", c)
                        .put("yt", if (it.kind == "youtube") it.url else "")) } })
                    .put("pessoas", JSONArray().apply { ps.forEach { (n, c) -> put(JSONObject().put("n", n).put("c", c)) } }))
            }
            "/festa/sugestoes" -> {
                if (method == "POST") param(readBody(inp, bodyLen.coerceAtMost(1024)), "q")?.take(60)?.let { contaBusca(it) }
                json(out, JSONObject().put("ok", true).put("top", JSONArray(maisProcuradas())))
            }
            "/festa/link" -> {
                if (method != "POST") { json(out, JSONObject().put("erro", "use POST"), "405 Method Not Allowed"); return }
                val body = readBody(inp, bodyLen.coerceAtMost(8192))
                val url = param(body, "u")?.trim() ?: ""
                val by = param(body, "n")?.trim()?.take(30)?.ifBlank { null }
                if (!url.startsWith("http")) { json(out, JSONObject().put("erro", "Cole um link que comece com http"), "400 Bad Request"); return }
                val yt = Hub.youtubeId(url)
                val item = if (yt != null) Hub.Item("youtube", yt, Hub.youtubeTitle(yt) ?: "YouTube", by = by, thumb = MusicAi.cover(yt))
                else Hub.Item("media", url, Uri.parse(url).lastPathSegment?.take(60) ?: url, by = by,
                    mime = if (url.substringBefore('?').endsWith(".m3u8")) "m3u8" else null)
                addRequest(item, by, ip, senhaOk(param(body, "pin")))?.let { e -> json(out, JSONObject().put("erro", e), "409 Conflict"); return }
                json(out, JSONObject().put("ok", true).put("title", item.title))
            }
            "/festa/ia" -> {
                if (method != "POST") { json(out, JSONObject().put("erro", "use POST"), "405 Method Not Allowed"); return }
                val body = readBody(inp, bodyLen.coerceAtMost(16384))
                val mais = param(body, "mais")?.trim()
                val pedido = param(body, "q")?.trim()?.take(120) ?: ""
                val by = param(body, "n")?.trim()?.take(30)?.ifBlank { null }
                val id = param(body, "id")?.trim() ?: ""
                if (id.isNotEmpty()) {
                    // a pessoa escolheu uma da lista
                    val f = MusicAi.byId(id)
                    if (f == null) { json(out, JSONObject().put("erro", "Essa sumiu da lista. Pesquisa de novo."), "404 Not Found"); return }
                    val item = MusicAi.toItem(f, by)
                    addRequest(item, by, ip, senhaOk(param(body, "pin")))?.let { e -> json(out, JSONObject().put("erro", e), "409 Conflict"); return }
                    json(out, JSONObject().put("ok", true).put("title", f.title).put("canal", f.channel))
                    return
                }
                if (pedido.isBlank() && mais.isNullOrBlank()) { json(out, JSONObject().put("erro", "Fala qual música você quer"), "400 Bad Request"); return }
                val page = try { MusicAi.festa(pedido, mais, senhaOk(param(body, "pin"))) } catch (_: Exception) { MusicAi.Page(emptyList(), null) }
                val list = page.list
                if (list.isEmpty()) { json(out, JSONObject().put("erro", "Não achei essa música. Tenta com o nome do cantor junto."), "404 Not Found"); return }
                val arr = org.json.JSONArray()
                list.forEach { f ->
                    arr.put(JSONObject().put("id", f.id).put("title", f.title).put("canal", f.channel)
                        .put("dur", MusicAi.minutes(f.durMs)).put("capa", MusicAi.cover(f.id))
                        .put("views", f.views).put("quando", f.ago))
                }
                json(out, JSONObject().put("ok", true).put("lista", arr).put("mais", page.next ?: ""))
            }
            "/festa/enviar" -> {
                if (method != "POST") { json(out, JSONObject().put("erro", "use POST"), "405 Method Not Allowed"); return }
                if (bodyLen <= 0 || bodyLen > MAX_UPLOAD) { json(out, JSONObject().put("erro", "Arquivo grande demais (máximo 150 MB)"), "413 Payload Too Large"); return }
                val orig = param(query, "nome") ?: "musica.mp3"
                val ext = orig.substringAfterLast('.', "mp3").lowercase().take(5)
                if (ext !in listOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "mp4", "m4v", "webm", "mkv", "mov")) {
                    json(out, JSONObject().put("erro", "Só músicas e vídeos (mp3, m4a, mp4...)"), "415 Unsupported Media Type"); return
                }
                val by = param(query, "por")?.trim()?.take(30)?.ifBlank { null }
                val admin = senhaOk(param(query, "pin"))
                val mine = Hub.sessionFor(group).queue.count { q -> synchronized(who) { who[q] } == idOf(by, ip) }
                if (!admin && limitOn && mine >= limit) {
                    json(out, JSONObject().put("erro", "Você já tem $mine músicas na fila. Espera uma tocar pra mandar outra!"), "409 Conflict"); return
                }
                val f = File(dir(), "f${System.currentTimeMillis()}.$ext")
                f.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    var left = bodyLen
                    while (left > 0) {
                        val n = inp.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n <= 0) break
                        o.write(buf, 0, n); left -= n
                    }
                    if (left > 0) { f.delete(); json(out, JSONObject().put("erro", "O envio parou no meio"), "400 Bad Request"); return }
                }
                val title = orig.substringBeforeLast('.').replace('_', ' ').take(60)
                val item = Hub.Item("media", "file://" + f.absolutePath, title, by = by)
                addRequest(item, by, ip, true)?.let { e -> f.delete(); json(out, JSONObject().put("erro", e), "409 Conflict"); return }
                json(out, JSONObject().put("ok", true).put("title", title))
            }
            "/festa/curtir" -> {
                if (method != "POST") { json(out, JSONObject().put("erro", "use POST"), "405 Method Not Allowed"); return }
                val body = readBody(inp, bodyLen.coerceAtMost(1024))
                val qid = param(body, "q")?.toIntOrNull() ?: -1
                val v = param(body, "v")?.take(40)?.ifBlank { null } ?: "ip:$ip"
                val item = Hub.sessionFor(group).queue.firstOrNull { it.qid == qid }
                if (item == null) { json(out, JSONObject().put("erro", "Essa já saiu da fila"), "404 Not Found"); return }
                val liked = if (v in item.voters) { item.voters.remove(v); false } else { item.voters.add(v); true }
                val quem = param(body, "n")?.trim()?.take(30)?.ifBlank { null }
                if (liked) { likeSeq++; lastLike = Triple(quem ?: "Alguém", item, System.currentTimeMillis()) }
                synchronized(bestLiked) { val k = DjIa.speakable(item.title); bestLiked[k] = maxOf(bestLiked[k] ?: 0, item.likes) }
                Hub.likeReorder(group)
                Thread { Thread.sleep(300); try { pushToTvs() } catch (_: Exception) {} }.start()
                json(out, JSONObject().put("ok", true).put("liked", liked).put("likes", item.likes))
            }
            "/festa/dono" -> {
                if (method != "POST") { json(out, JSONObject().put("erro", "use POST"), "405 Method Not Allowed"); return }
                val body = readBody(inp, bodyLen.coerceAtMost(1024))
                if (!senhaOk(param(body, "pin"))) { Thread.sleep(800); json(out, JSONObject().put("erro", "Senha errada"), "403 Forbidden"); return }
                val a = param(body, "a") ?: "check"
                when (a) {
                    "check" -> {}
                    "lock" -> Hub.setTvLock(true)
                    "unlock" -> Hub.setTvLock(false)
                    else -> Hub.partyAction(group, a, param(body, "q")?.toIntOrNull() ?: -1)
                }
                Thread { Thread.sleep(400); try { pushToTvs() } catch (_: Exception) {} }.start()
                json(out, JSONObject().put("ok", true))
            }
            else -> json(out, JSONObject().put("erro", "não achei"), "404 Not Found")
        }
        Hub.notifyUi()
    }

    private const val GUESS_MS = 210_000L // duração chutada quando ainda não se sabe (3:30)
    @Volatile private var sentOn = false
    /** último pedido (as TVs mostram a lista na hora, com ele destacado) */
    @Volatile private var lastItem: Hub.Item? = null
    @Volatile private var seq = 0
    // última curtida (a TV mostra a faixa "FULANO CURTIU")
    @Volatile private var likeSeq = 0
    @Volatile private var lastLike: Triple<String, Hub.Item, Long>? = null

    private fun justAdded(item: Hub.Item) {
        added++; seq++; lastItem = item
        // mostra logo nas TVs (sem esperar os 2 s)
        Thread { Thread.sleep(300); try { pushToTvs() } catch (_: Exception) {} }.start()
    }

    /** manda pras TVs da festa a fila com quem pediu e quando cada uma toca */
    /** capa da música (YouTube); vazio se não tiver */
    private fun thumbOf(it: Hub.Item): String =
        (it.thumb ?: if (it.kind == "youtube") "https://i.ytimg.com/vi/${it.url}/mqdefault.jpg" else "").replace("hqdefault", "mqdefault")

    fun pushToTvs() {
        if (!on) {
            if (sentOn) { sentOn = false; Hub.sendToAll(JSONObject().put("t", "party").put("on", false)) }
            return
        }
        sentOn = true
        val g = group
        val s = Hub.sessionFor(g)
        val cur = s.current
        var t = if (cur != null) {
            val d = cur.durMs.takeIf { it > 0 } ?: GUESS_MS
            (d - s.position()).coerceAtLeast(0)
        } else 0L
        val items = JSONArray()
        val last = lastItem
        var newIdx = -1
        var newIn = 0L
        s.queue.forEachIndexed { i, it ->
            if (it === last) { newIdx = i; newIn = t }
            if (i < 8) items.put(JSONObject().put("title", it.title).put("by", it.by ?: "").put("in", t)
                .put("thumb", thumbOf(it)).put("likes", it.likes))
            t += it.durMs.takeIf { d -> d > 0 } ?: GUESS_MS
        }
        val playingNew = last != null && cur === last
        val total = t
        val news = last?.let {
            JSONObject().put("seq", seq).put("title", it.title).put("by", it.by ?: "")
                .put("idx", newIdx).put("in", newIn).put("now", playingNew)
        }
        val like = lastLike?.takeIf { System.currentTimeMillis() - it.third < 20_000 }?.let { (quem, it, _) ->
            JSONObject().put("seq", likeSeq).put("by", quem).put("title", it.title)
                .put("idx", if (cur === it) -1 else s.queue.indexOf(it)).put("now", cur === it).put("likes", it.likes)
        }
        Hub.sendToGroup(g, JSONObject().put("t", "party").put("on", true).put("url", url() ?: "").put("new", news).put("style", style).put("like", like)
            .put("now", cur?.let { JSONObject().put("title", it.title).put("by", it.by ?: "").put("likes", it.likes)
                .put("pos", s.position()).put("dur", it.durMs).put("playing", s.playing) })
            .put("items", items).put("count", s.queue.size).put("left", total).put("rank", rankJson())
            // QR do Wi-Fi: o da rede em que o celular está agora (rede desconhecida = sem QR de Wi-Fi)
            .put("wifi", wifiHere().let { wifiQr(it) }).put("wifiName", wifiHere()?.optString("ssid").orEmpty())
            // nada tocando (e sem espelhar tela/caixinha): a TV mostra o QR grande no meio
            .put("idle", !Hub.live && (cur == null || (!s.playing && s.endedHandled))))
    }

    private fun readBody(inp: InputStream, len: Long): String {
        val b = ByteArray(len.toInt())
        var got = 0
        while (got < b.size) { val n = inp.read(b, got, b.size - got); if (n <= 0) break; got += n }
        return String(b, 0, got)
    }
}
