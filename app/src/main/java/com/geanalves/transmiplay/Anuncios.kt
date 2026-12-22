package com.geanalves.transmiplay

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream

/**
 * Anúncios (imagens) que cobrem a TV na passagem de uma música pra outra, e pequenos no canto durante o vídeo (a TV cuida disso).
 * O dono escolhe no SB Painel: pela internet pra todos os aparelhos ([Nuvem]), ou só neste celular pelo RemoteService.
 */
object Anuncios {
    class Anuncio(val id: String, val ativo: Boolean)

    const val MAX = 20
    /** quanto tempo o anúncio fica na tela (a música toca por baixo) */
    const val TEMPO_MS = 8_000L
    private const val MAX_BYTES = 8L * 1024 * 1024

    private fun prefs() = Hub.app.getSharedPreferences("transmiplay", android.content.Context.MODE_PRIVATE)
    private fun pasta() = File(Hub.app.filesDir, "anuncios").apply { mkdirs() }
    fun arquivo(id: String): File? =
        if (id.isEmpty() || !id.all { it.isLetterOrDigit() }) null else File(pasta(), "$id.jpg").takeIf { it.isFile } ?: Nuvem.arquivo(id)

    @Synchronized fun lista(): List<Anuncio> = try {
        val a = JSONArray(prefs().getString("anuncios", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Anuncio(it.getString("id"), it.optBoolean("ativo", true)) }
            .filter { File(pasta(), "${it.id}.jpg").isFile }
    } catch (_: Exception) { emptyList() }

    private fun salva(l: List<Anuncio>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("ativo", it.ativo)) }
        prefs().edit().putString("anuncios", a.toString()).apply()
        Hub.sendToAll(msgLista())
    }

    /** guarda uma imagem nova (já entra passando). Falso = não deu */
    @Synchronized fun poe(entrada: InputStream): Boolean {
        val l = lista()
        if (l.size >= MAX) return false
        val id = java.util.UUID.randomUUID().toString().filter { it.isLetterOrDigit() }
        val f = File(pasta(), "$id.jpg")
        return try {
            var total = 0L
            f.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = entrada.read(buf); if (n < 0) break
                    total += n; if (total > MAX_BYTES) throw java.io.IOException("imagem grande demais")
                    out.write(buf, 0, n)
                }
            }
            if (total == 0L) throw java.io.IOException("imagem vazia")
            salva(l + Anuncio(id, true)); true
        } catch (_: Exception) { f.delete(); false }
    }

    @Synchronized fun liga(id: String, ativo: Boolean) = salva(lista().map { if (it.id == id) Anuncio(id, ativo) else it })
    @Synchronized fun tira(id: String) { val l = lista().filter { it.id != id }; if (id.all { it.isLetterOrDigit() }) File(pasta(), "$id.jpg").delete(); salva(l) }

    /** tudo que está valendo: os da internet (do cliente, depois os gerais) e os deste celular */
    private fun valendo(): List<String> = Nuvem.ativos() + lista().filter { it.ativo }.map { it.id }

    /** as TVs baixam as imagens antes, pra aparecerem na hora. "cantos" = as que passam pequenas no canto do vídeo */
    fun msgLista(): JSONObject {
        val cheios = valendo(); val cantos = Nuvem.cantos() ?: cheios
        return JSONObject().put("t", "anuncios").put("ids", JSONArray((cheios + cantos).distinct())).put("cantos", JSONArray(cantos))
            .put("promo", Nuvem.promoLink()).put("divulga", Nuvem.divulgaId())
    }

    /** o vídeo do SoundMusic (o dono liga no painel): a TV mostra uma animação com o QR do link, revezando com as imagens */
    const val PROMO = "promo"
    const val PROMO_MS = 9_000L
    private fun rodada(): List<String> {
        val imgs = valendo()
        if (Nuvem.promoLink().isBlank()) return imgs
        return if (imgs.isEmpty()) listOf(PROMO) else imgs.flatMap { listOf(PROMO, it) }
    }

    /** tem anúncio pra passar nesse grupo? (só nas TVs com Music TV) */
    fun temPra(grupo: String): Boolean = Hub.tvs.any { it.enabled && it.group == grupo } && rodada().isNotEmpty()

    private val vez = HashMap<String, Int>()
    /** o próximo da vez (um de cada vez, na ordem, e volta pro primeiro) */
    @Synchronized fun proximo(grupo: String): String? {
        if (!temPra(grupo)) return null
        val ids = rodada().ifEmpty { return null }
        val k = (vez[grupo] ?: -1) + 1
        vez[grupo] = k
        return ids[k % ids.size]
    }
}
