package com.geanalves.transmiplay

/** Textos do DJ da Festa (a voz e o bonequinho saíram do app; ficou só o nome bonito das músicas). */
object DjIa {
    /** tira "(Clipe Oficial)", "[Ao Vivo]", "| Canal" etc. pra mostrar bonito */
    fun speakable(title: String): String = title
        .replace(Regex("""\s*[\(\[][^\)\]]*[\)\]]"""), "")
        .substringBefore(" | ").substringBefore("｜")
        .replace(Regex("""\s+"""), " ").trim().ifBlank { title }
}
