package com.geanalves.transmiplay

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Anúncios que o dono manda pela internet (SB Painel → Firebase → todos os BeatPlay).
 * Cada aparelho se registra sozinho com um número sorteado (sem nome, e-mail nem telefone) e recebe:
 * os anúncios gerais (config/anuncios), menos os que o dono desmarcou pra ele ("fora"), e os que escolheu pra ele (clientes/{id}).
 * Sem internet continua passando os últimos que baixou.
 */
object Nuvem {
    /** nos testes aponta pro banco de mentira */
    @Volatile var servidor = "https://firestore.googleapis.com"
    @Volatile var projeto = BuildConfig.FIREBASE_PROJECT_ID
    val ligado: Boolean get() = projeto.isNotBlank()

    private const val CADA_MS = 5 * 60_000L
    private const val SINAL_MS = 10 * 60_000L
    private fun prefs() = Hub.app.getSharedPreferences("transmiplay", Context.MODE_PRIVATE)
    private val docs get() = "projects/$projeto/databases/(default)/documents"

    /** número deste aparelho, sorteado uma vez só */
    private val tranca = Any()   // separada da internet: a tela lê o código sem esperar
    val id: String get() = synchronized(tranca) { prefs().getString("cliente_id", null)
        ?: java.util.UUID.randomUUID().toString().replace("-", "").also { prefs().edit().putString("cliente_id", it).apply() } }
    /** o pedacinho que o cliente fala pro dono achar ele no painel: "A1B-2C3" */
    val codigo: String get() = id.take(6).uppercase().let { it.take(3) + "-" + it.drop(3) }

    private fun pasta() = File(Hub.app.filesDir, "anuncios_nuvem").apply { mkdirs() }
    private fun valido(id: String) = id.isNotEmpty() && id.length <= 64 && id.all { it.isLetterOrDigit() }
    fun arquivo(id: String): File? = if (!valido(id)) null else File(pasta(), "$id.jpg").takeIf { it.isFile }
    /** os que estão valendo agora e já foram baixados */
    fun ativos(): List<String> = guardados("anuncios_nuvem")
    /** os pequenos, do canto do vídeo. null = o dono não pôs nenhum: o canto usa os da tela cheia */
    fun cantos(): List<String>? = if (prefs().getString("cantos_nuvem", null) == null) null else guardados("cantos_nuvem")
    private fun guardados(chave: String): List<String> = try {
        val a = JSONArray(prefs().getString(chave, "[]"))
        (0 until a.length()).map { a.getString(it) }.filter { arquivo(it) != null }
    } catch (_: Exception) { emptyList() }

    /** link do vídeo do SoundMusic (config/divulga com "video" ligado). Vazio = desligado */
    fun promoLink(): String = prefs().getString("promo_link", "") ?: ""
    /** o anúncio de baixar o app (feito no painel): também vai na tela da festa da TV */
    fun divulgaId(): String = (prefs().getString("divulga_id", "") ?: "").takeIf { arquivo(it) != null } ?: ""
    private var divulgaNovo = ""

    @Volatile private var rodando = false
    @Synchronized fun liga() {
        if (!ligado || rodando) return
        rodando = true
        thread(name = "nuvem", isDaemon = true) {
            while (true) {
                val ok = try { sincroniza() } catch (_: Exception) { false }
                try { Thread.sleep(if (ok) CADA_MS else 60_000L) } catch (_: InterruptedException) { break }
            }
        }
    }

    private var ultimoSinal = 0L
    /** falso = não deu (sem internet): fica com os que já tem */
    fun sincroniza(): Boolean {
        if (!ligado) return false
        val (codC, cliente) = req("GET", "/v1/$docs/clientes/$id", null)
        when (codC) {
            404 -> if (sinal(true)) ultimoSinal = Hub.now() else return false
            200 -> if (ultimoSinal == 0L || Hub.now() - ultimoSinal > SINAL_MS) { if (sinal(false)) ultimoSinal = Hub.now() }
            else -> return false
        }
        // o vídeo do SoundMusic: o dono liga no painel e escolhe o link do QR
        val (codD, div) = req("GET", "/v1/$docs/config/divulga", null)
        if (codD == 200 || codD == 404) {
            val f = div.optJSONObject("fields")
            val liga = f?.optJSONObject("video")?.optBoolean("booleanValue") == true
            val link = if (liga) f?.optJSONObject("link")?.optString("stringValue").orEmpty() else ""
            if (link != promoLink()) { prefs().edit().putString("promo_link", link).apply(); Hub.sendToAll(Anuncios.msgLista()) }
            divulgaNovo = f?.optJSONObject("anuncio")?.optString("stringValue").orEmpty().takeIf { valido(it) } ?: ""
        }
        val (codG, gerais) = req("GET", "/v1/$docs/config/anuncios", null)
        if (codG != 200 && codG != 404) return false
        // parado pelo dono (em todos ou só aqui) ou desmarcado pra este cliente: não passa
        val nao = (textos(cliente, "parados") + textos(gerais, "parados")).toSet()
        val fora = textos(cliente, "fora").toSet()
        fun valendo(meus: String, deTodos: String) =
            (textos(cliente, meus) + textos(gerais, deTodos).filter { it !in fora }).distinct().filter { it !in nao && valido(it) }
        val ids = valendo("anuncios", "gerais")
        val idsCanto = valendo("cantos", "cantos")
        // o dono usa anúncios de canto? então o canto só mostra esses, mesmo que nenhum seja pra cá
        val temCanto = listOf(cliente to "cantos", gerais to "cantos", gerais to "algunsCantos").any { (d, c) -> textos(d, c).isNotEmpty() }
        val todos = (ids + idsCanto + listOf(divulgaNovo).filter { it.isNotEmpty() }).distinct()
        var tudo = true
        for (a in todos) if (arquivo(a) == null && !baixa(a)) tudo = false
        if (divulgaNovo != (prefs().getString("divulga_id", "") ?: "")) { prefs().edit().putString("divulga_id", divulgaNovo).apply(); Hub.sendToAll(Anuncios.msgLista()) }
        val novos = ids.filter { arquivo(it) != null }
        val novosCanto = if (temCanto) idsCanto.filter { arquivo(it) != null } else null
        if (novos != ativos() || novosCanto != cantos() || prefs().getString("anuncios_nuvem", null) == null) {
            prefs().edit().putString("anuncios_nuvem", JSONArray(novos).toString())
                .putString("cantos_nuvem", novosCanto?.let { JSONArray(it).toString() }).apply()
            pasta().listFiles()?.forEach { if (it.name.removeSuffix(".jpg") !in todos) it.delete() }
            Hub.sendToAll(Anuncios.msgLista())
        }
        return tudo
    }

    private fun textos(doc: JSONObject, campo: String): List<String> {
        val a = doc.optJSONObject("fields")?.optJSONObject(campo)?.optJSONObject("arrayValue")?.optJSONArray("values") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it).optString("stringValue") }.filter { it.isNotEmpty() }
    }

    private fun baixa(a: String): Boolean {
        val (cod, doc) = req("GET", "/v1/$docs/anuncios/$a", null)
        if (cod == 404) return true   // já apagaram: não é erro
        if (cod != 200) return false
        return try {
            val bytes = Base64.decode(doc.getJSONObject("fields").getJSONObject("img").getString("bytesValue"), Base64.DEFAULT)
            if (bytes.size < 4 || bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return true   // não é JPEG: ignora
            val tmp = File(pasta(), "$a.tmp"); tmp.writeBytes(bytes); tmp.renameTo(File(pasta(), "$a.jpg"))
        } catch (_: Exception) { false }
    }

    /** "estou aqui": modelo do aparelho, versão do app e quantas TVs (é o que aparece no painel do dono) */
    private fun sinal(novo: Boolean): Boolean {
        val versao = try { Hub.app.packageManager.getPackageInfo(Hub.app.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
        val campos = JSONObject()
            .put("aparelho", JSONObject().put("stringValue", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".take(60)))
            .put("versao", JSONObject().put("stringValue", versao.take(15)))
            .put("tvs", JSONObject().put("integerValue", Hub.tvs.size.toString()))
        fun hora(c: String) = JSONObject().put("fieldPath", c).put("setToServerValue", "REQUEST_TIME")
        val w = JSONObject().put("update", JSONObject().put("name", "$docs/clientes/$id").put("fields", campos))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf("aparelho", "versao", "tvs"))))
            .put("updateTransforms", JSONArray().put(hora("vistoEm")).apply { if (novo) put(hora("criadoEm")) })
            .put("currentDocument", JSONObject().put("exists", !novo))
        return req("POST", "/v1/$docs:commit", JSONObject().put("writes", JSONArray().put(w)).toString()).first == 200
    }

    private fun req(metodo: String, caminho: String, corpo: String?): Pair<Int, JSONObject> = try {
        val c = URL(servidor + caminho).openConnection() as HttpURLConnection
        c.requestMethod = metodo; c.connectTimeout = 12_000; c.readTimeout = 30_000
        c.setRequestProperty("Content-Type", "application/json")
        if (corpo != null) { c.doOutput = true; c.outputStream.use { it.write(corpo.toByteArray()) } }
        val cod = c.responseCode
        val txt = (if (cod in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        c.disconnect()
        cod to (try { JSONObject(txt.ifBlank { "{}" }) } catch (_: Exception) { JSONObject() })
    } catch (_: Exception) { -1 to JSONObject() }
}
