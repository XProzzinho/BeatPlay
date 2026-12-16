package com.geanalves.transmiplay

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import org.json.JSONObject
import android.widget.Toast
import com.geanalves.transmiplay.Neon.dp
import java.net.HttpURLConnection
import java.net.NetworkInterface
import java.net.URL
import kotlin.concurrent.thread

/**
 * Tela principal do Transmiplay no visual roxo: Início, Músicas e Ajustes.
 */
class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private var tab = 0          // 0 início, 2 músicas, 3 ajustes
    private var source = -1      // último modo usado: 0 link, 1 arquivos, 2 som do celular, 3 espelhar, 4 festa

    private lateinit var root: FrameLayout
    private lateinit var pages: List<View>
    private lateinit var navItems: List<Triple<Int, ImageView, TextView>>
    private lateinit var updateBar: LinearLayout
    private lateinit var updateText: TextView
    private lateinit var updateBtn: TextView

    // topo
    private lateinit var ondeLuz: View
    private lateinit var ondeNome: TextView

    // início
    private lateinit var tvView: TvPreview
    private lateinit var tempoRow: LinearLayout
    private lateinit var seek: SeekBar
    private lateinit var timeText: TextView
    private lateinit var pausaBtn: Triple<LinearLayout, ImageView, TextView>
    private lateinit var nextBtn: View
    private lateinit var extraRow: LinearLayout
    private lateinit var prevBtn: View
    private lateinit var pararGrupo: TextView
    private lateinit var pedido: EditText
    private lateinit var sourceCards: Map<Int, TextView>
    private lateinit var recentBox: LinearLayout

    // janelas
    private lateinit var linkPanel: LinearLayout
    private lateinit var filesPanel: LinearLayout
    private lateinit var boxPanel: LinearLayout
    private lateinit var mirrorPanel: LinearLayout
    private lateinit var partyPanel: LinearLayout
    private lateinit var tvsPanel: LinearLayout
    private lateinit var linkInput: EditText
    private lateinit var trackBox: LinearLayout
    private lateinit var boxButton: LinearLayout
    private lateinit var boxButtonText: TextView
    private lateinit var mirrorButton: LinearLayout
    private lateinit var partyBox: LinearLayout
    private lateinit var wifiLuz: View
    private lateinit var wifiText: TextView
    private lateinit var tvList: LinearLayout
    private lateinit var selectedText: TextView
    private lateinit var syncCard: TextView
    private lateinit var groupBar: LinearLayout
    private lateinit var otherGroups: LinearLayout

    // músicas
    private lateinit var filaBox: LinearLayout
    private lateinit var agoraBox: LinearLayout
    private lateinit var queueBox: LinearLayout
    private lateinit var libraryBox: LinearLayout

    private var wantMirror = false
    private var partyKey = ""
    private var libraryKey = ""
    private var dragging = false
    private var thumbUrl: String? = null
    private var speakerDlg: SpeakerDialog? = null
    private var lastBtMsg = ""

    // ajustes
    private lateinit var ajusteFesta: LinearLayout
    private lateinit var versionText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Neon.bgTop
        window.navigationBarColor = Neon.bgBottom
        // tema escuro: ícones claros nas barras do sistema
        TransmitService.start(this)
        Hub.start(applicationContext)
        source = getPreferences(MODE_PRIVATE).getInt("source", -1)
        setContentView(buildUi())
        PhoneYt.attach(root) // YouTube também no celular ("Este celular")
        if (savedInstanceState == null && intent?.action == Intent.ACTION_MAIN) showSplash()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 9)
        handleIntent(intent)
        Updater.check(this, autoDownload = autoUpdate())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        Hub.listener = { refresh() }
        Hub.onPlaylist = { url, list -> showChannels(url, list) }
        Updater.listener = { refreshUpdate() }
        refresh()
        refreshUpdate()
        ui.post(ticker)
        Updater.check(this, autoDownload = autoUpdate())
    }

    override fun onPause() {
        super.onPause()
        Hub.listener = null
        Hub.onPlaylist = null
        Updater.listener = null
        ui.removeCallbacks(ticker)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // na tela inicial, "voltar" só minimiza: a música continua tocando no celular e nas TVs
        if (tab != 0) selectTab(0) else moveTaskToBack(true)
    }

    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            ui.postDelayed(this, 500)
        }
    }

    private fun autoUpdate() = getSharedPreferences("transmiplay", MODE_PRIVATE).getBoolean("auto_update", true)

    // ================================================================== entradas

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        val mode = i.getIntExtra(EXTRA_MODE, -2)
        if (mode >= 0) { selectTab(0); selectSource(mode) }
        if (mode == -1) selectTab(0)
        if (i.getBooleanExtra(EXTRA_CONTROL, false)) irParaTv()
        when (i.action) {
            Intent.ACTION_SEND -> {
                val type = i.type ?: ""
                if (type.startsWith("text")) {
                    val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
                    val url = Regex("""https?://\S+""").find(text)?.value ?: return
                    guardaFonte(0)
                    linkInput.setText(url)
                    Hub.playLink(url)
                    irParaTv()
                } else {
                    @Suppress("DEPRECATION")
                    val u = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return
                    selectSource(1)
                    Hub.addTracks(listOf(u))
                }
                i.action = null
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val list = i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM) ?: return
                selectSource(1)
                Hub.addTracks(list)
                i.action = null
            }
        }
    }

    // ================================================================== montagem

    private fun d(v: Int) = dp(this, v)
    private fun t(s: CharSequence, size: Float = 15f, color: Int = Neon.white, bold: Boolean = false) =
        Neon.text(this, s, size, color, bold)
    private fun lp(w: Int = MATCH_PARENT, h: Int = WRAP_CONTENT, peso: Float = 0f, cima: Int = 0, baixo: Int = 0, antes: Int = 0) =
        LinearLayout.LayoutParams(w, h, peso).apply { topMargin = d(cima); bottomMargin = d(baixo); marginStart = d(antes) }
    private fun linha() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun coluna() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    /** fundo que responde ao toque */
    private fun tocavel(cor: Int = Neon.card, raio: Int = 18) = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(Color.argb(60, 255, 255, 255)), Neon.cardBg(this, cor, raio), Neon.cardBg(this, Color.WHITE, raio))

    private fun buildUi(): View {
        root = FrameLayout(this).apply { background = Neon.background() }
        val col = coluna().apply { isFocusableInTouchMode = true } // senão o campo de pedir já abre selecionado
        root.addView(col, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        // ---- topo: logo BeatPlay, volume das TVs e onde está tocando
        val top = linha().apply { setPadding(d(16), d(10), d(16), d(8)) }
        top.addView(ImageView(this).apply { setImageResource(R.drawable.logo) }, lp(d(32), d(32)))
        top.addView(t("BeatPlay", 19f, Neon.white, true).apply { maxLines = 1 }, lp(WRAP_CONTENT, antes = 6))
        top.addView(View(this), lp(0, 1, 1f))
        top.addView(Neon.icon(this, R.drawable.ic_speaker, Neon.lilac, 12) { volumeDialog() }.apply {
            background = tocavel(raio = 24); contentDescription = "Volume das TVs"
        }, lp(d(48), d(48)))
        val onde = linha().apply {
            background = tocavel(raio = 24); setPadding(d(14), 0, d(10), 0); minimumHeight = d(48)
            setOnClickListener { abrirOnde() }
        }
        ondeLuz = View(this)
        onde.addView(ondeLuz, lp(d(10), d(10)))
        ondeNome = t("", 15f, Neon.white, true).apply { maxLines = 1; maxWidth = d(118); ellipsize = TextUtils.TruncateAt.END; setPadding(d(8), 0, d(4), 0) }
        onde.addView(ondeNome)
        onde.addView(Neon.icon(this, R.drawable.ic_baixo, Neon.soft, 0), lp(d(22), d(22)))
        top.addView(onde, lp(WRAP_CONTENT, antes = 8))
        col.addView(top)

        // ---- barrinha de atualização
        updateBar = linha().apply {
            background = Neon.cardBg(this@MainActivity, Neon.cardHi, 16)
            setPadding(d(12), d(8), d(8), d(8))
            visibility = View.GONE
        }
        updateBar.addView(Neon.icon(this, R.drawable.ic_update, Neon.lilac, 4), lp(d(28), d(28)))
        updateText = t("", 14f).apply { setPadding(d(8), 0, d(8), 0) }
        updateBar.addView(updateText, lp(0, WRAP_CONTENT, 1f))
        updateBtn = t("Atualizar", 14f, Neon.onAccent, true).apply {
            background = Neon.buttonBg(this@MainActivity, 14); gravity = Gravity.CENTER; minHeight = d(44)
            setPadding(d(16), d(8), d(16), d(8))
            setOnClickListener { onUpdateClick() }
        }
        updateBar.addView(updateBtn)
        col.addView(updateBar, lp(baixo = 6).apply { marginStart = d(16); marginEnd = d(16) })

        // ---- páginas
        buildPaineis()
        val holder = FrameLayout(this)
        pages = listOf(buildHome(), View(this), buildMusicas(), buildSettings())
        pages.forEach { holder.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        col.addView(holder, lp(h = 0, peso = 1f))

        // ---- barra de baixo
        val nav = linha().apply { setBackgroundColor(Neon.bgBottom); setPadding(0, d(2), 0, d(4)) }
        navItems = listOf(Triple(0, R.drawable.ic_home, "Início"), Triple(2, R.drawable.ic_music, "Músicas"), Triple(3, R.drawable.ic_settings, "Ajustes")).map { (i, ic, label) ->
            val item = coluna().apply { gravity = Gravity.CENTER; minimumHeight = d(66); setOnClickListener { selectTab(i) } }
            val iv = Neon.icon(this, ic, Neon.soft, 1)
            val tv = t(label, 14f, Neon.soft).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, d(3), 0, 0) }
            item.addView(iv, lp(d(28), d(28)))
            item.addView(tv, lp())
            nav.addView(item, lp(0, WRAP_CONTENT, 1f))
            Triple(i, iv, tv)
        }
        col.addView(nav, lp())

        selectTab(0)
        return root
    }

    /** 0 Início, 2 Músicas, 3 Ajustes */
    private fun selectTab(i: Int) {
        tab = if (i == 1) 0 else i
        pages.forEachIndexed { k, v -> v.visibility = if (k == tab) View.VISIBLE else View.GONE }
        navItems.forEach { (k, iv, tv) ->
            iv.setColorFilter(if (k == tab) Neon.lilac else Neon.soft)
            tv.setTextColor(if (k == tab) Neon.white else Neon.soft)
            tv.typeface = if (k == tab) Neon.forte(this) else Neon.normal(this)
            (tv.parent as View).isSelected = k == tab
        }
        refresh()
    }

    /** volta pra TV do Início, onde ficam os controles do que está tocando */
    private fun irParaTv() {
        folha?.dismiss()
        selectTab(0)
        (pages[0] as ScrollView).smoothScrollTo(0, 0)
    }

    private fun scrollPage(content: LinearLayout) = ScrollView(this).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        addView(content)
    }

    private fun section(title: String, action: View? = null): LinearLayout {
        val r = linha().apply { setPadding(0, d(22), 0, d(10)) }
        r.addView(t(title, 17f, Neon.white, true), lp(0, WRAP_CONTENT, 1f))
        if (action != null) r.addView(action)
        return r
    }

    // ------------------------------------------------------------------ janela que sobe de baixo

    private var folha: android.app.Dialog? = null

    private fun abrirFolha(titulo: String, conteudo: View) {
        folha?.dismiss()
        (conteudo.parent as? android.view.ViewGroup)?.removeView(conteudo)
        val dlg = android.app.Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
        val alturaMax = (resources.displayMetrics.heightPixels * 0.74).toInt()
        val rolagem = object : ScrollView(this) {
            override fun onMeasure(w: Int, h: Int) {
                // com o teclado aberto sobra menos espaço: respeita o menor dos dois
                val livre = View.MeasureSpec.getSize(h).let { if (View.MeasureSpec.getMode(h) == View.MeasureSpec.UNSPECIFIED || it == 0) alturaMax else minOf(it, alturaMax) }
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(livre, View.MeasureSpec.AT_MOST))
            }
        }.apply { isVerticalScrollBarEnabled = false; addView(conteudo, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        val col = coluna().apply {
            val r = d(26).toFloat()
            background = GradientDrawable().apply { setColor(Neon.fundoFolha); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            setPadding(d(16), d(14), d(16), d(16))
        }
        val cab = linha()
        cab.addView(t(titulo, 21f, Neon.white, true), lp(0, WRAP_CONTENT, 1f))
        cab.addView(Neon.icon(this, R.drawable.ic_close, Neon.soft, 12) { dlg.dismiss() }.apply { contentDescription = "Fechar" }, lp(d(48), d(48)))
        col.addView(cab, lp(baixo = 4))
        col.addView(rolagem, lp(h = WRAP_CONTENT, peso = 1f))
        dlg.setContentView(col)
        dlg.setCanceledOnTouchOutside(true)
        dlg.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(MATCH_PARENT, WRAP_CONTENT)
            setDimAmount(0.7f); addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            navigationBarColor = Neon.fundoFolha
            setWindowAnimations(android.R.style.Animation_InputMethod)
            @Suppress("DEPRECATION")
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dlg.setOnDismissListener { rolagem.removeAllViews(); if (folha === dlg) folha = null }
        folha = dlg
        dlg.show()
    }

    override fun onDestroy() { folha?.dismiss(); super.onDestroy() }

    // ================================================================== INÍCIO

    private fun buildHome(): View {
        val c = coluna().apply { setPadding(d(16), d(4), d(16), d(20)) }

        // a TV: o que está passando agora
        tvView = TvPreview(this)
        c.addView(tvView, lp())

        seek = SeekBar(this).apply {
            progressTintList = android.content.res.ColorStateList.valueOf(Neon.lilac)
            thumbTintList = android.content.res.ColorStateList.valueOf(Neon.white)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Neon.stroke)
            contentDescription = "Avançar ou voltar"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) timeText.text = "${fmt(p * 1000L)} / ${fmt(Hub.current?.durMs ?: 0)}"
                }
                override fun onStartTrackingTouch(s: SeekBar?) { dragging = true }
                override fun onStopTrackingTouch(s: SeekBar?) { dragging = false; Hub.seek((s?.progress ?: 0) * 1000L) }
            })
        }
        timeText = t("0:00 / 0:00", 13f, Neon.soft)
        tempoRow = linha()
        tempoRow.addView(seek, lp(0, d(40), 1f))
        tempoRow.addView(timeText)
        c.addView(tempoRow, lp(cima = 6))

        // controles grandes
        val ctl = linha()
        fun grande(ic: Int, label: String, cor: Int, fundo: Int, peso: Float, f: () -> Unit): Triple<LinearLayout, ImageView, TextView> {
            val b = coluna().apply {
                gravity = Gravity.CENTER; background = tocavel(fundo); minimumHeight = d(74)
                setOnClickListener { f() }
            }
            val iv = Neon.icon(this, ic, cor, 0)
            val tx = t(label, 15f, cor, true).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, d(4), 0, 0) }
            b.addView(iv, lp(d(26), d(26))); b.addView(tx)
            ctl.addView(b, lp(0, WRAP_CONTENT, peso, antes = if (ctl.childCount > 0) 10 else 0))
            return Triple(b, iv, tx)
        }
        pausaBtn = grande(R.drawable.ic_pause, "Pausar", Color.WHITE, Neon.purple, 1.25f) {
            if (Hub.current != null) Hub.togglePlay() else if (Hub.queue.isNotEmpty()) Hub.playQueued(0)
        }
        nextBtn = grande(R.drawable.ic_next, "Próxima", Neon.white, Neon.card, 1f) { Hub.next() }.first
        grande(R.drawable.ic_stop, "Parar tudo", Neon.redLight, Neon.card, 1.08f) {
            Hub.pararTudo(); CaptureService.stop(this)
            toast("Parado em todas as TVs")
        }
        c.addView(ctl, lp(cima = 10))

        // controles menores
        extraRow = linha()
        fun pequeno(ic: Int?, label: String, fala: String, f: () -> Unit): View {
            val b = linha().apply {
                gravity = Gravity.CENTER; background = tocavel(raio = 16); minimumHeight = d(50)
                contentDescription = fala; setOnClickListener { f() }
            }
            if (ic != null) b.addView(Neon.icon(this, ic, Neon.lilac, 0), lp(d(20), d(20)).apply { marginEnd = d(6) })
            b.addView(t(label, 14f).apply { maxLines = 1 })
            extraRow.addView(b, lp(0, WRAP_CONTENT, 1f, antes = if (extraRow.childCount > 0) 10 else 0))
            return b
        }
        pequeno(null, "− 10 s", "Voltar 10 segundos") { Hub.skip(-10_000) }
        pequeno(null, "+ 10 s", "Avançar 10 segundos") { Hub.skip(10_000) }
        prevBtn = pequeno(R.drawable.ic_prev, "Anterior", "Anterior") { Hub.prev() }
        c.addView(extraRow, lp(cima = 10))
        // com mais de um grupo de TVs dá pra parar só o grupo que está na tela
        pararGrupo = t("", 15f, Neon.redLight, true).apply {
            gravity = Gravity.CENTER; background = tocavel(raio = 16); minHeight = d(50)
            setOnClickListener { Hub.stopAll(); CaptureService.stop(this@MainActivity) }
        }
        c.addView(pararGrupo, lp(cima = 10))

        // pedir música (DJ da Festa)
        c.addView(section("Qual música você quer ouvir?"))
        val pedir = linha().apply { background = Neon.cardBg(this@MainActivity, Neon.white, 18); setPadding(d(6), d(6), d(6), d(6)) }
        pedido = EditText(this).apply {
            hint = "Ex.: toca Evidências"; isSingleLine = true; background = null; typeface = Neon.normal(context); textSize = 16f
            setTextColor(Neon.bgTop); setHintTextColor(Color.parseColor("#655A86")); setPadding(d(10), 0, d(4), 0)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> pedirMusica(); true }
        }
        pedir.addView(pedido, lp(0, d(48), 1f))
        pedir.addView(Neon.icon(this, R.drawable.ic_mic, Neon.purple, 12) { listenAi() }.apply { contentDescription = "Falar o pedido" }, lp(d(48), d(48)))
        pedir.addView(t("Pedir", 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; background = tocavel(Neon.purple, 13); setPadding(d(18), 0, d(18), 0)
            setOnClickListener { pedirMusica() }
        }, lp(WRAP_CONTENT, d(48)))
        c.addView(pedir)

        // outras coisas pra passar
        c.addView(section("Passar outra coisa na TV"))
        val defs = listOf(
            Triple(R.drawable.ic_festa, "Modo festa", 4), Triple(R.drawable.ic_link, "Link do YouTube", 0),
            Triple(R.drawable.ic_folder, "Vídeos do celular", 1), Triple(R.drawable.ic_cast, "Espelhar tela", 3),
            Triple(R.drawable.ic_speaker, "Som do celular", 2),
        )
        sourceCards = defs.chunked(2).flatMap { par ->
            val row = linha()
            c.addView(row, lp(baixo = 10))
            par.mapIndexed { i, (ic, label, key) ->
                val card = linha().apply { background = tocavel(); minimumHeight = d(72); setPadding(d(14), d(8), d(10), d(8)); setOnClickListener { selectSource(key) } }
                card.addView(Neon.icon(this, ic, Neon.lilac, 0), lp(d(26), d(26)))
                val tx = coluna()
                tx.addView(t(label, 15f, Neon.white, true))
                val on = t("", 13f, Neon.greenLight)
                tx.addView(on)
                card.addView(tx, lp(0, WRAP_CONTENT, 1f, antes = 12))
                row.addView(card, lp(0, MATCH_PARENT, 1f, antes = if (i > 0) 10 else 0))
                key to on
            }
        }.toMap()

        // continuar assistindo
        recentBox = coluna()
        c.addView(recentBox)
        return scrollPage(c)
    }

    private fun pedirMusica() {
        val q = pedido.text.toString().trim()
        pedido.setText(""); pedido.clearFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(pedido.windowToken, 0)
        showAi(q)
    }

    // ------------------------------------------------------------------ o que abre em cada botão

    private fun buildPaineis() {
        // link
        linkPanel = coluna()
        linkPanel.addView(t("Cole um link do YouTube, de um vídeo ou áudio (mp4, mp3, m3u8) ou uma lista de canais (.m3u).", 15f, Neon.soft))
        linkInput = EditText(this).apply {
            hint = "https://..."; typeface = Neon.normal(context)
            setHintTextColor(Neon.soft); setTextColor(Neon.white)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
            background = Neon.cardBg(this@MainActivity, Neon.bgTop, 16, Neon.stroke, 2)
            setPadding(d(14), 0, d(14), 0)
        }
        val lr = linha()
        lr.addView(linkInput, lp(0, d(56), 1f))
        lr.addView(smallButton("Colar") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.let { linkInput.setText(it) }
        }, lp(WRAP_CONTENT, d(56), antes = 8))
        linkPanel.addView(lr, lp(cima = 14, baixo = 12))
        linkPanel.addView(Neon.bigButton(this, "Passar na TV", R.drawable.ic_play) {
            val u = linkInput.text.toString().trim()
            if (!u.startsWith("http")) toast("Cole um link que comece com http")
            else { Hub.playLink(u); irParaTv() }
        }, lp())
        linkPanel.addView(smallButton("Pôr na fila") {
            val u = linkInput.text.toString().trim()
            if (!u.startsWith("http")) toast("Cole um link que comece com http")
            else { Hub.playLink(u, queueIt = true); toast(if (Hub.current != null) "Na fila: vai tocar depois do atual" else "Tocando") }
        }, lp(cima = 10))

        // arquivos
        filesPanel = coluna()
        filesPanel.addView(Neon.bigButton(this, "Escolher vídeos e músicas", R.drawable.ic_folder) { pickMedia() }, lp(cima = 6))
        trackBox = coluna().apply { setPadding(0, d(12), 0, 0) }
        filesPanel.addView(trackBox)

        // som do celular (caixinha)
        boxPanel = coluna()
        boxPanel.addView(t("Toque o que quiser no celular (qualquer app ou site): o som sai nas TVs, como uma caixinha Bluetooth.", 15f, Neon.soft))
        boxButton = Neon.bigButton(this, "Ligar som nas TVs", R.drawable.ic_speaker) { toggleCaixinha() }
        boxButtonText = (boxButton.getChildAt(1) as TextView)
        boxPanel.addView(boxButton, lp(cima = 14))
        boxPanel.addView(t("Precisa de Android 10 ou mais novo. Alguns apps bloqueiam a captura do som.", 14f, Neon.soft), lp(cima = 10))

        // espelhar
        mirrorPanel = coluna()
        mirrorPanel.addView(t("A tela do celular aparece em todas as TVs do grupo, com o som junto (Android 10 ou mais novo pro som). " +
            "Bom pra jogos, fotos, apps que não deixam transmitir e apresentações.", 15f, Neon.soft))
        mirrorButton = Neon.bigButton(this, "Espelhar a tela nas TVs", R.drawable.ic_cast) { toggleMirror() }
        mirrorPanel.addView(mirrorButton, lp(cima = 14))
        mirrorPanel.addView(t("Gire o celular que a TV gira junto. Tem um atraso pequeno (uns 0,3 s) pra todas as TVs ficarem juntas.", 14f, Neon.soft), lp(cima = 10))

        // festa
        partyPanel = coluna()
        partyBox = coluna()
        partyPanel.addView(partyBox)

        // onde tocar: Wi-Fi, grupos, TVs e "Transmitir para todas"
        tvsPanel = coluna()
        val w = linha()
        wifiLuz = View(this)
        w.addView(wifiLuz, lp(d(10), d(10)))
        wifiText = t("", 14f, Neon.soft).apply { setPadding(d(10), 0, d(8), 0) }
        w.addView(wifiText, lp(0, WRAP_CONTENT, 1f))
        w.addView(smallButton("Procurar TVs") {
            toast("Procurando TVs, Chromecast e Smart TVs no Wi-Fi…")
            Cast.refresh()
            refresh()
        }, lp(WRAP_CONTENT))
        tvsPanel.addView(w, lp(baixo = 12))
        tvList = coluna()
        tvsPanel.addView(tvList)
        selectedText = t("", 14f, Neon.soft)
        tvsPanel.addView(selectedText, lp(cima = 2))
        tvsPanel.addView(Neon.bigButton(this, "Transmitir para todas", R.drawable.ic_play) { transmitAll() }, lp(cima = 12))
        syncCard = t("", 14f, Neon.greenLight).apply {
            gravity = Gravity.CENTER; minHeight = d(48)
            setOnClickListener { showMicSync() }
        }
        tvsPanel.addView(syncCard, lp(cima = 6))
        tvsPanel.addView(section("Grupos de TVs"))
        tvsPanel.addView(t("Cada grupo toca uma coisa diferente ao mesmo tempo.", 14f, Neon.soft), lp(baixo = 10))
        groupBar = linha()
        tvsPanel.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(groupBar) }, lp(baixo = 10))
        otherGroups = coluna()
        tvsPanel.addView(otherGroups)
    }

    private fun abrirOnde() { refresh(); abrirFolha("Onde tocar?", tvsPanel) }

    private fun smallButton(label: String, onClick: () -> Unit) = t(label, 15f, Neon.white, true).apply {
        gravity = Gravity.CENTER
        background = tocavel(Neon.cardHi, 16)
        minHeight = d(52)
        setPadding(d(14), d(8), d(14), d(8))
        setOnClickListener { onClick() }
    }

    /** abre a janela de um dos modos: 0 link, 1 arquivos, 2 som do celular, 3 espelhar, 4 festa */
    private fun selectSource(k: Int) {
        val (titulo, painel) = when (k) {
            0 -> "Link do YouTube" to linkPanel
            1 -> "Vídeos e músicas do celular" to filesPanel
            2 -> "Som do celular" to boxPanel
            3 -> "Espelhar tela" to mirrorPanel
            4 -> "Modo festa" to partyPanel
            else -> return
        }
        guardaFonte(k)
        renderParty()
        abrirFolha(titulo, painel)
    }

    private fun guardaFonte(k: Int) {
        source = k
        getPreferences(MODE_PRIVATE).edit().putInt("source", source).apply()
    }

    private fun transmitAll() {
        Hub.groupTvs().forEach { if (!it.enabled) it.setOn(true) }
        when {
            Hub.groupTvs().isEmpty() && Cast.devices.none { it.enabled && it.group == Hub.active.group } ->
                toast("Nenhuma TV nesse grupo. Abra o BeatTV na TV, no mesmo Wi-Fi.")
            Hub.current != null || Hub.live -> irParaTv()
            source == 0 && linkInput.text.startsWith("http") -> { Hub.playLink(linkInput.text.toString().trim()); irParaTv() }
            source == 1 && Hub.tracks.isNotEmpty() -> { Hub.playTrack(0); irParaTv() }
            source == 1 -> pickMedia()
            source == 2 -> toggleCaixinha()
            source == 3 -> toggleMirror()
            else -> selectSource(4)
        }
    }

    // ================================================================== MÚSICAS

    private fun buildMusicas(): View {
        val c = coluna().apply { setPadding(d(16), d(4), d(16), d(20)) }
        c.addView(t("Músicas", 26f, Neon.white, true), lp(cima = 4, baixo = 12))
        filaBox = coluna()
        libraryBox = coluna().apply { visibility = View.GONE }
        c.addView(segmentos(listOf("Fila da TV", "Playlists"), 0) { i ->
            filaBox.visibility = if (i == 0) View.VISIBLE else View.GONE
            libraryBox.visibility = if (i == 1) View.VISIBLE else View.GONE
        })
        filaBox.addView(section("Tocando agora"))
        agoraBox = coluna()
        filaBox.addView(agoraBox)
        queueBox = coluna()
        filaBox.addView(queueBox)
        filaBox.addView(Neon.bigButton(this, "Pedir uma música", R.drawable.ic_search) { showAi() }, lp(cima = 14))
        c.addView(filaBox); c.addView(libraryBox)
        return scrollPage(c)
    }

    /** botões lado a lado em que só um fica escolhido */
    private fun segmentos(nomes: List<String>, escolhido: Int, f: (Int) -> Unit): LinearLayout {
        val s = linha().apply { background = Neon.cardBg(this@MainActivity, Neon.card, 16); setPadding(d(4), d(4), d(4), d(4)) }
        fun pinta(i: Int) { for (k in 0 until s.childCount) (s.getChildAt(k) as TextView).apply {
            background = if (k == i) Neon.cardBg(this@MainActivity, Neon.purple, 12) else null
            setTextColor(if (k == i) Color.WHITE else Neon.soft); isSelected = k == i
        } }
        nomes.forEachIndexed { i, n ->
            s.addView(t(n, 15f, Neon.soft, true).apply { gravity = Gravity.CENTER; minHeight = d(50); setOnClickListener { pinta(i); f(i) } }, lp(0, WRAP_CONTENT, 1f))
        }
        pinta(escolhido)
        return s
    }

    // ================================================================== AJUSTES

    private fun buildSettings(): View {
        val c = coluna().apply { setPadding(d(16), d(4), d(16), d(24)) }
        c.addView(t("Ajustes", 26f, Neon.white, true), lp(cima = 4))

        c.addView(section("Qualidade da imagem").apply { setPadding(0, d(12), 0, d(10)) })
        c.addView(segmentos(listOf("Automática", "Full HD", "Economia"), Hub.quality) { Hub.setQuality(it) })
        c.addView(t("Economia usa até 480p e gasta menos internet.", 14f, Neon.soft), lp(cima = 8))

        // festa e administrador (mudam junto com o que está ligado)
        ajusteFesta = coluna()
        c.addView(ajusteFesta)

        c.addView(section("Televisões"))
        val prefs = getSharedPreferences("transmiplay", MODE_PRIVATE)
        c.addView(toggleRow("Sincronizar sozinho", "Mantém todas no mesmo ponto. Com uma TV só, fica desligado", Hub.autoSync) { Hub.setAutoSync(it) })
        c.addView(toggleRow("Abrir o BeatTV quando a TV ligar", "Algumas TVs não deixam", Hub.bootStart) { Hub.setBootStart(it) })
        c.addView(linkRow(R.drawable.ic_mic, "Sincronizar pelo microfone", null) { showMicSync() })
        c.addView(linkRow(R.drawable.ic_speaker, "Caixas de som Bluetooth das TVs", null) { pickSpeakerTv() })
        c.addView(linkRow(R.drawable.ic_tv, "Ajustar atraso das TVs", null) { adjustDialog() })

        c.addView(section("Aplicativo"))
        c.addView(toggleRow("Atualizar sozinho", "Baixa a versão nova assim que sair", autoUpdate()) {
            prefs.edit().putBoolean("auto_update", it).apply()
        })
        versionText = t("", 14f, Neon.soft)
        c.addView(linkRow(R.drawable.ic_update, "Procurar atualização", versionText) {
            toast("Procurando…"); Updater.check(this, force = true, autoDownload = autoUpdate())
        })
        c.addView(linkRow(R.drawable.ic_info, "Sobre o BeatPlay", null) {
            info("Sobre o BeatPlay",
                "Versão ${versionName()}\n\nManda vídeos, músicas, sites e o som do celular para várias TVs ao mesmo tempo, " +
                    "tudo sincronizado. Nas TVs, use o app BeatTV.\n\nFeito por Geanderson Alves.")
        })
        c.addView(linkRow(R.drawable.ic_help, "Ajuda e suporte", null) {
            info("Ajuda",
                "• Abra o BeatTV em cada TV, no mesmo Wi-Fi do celular.\n" +
                    "• As TVs aparecem sozinhas no botão lá em cima, com o nome da TV.\n" +
                    "• Se uma TV ficar adiantada ou atrasada, use Ajustar atraso das TVs.\n" +
                    "• Os botões de volume do celular mudam o volume das TVs enquanto transmite. O volume e o nome de cada TV ficam em Opções, do lado dela.\n" +
                    "• No controle da TV: OK pausa, ◀ ▶ voltam e avançam 10 s, canal +/− passa pra próxima.\n" +
                    "• Use \"Pôr na fila\" pra deixar vídeos e links esperando a vez.\n" +
                    "• Redes de convidados costumam bloquear os aparelhos de se verem: use a rede principal.")
        })

        c.addView(Neon.bigButton(this, "Sair do app", R.drawable.ic_exit) {
            startService(Intent(this, TransmitService::class.java).setAction(TransmitService.ACTION_QUIT))
            finishAffinity()
        }.apply { background = tocavel(Neon.cardHi) }, lp(cima = 22))
        return scrollPage(c)
    }

    private fun ajusteRow(title: String, sub: CharSequence?, fim: View): LinearLayout {
        val r = linha().apply { background = tocavel(); setPadding(d(16), d(12), d(14), d(12)); minimumHeight = d(68) }
        val col = coluna()
        col.addView(t(title, 16f, Neon.white, true))
        if (!sub.isNullOrBlank()) col.addView(t(sub, 14f, Neon.soft), lp(cima = 2))
        r.addView(col, lp(0, WRAP_CONTENT, 1f))
        r.addView(fim, (fim.layoutParams as? LinearLayout.LayoutParams ?: lp(WRAP_CONTENT)).apply { marginStart = d(12) })
        r.layoutParams = lp(baixo = 8)
        return r
    }

    private fun toggleRow(title: String, sub: String, on: Boolean, f: (Boolean) -> Unit): View {
        val tg = Neon.Toggle(this, on, f).apply { layoutParams = lp(d(56), d(32)); contentDescription = title }
        return ajusteRow(title, sub, tg).apply { setOnClickListener { tg.performClick() } }
    }

    private fun linkRow(ic: Int, title: String, sub: TextView?, f: () -> Unit): View {
        val r = linha().apply { background = tocavel(); setPadding(d(16), d(10), d(14), d(10)); minimumHeight = d(64); setOnClickListener { f() } }
        r.addView(Neon.icon(this, ic, Neon.lilac, 0), lp(d(24), d(24)))
        val col = coluna()
        col.addView(t(title, 16f, Neon.white, true))
        if (sub != null) col.addView(sub)
        r.addView(col, lp(0, WRAP_CONTENT, 1f, antes = 14))
        r.addView(t("›", 24f, Neon.soft))
        r.layoutParams = lp(baixo = 8)
        return r
    }

    // ================================================================== atualizar tela

    private fun refresh() {
        if (!::ajusteFesta.isInitialized || !::navItems.isInitialized) return
        val gTvs = Hub.groupTvs()
        val ext = extInGroup()
        val n = Hub.activeTvs
        val cur = Hub.current
        val liveHere = Hub.live && Hub.liveGroup == Hub.active.group

        // botão do topo: onde está tocando
        val ligadas = gTvs.filter { it.enabled }.map { it.name } + ext.filter { it.enabled }.map { it.name }
        ondeLuz.background = Neon.circle(if (n > 0) Neon.greenLight else Neon.redLight)
        ondeNome.text = when { n == 1 -> ligadas.firstOrNull() ?: "1 TV"; n > 1 -> "$n TVs"; PhoneSpeaker.enabled -> "Este celular"; else -> "Escolher TV" }
        (ondeNome.parent as View).contentDescription = "Onde tocar: ${ondeNome.text}"

        // Wi-Fi
        val (ok, sub) = wifiStatus()
        wifiLuz.background = Neon.circle(if (ok) Neon.greenLight else Neon.redLight)
        wifiText.text = if (ok) "Wi-Fi conectado\n$sub" else "Sem Wi-Fi\n$sub"

        // TVs
        renderGroups()
        tvList.removeAllViews()
        for (tv in gTvs) tvList.addView(tvRow(tv))
        for (dv in ext) tvList.addView(extRow(dv))
        if (gTvs.isEmpty()) tvList.addView(t(if (Hub.tvs.isEmpty()) "Nenhuma TV ainda. Abra o BeatTV na TV, no mesmo Wi-Fi."
            else "Nenhuma TV com BeatTV nesse grupo. Toque em Opções, do lado da TV, pra mudar ela de grupo.", 15f, Neon.soft).apply {
            background = Neon.cardBg(this@MainActivity, Neon.cardHi); setPadding(d(14), d(14), d(14), d(14))
        }, lp(baixo = 8))
        tvList.addView(phoneRow())
        renderOtherGroups()
        selectedText.text = (if (n == 1) "1 televisão selecionada" else "$n televisões selecionadas") + if (PhoneSpeaker.enabled) " + este celular" else ""

        // músicas/vídeos
        trackBox.removeAllViews()
        if (Hub.tracks.isEmpty()) trackBox.addView(t("Nenhum arquivo ainda.", 15f, Neon.soft))
        Hub.tracks.forEachIndexed { i, tr ->
            val isCur = i == Hub.currentIndex && cur != null
            trackBox.addView(miniRow(tr.title, if (isCur) "Tocando agora" else "", if (isCur) R.drawable.ic_play else R.drawable.ic_music,
                { Hub.playTrack(i); irParaTv() }, { Hub.removeTrack(i) }))
        }

        // caixinha e espelhar
        val som = Hub.caixinha && !Hub.mirroring
        boxButtonText.text = if (som) "Desligar som nas TVs" else "Ligar som nas TVs"
        boxButton.background = Neon.cardBg(this, if (som) Neon.red else Neon.purple)
        (mirrorButton.getChildAt(1) as TextView).text = if (Hub.mirroring) "Parar de espelhar" else "Espelhar a tela nas TVs"
        mirrorButton.background = Neon.cardBg(this, if (Hub.mirroring) Neon.red else Neon.purple)
        mapOf(4 to Party.on, 2 to som, 3 to Hub.mirroring).forEach { (k, on) -> sourceCards[k]?.text = if (on) "Ligado" else "" }
        sourceCards.values.forEach { it.visibility = if (it.text.isEmpty()) View.GONE else View.VISIBLE }
        renderParty()

        // a TV do Início
        tvView.estilo = Party.style
        val aoVivo = liveHere && cur == null
        tvView.apagada = cur == null && !aoVivo
        tvView.tocando = aoVivo || (cur != null && Hub.playing)
        tvView.estado = when {
            aoVivo -> "Ao vivo"
            cur != null -> if (Hub.playing) "Tocando agora" else "Pausado"
            n == 0 && !PhoneSpeaker.enabled -> "Nenhuma TV conectada"
            else -> "Nada tocando"
        }
        tvView.titulo = when {
            aoVivo -> if (Hub.mirroring) "Tela do celular" else "Som do celular"
            cur != null -> cur.title
            n == 0 && !PhoneSpeaker.enabled -> "Abra o BeatTV na TV"
            else -> "Peça uma música"
        }
        val wanted = cur?.let { it.thumb ?: if (it.kind == "youtube") "https://i.ytimg.com/vi/${it.url}/hqdefault.jpg" else null }
        if (wanted != thumbUrl) {
            thumbUrl = wanted
            tvView.capa = null
            if (wanted != null) loadThumb(wanted)
        }

        // controles
        val (pb, pi, pt) = pausaBtn
        val pausar = cur != null && Hub.playing
        pi.setImageResource(if (pausar) R.drawable.ic_pause else R.drawable.ic_play)
        pt.text = if (pausar) "Pausar" else "Tocar"
        fun ativa(v: View, on: Boolean) { v.isEnabled = on; v.alpha = if (on) 1f else 0.4f }
        ativa(pb, cur != null || (!aoVivo && Hub.queue.isNotEmpty()))
        ativa(nextBtn, Hub.hasNext())
        extraRow.visibility = if (cur != null) View.VISIBLE else View.GONE
        prevBtn.visibility = if (cur != null && ((Hub.currentIndex >= 0 && Hub.tracks.size > 1) || Hub.queue.isNotEmpty())) View.VISIBLE else View.GONE
        pararGrupo.visibility = if (Hub.groups.size > 1 && (cur != null || aoVivo)) View.VISIBLE else View.GONE
        pararGrupo.text = "Parar só o grupo ${Hub.active.group}"
        syncCard.visibility = if (cur != null || aoVivo) View.VISIBLE else View.GONE
        syncCard.text = when {
            aoVivo -> if (Hub.mirroring) "Tela do celular nas TVs" else "Som do celular tocando nas TVs"
            !Hub.autoSync -> "Sincronização automática desligada"
            Hub.playersIn(Hub.active.group) < 2 -> "Uma TV só: tocando livre, sem correção"
            else -> "Sincronizado em todas as TVs"
        }

        renderQueue()
        renderRecents()
        renderLibrary()

        versionText.text = "Você está na versão ${versionName()}"
        Hub.lastError?.let {
            Hub.lastError = null
            if (it.startsWith("Porta ocupada") && Updater.teste(this)) info("Feche o outro BeatPlay",
                "O BeatPlay de sempre ainda está aberto e só um pode mandar pras TVs. Feche ele em Configurações → Sair do App, feche este também e abra este de novo.")
            else toast(it)
        }
        speakerDlg?.let { if (it.isOpen) it.render() }
        // aviso de caixa de som quando a janela está fechada
        Hub.tvs.firstOrNull { it.btMsg.isNotBlank() && it.btMsg != lastBtMsg }?.let {
            lastBtMsg = it.btMsg
            if (speakerDlg?.isOpen != true) toast("${it.name}: ${it.btMsg}")
        }
        updateProgress()
    }

    /** linha de um aparelho em "Onde tocar?": tocar liga ou desliga */
    private fun aparelho(ic: Int, nome: String, sub: CharSequence, on: Boolean, opcoes: Pair<String, () -> Unit>?, f: (Boolean) -> Unit): LinearLayout {
        val r = linha().apply { background = tocavel(Neon.cardHi); setPadding(d(14), d(10), d(14), d(10)); minimumHeight = d(72) }
        r.addView(Neon.icon(this, ic, if (on) Neon.greenLight else Neon.soft, 0), lp(d(28), d(28)))
        val col = coluna()
        col.addView(t(nome, 16f, Neon.white, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        col.addView(t(sub, 14f, if (on) Neon.greenLight else Neon.soft).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        r.addView(col, lp(0, WRAP_CONTENT, 1f, antes = 14))
        if (opcoes != null) r.addView(t(opcoes.first, 14f, Neon.lilac, true).apply {
            gravity = Gravity.CENTER; minHeight = d(48); setPadding(d(10), 0, d(12), 0); setOnClickListener { opcoes.second() }
        })
        val tg = Neon.Toggle(this, on, f).apply { contentDescription = nome }
        r.addView(tg, lp(d(56), d(32)))
        r.setOnClickListener { tg.performClick() }
        r.layoutParams = lp(baixo = 8)
        return r
    }

    /** "Este celular": toca junto na caixa Bluetooth ligada no celular */
    private fun phoneRow(): View {
        val out = PhoneSpeaker.outputName()
        val sub = when {
            !PhoneSpeaker.enabled -> "Sai o som aqui também"
            PhoneSpeaker.lastNote.isNotBlank() && Hub.current?.kind == "youtube" -> PhoneSpeaker.lastNote
            out != null -> "Caixa: $out"
            else -> "Alto-falante do celular"
        }
        return aparelho(R.drawable.ic_speaker, "Este celular", sub, PhoneSpeaker.enabled, "Bluetooth" to {
            try { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) } catch (_: Exception) {}
        }) { PhoneSpeaker.setEnabled(it) }
    }

    private fun tvRow(tv: Hub.TvConn): View {
        val sub = buildString {
            append(if (tv.enabled) "Conectada" else "Desligada desta transmissão")
            if (tv.adj != 0) append(", ajuste ${if (tv.adj > 0) "+" else ""}${tv.adj} ms")
            if (tv.muted) append(", sem som") else if (tv.vol < 100) append(", volume ${tv.vol}%")
            tv.btState?.optJSONArray("connected")?.optJSONObject(0)?.optString("name")?.let { append(", caixa: $it") }
        }
        return aparelho(R.drawable.ic_tv, tv.name, sub, tv.enabled, "Opções" to { opcoesTv(tv) }) { tv.setOn(it) }.apply {
            setOnLongClickListener { pickGroup(tv.name, tv.group) { Hub.moveTv(tv, it) }; true }
        }
    }

    private fun opcoesTv(tv: Hub.TvConn) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(tv.name)
            .setItems(arrayOf("Volume, nome e caixa de som", "Ajustar atraso", "Mudar de grupo")) { _, i ->
                when (i) { 0 -> openSpeaker(tv); 1 -> adjustDialog(tv); else -> pickGroup(tv.name, tv.group) { Hub.moveTv(tv, it) } }
            }.setNegativeButton("Fechar", null).show()
    }

    private fun extRow(dv: Cast.Device): View =
        aparelho(R.drawable.ic_cast, dv.name, dv.label + if (dv.enabled && dv.status.isNotBlank()) ", ${dv.status}" else "", dv.enabled,
            "Grupo" to { pickGroup(dv.name, dv.group) { dv.setGroup(it) } }) { dv.setEnabled(it) }.apply {
            setOnLongClickListener { pickGroup(dv.name, dv.group) { dv.setGroup(it) }; true }
        }

    // ================================================================== grupos, Chromecast/Smart TV e festa

    private fun extInGroup(): List<Cast.Device> = Cast.devices.filter { it.group == Hub.active.group }

    private fun chip(label: String, on: Boolean, onTap: () -> Unit) = t(label, 14f, if (on) Color.WHITE else Neon.white, true).apply {
        background = if (on) Neon.buttonBg(this@MainActivity, 18) else Neon.cardBg(this@MainActivity, Neon.card, 18, Neon.stroke, 1)
        gravity = Gravity.CENTER; minHeight = d(48)
        setPadding(d(16), d(8), d(16), d(8))
        setOnClickListener { onTap() }
    }

    private fun renderGroups() {
        groupBar.removeAllViews()
        val gs = Hub.groups
        for (g in gs) {
            val n = Hub.tvs.count { it.group == g } + Cast.devices.count { it.group == g && it.enabled }
            groupBar.addView(chip("$g ($n)", g == Hub.active.group) { Hub.selectGroup(g) }.apply {
                setOnLongClickListener {
                    if (gs.size > 1) AlertDialog.Builder(this@MainActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Apagar o grupo \"$g\"?")
                        .setMessage("As TVs dele voltam pro grupo ${gs.first { it != g }}.")
                        .setPositiveButton("Apagar") { _, _ -> Hub.removeGroup(g) }
                        .setNegativeButton("Cancelar", null).show()
                    true
                }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = d(8) })
        }
        groupBar.addView(chip("+ Grupo", false) { newGroupDialog(null) })
    }

    private fun newGroupDialog(after: ((String) -> Unit)?) {
        val input = EditText(this).apply { hint = "Ex.: Quarto, Varanda"; isSingleLine = true; setTextColor(Neon.white) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Novo grupo de TVs")
            .setMessage("Cada grupo toca uma coisa diferente ao mesmo tempo. Depois segure o dedo numa TV pra pôr ela no grupo.")
            .setView(FrameLayout(this).apply { setPadding(d(20), 0, d(20), 0); addView(input) })
            .setPositiveButton("Criar") { _, _ ->
                val n = input.text.toString().trim()
                if (!Hub.addGroup(n)) toast("Escolha um nome que ainda não existe") else after?.invoke(n)
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun pickGroup(name: String, cur: String, onPick: (String) -> Unit) {
        val gs = Hub.groups
        val labels = (gs.map { if (it == cur) "$it  ✓" else it } + "+ Novo grupo").toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Grupo da $name")
            .setItems(labels) { _, i -> if (i < gs.size) onPick(gs[i]) else newGroupDialog(onPick) }
            .setNegativeButton("Cancelar", null).show()
    }

    /** resumo dos outros grupos (tocar em um troca pra ele) */
    private fun renderOtherGroups() {
        otherGroups.removeAllViews()
        for (g in Hub.groups) {
            if (g == Hub.active.group) continue
            val s = Hub.sessionFor(g)
            val n = Hub.tvs.count { it.group == g }
            val what = when {
                Hub.live && Hub.liveGroup == g -> if (Hub.mirroring) "espelhando a tela" else "som do celular"
                s.current != null -> (if (s.playing) "tocando " else "pausado: ") + s.current!!.title
                else -> "parado"
            }
            otherGroups.addView(miniRow("Grupo $g, $n ${if (n == 1) "TV" else "TVs"}", what, R.drawable.ic_tv, { Hub.selectGroup(g) }, null))
        }
    }

    /** Wi-Fi da festa por rede: salva nome e senha pra rede em que o celular está agora (pelo IP) */
    private fun netWifiDialog() {
        val net = Party.netKey()
        if (net == null) { toast("Conecte o celular no Wi-Fi primeiro"); return }
        val cur = Party.wifiHere()
        val now = try {
            @Suppress("DEPRECATION")
            (applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager).connectionInfo?.ssid
                ?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        } catch (_: Exception) { null }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(20), d(4), d(20), 0) }
        box.addView(t("Rede de agora: IP $net.x", 13f, Neon.lilac, true))
        box.addView(t("Nome da rede", 13f, Neon.soft).apply { setPadding(0, d(10), 0, 0) })
        val name = EditText(this).apply { setText(cur?.optString("ssid")?.ifBlank { null } ?: now ?: ""); isSingleLine = true; hint = "Ex.: Casa do Gean 5G" }
        box.addView(name)
        box.addView(t("Senha", 13f, Neon.soft).apply { setPadding(0, d(10), 0, 0) })
        val pass = EditText(this).apply {
            setText(cur?.optString("pass").orEmpty())
            isSingleLine = true; hint = "Deixe vazio se a rede não tiver senha"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        }
        box.addView(pass)
        val others = Party.savedWifis().filter { it.first != net }
        box.addView(t(buildString {
            append("Fica salvo só pra essa rede. Quando o celular estiver em outra rede, a TV mostra o Wi-Fi dela; numa rede que não tem nada salvo, não aparece QR de Wi-Fi.")
            if (others.isNotEmpty()) append("\n\nOutras redes salvas: " + others.joinToString { "${it.second} (IP ${it.first}.x)" })
        }, 12f, Neon.soft).apply { setPadding(0, d(10), 0, 0) })
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Wi-Fi da festa")
            .setView(box)
            .setPositiveButton("Salvar") { _, _ ->
                Party.saveWifi(name.text.toString().trim(), pass.text.toString())
                toast("Wi-Fi salvo pra essa rede"); partyKey = ""; renderParty()
            }
            .setNeutralButton("Tirar dessa rede") { _, _ -> Party.saveWifi("", ""); partyKey = ""; renderParty() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** 🔊 volume de todas as TVs ligadas: barra, − / +, e sem som */
    private fun volumeDialog() {
        val ligadas = Hub.tvs.filter { it.enabled }
        if (ligadas.isEmpty()) { toast("Nenhuma TV conectada"); return }
        var vol = ligadas.map { it.vol }.average().toInt()
        var mudo = ligadas.all { it.muted }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(22), d(10), d(22), d(4)) }
        val num = t("$vol%", 34f, Neon.greenLight, true).apply { gravity = Gravity.CENTER }
        box.addView(num, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        box.addView(t(if (ligadas.size == 1) ligadas[0].name else "${ligadas.size} TVs juntas", 13f, Neon.soft).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val barra = SeekBar(this).apply {
            max = 100; progress = vol
            progressTintList = android.content.res.ColorStateList.valueOf(Neon.greenLight)
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        }
        fun aplica(v: Int, m: Boolean = mudo) {
            vol = v.coerceIn(0, 100); mudo = m
            Hub.tvs.forEach { if (it.enabled) it.setVol(vol, mudo) }
            num.text = if (mudo) "Sem som" else "$vol%"
            if (barra.progress != vol) barra.progress = vol
        }
        barra.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, user: Boolean) { if (user) aplica(p, false) }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        box.addView(barra, LinearLayout.LayoutParams(MATCH_PARENT, d(48)).apply { topMargin = d(10) })
        val bts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun bt(label: String, cor: Int, f: () -> Unit) = t(label, 18f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; background = tocavel(cor, 16)
            setPadding(0, d(12), 0, d(12)); setOnClickListener { f() }
        }
        bts.addView(bt("−", Neon.cardHi) { aplica(vol - 10, false) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bts.addView(bt("Mudo", Neon.red) { aplica(vol, !mudo) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = d(8); marginEnd = d(8) })
        bts.addView(bt("+", Neon.cardHi) { aplica(vol + 10, false) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        box.addView(bts, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = d(12) })
        if (mudo) num.text = "Sem som"
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Volume das TVs").setView(box).setPositiveButton("Pronto", null).show()
    }

    /** o dono coloca a própria senha do administrador */
    private fun senhaAdminDialog() {
        val campo = EditText(this).apply {
            setText(Party.pin); setSelection(text.length)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(8))
            setTextColor(Neon.white); setHintTextColor(Neon.soft); hint = "4 a 8 números"
            transformationMethod = null
        }
        val box = FrameLayout(this).apply { setPadding(d(20), d(8), d(20), 0); addView(campo) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Senha do administrador")
            .setMessage("Coloque a senha que você quer usar na página da festa (botão \"Administrador\").")
            .setView(box)
            .setPositiveButton("Salvar") { _, _ ->
                if (Party.setPin(campo.text.toString())) { toast("Senha salva"); partyKey = ""; renderParty() }
                else toast("A senha precisa ter de 4 a 8 números")
            }
            .setNegativeButton("Cancelar", null).show()
    }

    /** nome do estilo sem o desenhinho da frente */
    private fun nomeEstilo(n: String) = n.trimStart { !it.isLetter() }

    /** janela do Modo festa + a parte da festa nos Ajustes */
    private fun renderParty() {
        if (!::partyBox.isInitialized || !::ajusteFesta.isInitialized) return
        val url = Party.url()
        val key = "${Party.on}|$url|${Party.added}|${Party.group}|${Party.style}|${Party.autoDj}|${Party.limit}|${Party.pin}|${Party.limitOn}|${Party.adminOn}|${Party.wifiHere()?.optString("ssid")}|${Hub.tvLock}"
        if (key == partyKey) return
        partyKey = key
        partyBox.removeAllViews()
        partyBox.addView(t("Os amigos (no mesmo Wi-Fi) leem o QR code que aparece na TV e põem músicas e vídeos na fila, pelo celular deles. Não precisam instalar nada.", 15f, Neon.soft), lp())
        if (Party.on && url != null) {
            partyBox.addView(t("Festa ligada no grupo ${Party.group}" + if (Party.added > 0) ", ${Party.added} pedidos" else "", 15f, Neon.greenLight, true), lp(cima = 12))
            partyBox.addView(t(url, 14f, Neon.lilac), lp(cima = 2))
            val row = linha()
            row.addView(smallButton("Copiar link") {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("festa", url))
                toast("Link copiado")
            }, lp(0, WRAP_CONTENT, 1f))
            row.addView(smallButton("Compartilhar") {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "Põe sua música na festa: $url"), "Mandar o link"))
            }, lp(0, WRAP_CONTENT, 1f, antes = 10))
            partyBox.addView(row, lp(cima = 12))
            partyBox.addView(Neon.bigButton(this, "Encerrar a festa", R.drawable.ic_close) { Party.setOn(false) }.apply {
                background = tocavel(Neon.red)
            }, lp(cima = 10))
        } else {
            if (url == null) partyBox.addView(t("Conecte no Wi-Fi primeiro.", 15f, Neon.redLight), lp(cima = 10))
            partyBox.addView(Neon.bigButton(this, "Começar a festa", R.drawable.ic_festa) { Party.setOn(true) }, lp(cima = 12))
        }
        partyBox.addView(section("Estilo na TV"))
        Party.STYLES.chunked(2).forEach { par ->
            val row = linha()
            par.forEachIndexed { i, (k, nome, _) ->
                val on = Party.style == k
                val b = coluna().apply { isClickable = true; isSelected = on; setOnClickListener { Party.setStyle(k); renderParty() } }
                b.addView(View(this).apply { background = Cenas.Quadro(this@MainActivity, k, on) }, lp(h = d(94)))
                b.addView(t(nomeEstilo(nome), 14f, if (on) Neon.greenLight else Neon.white, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, lp(cima = 6))
                row.addView(b, lp(0, WRAP_CONTENT, 1f, antes = if (i > 0) 12 else 0))
            }
            partyBox.addView(row, lp(baixo = 14))
        }
        partyBox.addView(linkRow(R.drawable.ic_settings, "Senha, limite e Wi-Fi da festa", null) { folha?.dismiss(); selectTab(3) }.apply { background = tocavel(Neon.cardHi) })

        // ---- nos Ajustes
        val a = ajusteFesta
        a.removeAllViews()
        a.addView(section("Festa"))
        a.addView(linkRow(R.drawable.ic_festa, "Modo festa e estilo na TV", t(if (Party.on) "Ligado, ${nomeEstilo(Party.STYLES.firstOrNull { it.first == Party.style }?.second ?: "")}" else "Desligado", 14f, Neon.soft)) { selectSource(4) })
        a.addView(toggleRow("DJ automático", "Quando a fila acaba, escolhe a próxima sozinho", Party.autoDj) { Party.autoDj = it })
        a.addView(section("Administrador"))
        a.addView(toggleRow("Senha do administrador", "Na página da festa, quem tem a senha pula, pausa, tira músicas e não tem limite", Party.adminOn) { Party.adminOn = it })
        if (Party.adminOn) a.addView(linkRow(R.drawable.ic_star, "Minha senha", t("De 4 a 8 números", 14f, Neon.soft)) { senhaAdminDialog() })
        a.addView(toggleRow("Limite de músicas", if (Party.limitOn) "Pra ninguém tomar conta da fila" else "Cada um põe quantas quiser", Party.limitOn) { Party.limitOn = it })
        if (Party.limitOn) {
            val conta = linha()
            fun bt(s: String, fala: String, v: Int) = t(s, 22f, Neon.white, true).apply {
                gravity = Gravity.CENTER; background = tocavel(Neon.cardHi, 14); contentDescription = fala
                setOnClickListener { Party.limit = (Party.limit + v).coerceIn(1, 20) }
            }
            conta.addView(bt("−", "Diminuir", -1), lp(d(48), d(48)))
            conta.addView(t("${Party.limit}", 20f, Neon.white, true).apply { gravity = Gravity.CENTER }, lp(d(44)))
            conta.addView(bt("+", "Aumentar", 1), lp(d(48), d(48)))
            a.addView(ajusteRow("Músicas por pessoa", null, conta))
        }
        a.addView(linkRow(R.drawable.ic_wifi, "Wi-Fi da festa", t(Party.wifiHere()?.optString("ssid")?.ifBlank { null } ?: "QR na TV que conecta o convidado", 14f, Neon.soft)) { netWifiDialog() })
        a.addView(toggleRow("Travar as TVs", "Ninguém mexe no BeatTV pelo controle nem pelo toque. Destravar: aqui ou ⬆⬆⬇⬇⬅➡⬅➡ no controle", Hub.tvLock) { Hub.setTvLock(it) })
    }

    // ================================================================== fila, recentes e canais

    private fun miniRow(title: String, sub: String, ic: Int, onTap: () -> Unit, onClose: (() -> Unit)?, extra: Triple<Int, String, () -> Unit>? = null): View {
        val row = linha().apply { background = tocavel(); setPadding(d(14), d(8), d(6), d(8)); minimumHeight = d(64); setOnClickListener { onTap() } }
        row.addView(Neon.icon(this, ic, Neon.lilac, 0), lp(d(24), d(24)))
        val col = coluna().apply { setPadding(d(14), 0, d(4), 0) }
        col.addView(t(title, 15f, Neon.white, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        if (sub.isNotBlank()) col.addView(t(sub, 14f, Neon.soft).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        row.addView(col, lp(0, WRAP_CONTENT, 1f))
        if (extra != null) row.addView(Neon.icon(this, extra.first, Neon.soft, 12) { extra.third() }.apply { contentDescription = extra.second }, lp(d(46), d(46)))
        if (onClose != null) row.addView(Neon.icon(this, R.drawable.ic_close, Neon.soft, 12) { onClose() }.apply { contentDescription = "Tirar $title" }, lp(d(46), d(46)))
        row.layoutParams = lp(baixo = 8)
        return row
    }

    private fun deOnde(it: Hub.Item) = when {
        it.kind == "youtube" -> "YouTube"
        it.url.startsWith("file:") -> "Música da festa"
        it.uri != null -> "Do celular"
        else -> (it.mime?.uppercase() ?: "Link") + if (it.proxy) ", pelo celular" else ""
    }

    private fun renderQueue() {
        if (!::queueBox.isInitialized) return
        fun salvar(it: Hub.Item) { val s = Library.Song.from(it); if (s != null) pickPlaylist(s) else toast("Esse não dá pra salvar na playlist") }
        agoraBox.removeAllViews()
        val cur = Hub.current
        when {
            cur != null -> agoraBox.addView(miniRow(cur.title, (if (cur.by != null) "Pedido por ${cur.by}, " else "") + deOnde(cur),
                if (Hub.playing) R.drawable.ic_bars else R.drawable.ic_pause, { irParaTv() }, null, Triple(R.drawable.ic_star, "Salvar na playlist") { salvar(cur) }))
            Hub.live && Hub.liveGroup == Hub.active.group -> agoraBox.addView(miniRow(if (Hub.mirroring) "Tela do celular" else "Som do celular", "Ao vivo", R.drawable.ic_cast, { irParaTv() }, null))
            else -> agoraBox.addView(t("Nada tocando.", 15f, Neon.soft))
        }
        queueBox.removeAllViews()
        val q = Hub.queue.toList()
        queueBox.addView(section(if (q.isEmpty()) "Depois vem" else "Depois vem (${q.size})", if (q.isEmpty()) null else t("Limpar", 15f, Neon.lilac, true).apply {
            gravity = Gravity.CENTER; minHeight = d(44); setPadding(d(12), 0, d(4), 0); setOnClickListener { Hub.clearQueue() }
        }))
        if (q.isEmpty()) queueBox.addView(t("A fila está vazia. Peça uma música ou escolha uma playlist.", 15f, Neon.soft))
        q.forEachIndexed { i, it ->
            queueBox.addView(miniRow(it.title, (if (it.by != null) "Pedido por ${it.by}, " else "") + deOnde(it), R.drawable.ic_play,
                { Hub.playQueued(i) }, { Hub.removeQueued(i) }, Triple(R.drawable.ic_star, "Salvar na playlist") { salvar(it) }).apply {
                setOnLongClickListener { _ -> salvar(it); true }
            })
        }
    }

    // ================================================================== PLAYLISTS

    private fun renderLibrary() {
        if (!::libraryBox.isInitialized) return
        val lists = Library.playlists()
        val top = Library.mostPlayed()
        val cur = Hub.current?.let { Library.Song.from(it) }
        val key = lists.joinToString { it.name + it.songs.size } + "|" + top.size + "|" + (cur?.key ?: "")
        if (key == libraryKey) return
        libraryKey = key
        libraryBox.removeAllViews()
        libraryBox.addView(section("Minhas playlists"))
        libraryBox.addView(miniRow("Mais tocadas",
            if (top.isEmpty()) "As que mais tocarem aparecem aqui" else "${top.size} músicas, a primeira tocou ${top.first().times}x",
            R.drawable.ic_history, { showPlaylist(null) }, null))
        for (p in lists) {
            libraryBox.addView(miniRow(p.name, "${p.songs.size} música" + (if (p.songs.size == 1) "" else "s"),
                R.drawable.ic_music, { showPlaylist(p.name) }, null, Triple(R.drawable.ic_more, "Opções da playlist ${p.name}") { playlistOptions(p.name) }).apply {
                setOnLongClickListener { playlistOptions(p.name); true }
            })
        }
        libraryBox.addView(Neon.bigButton(this, "Nova playlist", null) { newPlaylist(null) }, lp(cima = 6))
        if (cur != null) libraryBox.addView(smallButton("Salvar a que está tocando") { pickPlaylist(cur) }, lp(cima = 10))
    }

    /** escolhe em qual playlist salvar a música (ou cria uma nova) */
    private fun pickPlaylist(song: Library.Song) {
        val lists = Library.playlists()
        val names = lists.map { "🎵 ${it.name}" } + "➕ Nova playlist…"
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Salvar “${DjIa.speakable(song.title)}” em…")
            .setItems(names.toTypedArray()) { _, i ->
                if (i == lists.size) newPlaylist(song)
                else toast(if (Library.add(lists[i].name, song)) "Salva em ${lists[i].name}" else "Já estava em ${lists[i].name}")
                libraryKey = ""; renderLibrary()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askName(title: String, initial: String, ok: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(initial); hint = "Ex.: Sertanejo, Festa, Pra dormir"; isSingleLine = true
            setSelection(text.length)
        }
        val box = FrameLayout(this).apply { setPadding(d(20), d(8), d(20), 0); addView(input) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setView(box)
            .setPositiveButton("Salvar") { _, _ -> input.text.toString().trim().take(40).takeIf { it.isNotEmpty() }?.let(ok) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** cria uma playlist (e já põe a música nela, se veio uma) */
    private fun newPlaylist(song: Library.Song?) = askName("Nova playlist", "") { name ->
        if (!Library.create(name)) { toast("Já tem uma playlist chamada $name") }
        if (song != null) Library.add(name, song)
        toast(if (song != null) "Salva em $name" else "Playlist $name criada")
        libraryKey = ""; renderLibrary()
    }

    private fun playlistOptions(name: String) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(name)
            .setItems(arrayOf("✏️ Mudar o nome", "🗑️ Apagar a playlist")) { _, i ->
                if (i == 0) askName("Mudar o nome", name) { n ->
                    if (!Library.rename(name, n)) toast("Já tem uma playlist chamada $n")
                    libraryKey = ""; renderLibrary()
                } else AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setMessage("Apagar a playlist $name? As músicas não somem do celular.")
                    .setPositiveButton("Apagar") { _, _ -> Library.delete(name); libraryKey = ""; renderLibrary() }
                    .setNegativeButton("Cancelar", null).show()
            }
            .show()
    }

    /** abre uma playlist (ou as Mais tocadas, se [name] for null) */
    private fun showPlaylist(name: String?) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(16), d(4), d(16), d(8)) }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        box.addView(actions, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = d(10) })
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(ScrollView(this).apply { addView(rows) },
            LinearLayout.LayoutParams(MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.55).toInt()))
        var dlg: AlertDialog? = null
        fun songs(): List<Library.Song> = if (name == null) Library.mostPlayed().map { it.song } else Library.playlist(name)?.songs ?: emptyList()
        fun pill(label: String, main: Boolean, f: () -> Unit) = t(label, 14f, if (main) Color.WHITE else Neon.lilac, true).apply {
            gravity = Gravity.CENTER
            background = if (main) Neon.cardBg(this@MainActivity, Neon.purple, 20) else Neon.cardBg(this@MainActivity, Neon.cardHi, 20, Neon.stroke, 1)
            setPadding(d(10), d(10), d(10), d(10))
            setOnClickListener { f() }
        }
        fun go(shuffle: Boolean, append: Boolean) {
            val l = songs()
            if (l.isEmpty()) { toast("A playlist está vazia"); return }
            Library.play(l, shuffle, append)
            toast(when { append -> "${l.size} músicas na fila"; shuffle -> "Tocando misturado"; else -> "Tocando ${name ?: "as mais tocadas"}" })
            dlg?.dismiss()
            if (!append && !Party.on) irParaTv()
        }
        actions.addView(pill("▶ Tocar", true) { go(false, false) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        actions.addView(pill("🔀 Misturar", false) { go(true, false) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = d(6) })
        actions.addView(pill("+ Fila", false) { go(false, true) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = d(6) })

        fun render() {
            rows.removeAllViews()
            if (name == null) {
                val top = Library.mostPlayed()
                if (top.isEmpty()) rows.addView(t("Ainda não tocou nada. Conforme as músicas forem tocando, as que mais tocarem aparecem aqui.", 14f, Neon.soft))
                top.forEachIndexed { i, pl ->
                    val row = miniRow("${i + 1}. ${pl.song.title}", "tocou ${pl.times}x" + if (pl.song.kind == "youtube") " · YouTube" else " · do celular",
                        R.drawable.ic_play, { Hub.playItem(pl.song.toItem()); dlg?.dismiss(); irParaTv() },
                        { Library.forgetPlayed(pl.song); render(); libraryKey = "" })
                    (row as LinearLayout).addView(t("+ Lista", 13f, Neon.lilac, true).apply {
                        setPadding(d(8), d(8), d(6), d(8)); setOnClickListener { pickPlaylist(pl.song) }
                    }, 1.coerceAtMost(row.childCount).let { row.childCount - 1 })
                    rows.addView(row)
                }
            } else {
                val l = songs()
                if (l.isEmpty()) rows.addView(t("Playlist vazia. Pra pôr música: segure o dedo numa música da busca do DJ ou toque na estrela dela em Músicas.", 14f, Neon.soft))
                l.forEachIndexed { i, sg ->
                    rows.addView(miniRow("${i + 1}. ${sg.title}", if (sg.kind == "youtube") "YouTube" else "Do celular", R.drawable.ic_play,
                        { Hub.playItem(sg.toItem()); dlg?.dismiss(); irParaTv() },
                        { Library.removeAt(name, i); render(); libraryKey = "" }))
                }
            }
        }
        render()
        dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (name == null) "🔥 Mais tocadas" else "🎵 $name")
            .setView(box)
            .setPositiveButton("Fechar", null)
            .apply { if (name != null) setNeutralButton("Opções") { _, _ -> playlistOptions(name) } }
            .setOnDismissListener { renderLibrary() }
            .show()
    }

    private var recentsKey = ""
    private fun renderRecents() {
        if (!::recentBox.isInitialized) return
        val list = Hub.recents().take(5)
        val key = list.joinToString { it.url + it.pos / 10000 }
        if (key == recentsKey) return
        recentsKey = key
        recentBox.removeAllViews()
        if (list.isEmpty()) return
        recentBox.addView(section("Continuar assistindo"))
        for (r in list) {
            val sub = when {
                r.kind == "iptv" -> "Abrir a lista de canais"
                r.pos > 10_000 && (r.dur == 0L || r.pos < r.dur - 20_000) ->
                    (if (r.kind == "youtube") "YouTube · " else "") + "parou em ${fmt(r.pos)}" + (if (r.dur > 0) " de ${fmt(r.dur)}" else "")
                r.kind == "youtube" -> "YouTube"
                else -> "Assistir de novo"
            }
            val row = miniRow(r.title, sub, if (r.kind == "iptv") R.drawable.ic_tv else R.drawable.ic_history,
                { Hub.playRecent(r); if (r.kind != "iptv") irParaTv() }, { Hub.removeRecent(r.url) })
            row.setOnLongClickListener { Hub.playRecent(r, fromStart = true); irParaTv(); toast("Do começo"); true }
            recentBox.addView(row)
        }
    }

    /** lista de canais (IPTV): procurar, tocar ou pôr na fila */
    private fun showChannels(url: String, list: List<Iptv.Channel>) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(16), d(4), d(16), d(8)) }
        val search = EditText(this).apply {
            hint = "Procurar canal ou grupo"; isSingleLine = true
            setHintTextColor(Neon.soft); setTextColor(Neon.white)
            background = Neon.cardBg(this@MainActivity, Neon.bgTop, 14, Neon.stroke, 2)
            setPadding(d(12), d(10), d(12), d(10))
        }
        box.addView(search, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = d(8) })
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(rows) }
        box.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.55).toInt()))
        var dlg: AlertDialog? = null
        fun render(q: String) {
            rows.removeAllViews()
            val f = list.filter { q.isBlank() || it.name.contains(q, true) || (it.group?.contains(q, true) == true) }
            for (ch in f.take(300)) {
                val row = miniRow(ch.name, ch.group ?: "", R.drawable.ic_tv, {
                    Hub.playItem(Iptv.toItem(ch)); dlg?.dismiss(); irParaTv()
                }, null)
                (row as LinearLayout).addView(t("+ Fila", 13f, Neon.lilac, true).apply {
                    setPadding(d(10), d(8), d(10), d(8))
                    setOnClickListener { Hub.enqueue(Iptv.toItem(ch)); toast("Na fila: ${ch.name}") }
                })
                rows.addView(row)
            }
            if (f.size > 300) rows.addView(t("Mostrando 300 de ${f.size}. Procure pelo nome pra achar os outros.", 12f, Neon.soft))
            if (f.isEmpty()) rows.addView(t("Nenhum canal com esse nome.", 13f, Neon.soft))
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { render(e?.toString() ?: "") }
            override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
        })
        render("")
        dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Canais (${list.size})")
            .setView(box)
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun updateProgress() {
        if (!::seek.isInitialized) return
        val cur = Hub.current
        tempoRow.visibility = if (cur != null) View.VISIBLE else View.GONE
        if (cur == null) return
        val pos = Hub.position()
        val dur = cur.durMs
        seek.max = (dur / 1000).toInt().coerceAtLeast(1)
        seek.isEnabled = dur > 0
        if (!dragging) {
            seek.progress = (pos / 1000).toInt()
            timeText.text = if (dur > 0) "${fmt(pos)} / ${fmt(dur)}" else fmt(pos)
        }
    }

    private fun loadThumb(url: String) {
        thread(isDaemon = true) {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 8000
                val bytes = c.inputStream.use { it.readBytes() }
                val bmp: Bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@thread
                ui.post { if (thumbUrl == url) tvView.capa = bmp }
            } catch (_: Exception) {}
        }
    }

    private fun wifiStatus(): Pair<Boolean, String> {
        var ip: String? = null
        var hotspot = false
        try {
            for (ni in NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (a in ni.inetAddresses) {
                    if (a is java.net.Inet4Address && a.isSiteLocalAddress) {
                        if (ni.name.startsWith("wlan")) ip = a.hostAddress
                        if (ni.name.startsWith("ap") || ni.name.startsWith("swlan") || ni.name.contains("softap")) { hotspot = true; ip = ip ?: a.hostAddress }
                    }
                }
            }
        } catch (_: Exception) {}
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = if (Build.VERSION.SDK_INT >= 23) cm.getNetworkCapabilities(cm.activeNetwork) else null
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true || (ip != null && !hotspot)
        return when {
            onWifi -> true to "IP do celular: ${ip ?: "—"}"
            hotspot -> true to "Roteador do celular ligado"
            else -> false to "Conecte no mesmo Wi-Fi das TVs"
        }
    }

    private fun versionName() = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Exception) { "" }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun info(title: String, msg: String) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setMessage(msg).setPositiveButton("OK", null).show()
    }

    // ================================================================== caixa de som Bluetooth

    private fun openSpeaker(tv: Hub.TvConn) {
        speakerDlg = SpeakerDialog(this, tv).also { it.show() }
    }

    private fun pickSpeakerTv() {
        val list = Hub.tvs.toList()
        when (list.size) {
            0 -> toast("Nenhuma TV conectada. Abra o BeatTV na TV.")
            1 -> openSpeaker(list[0])
            else -> AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Qual TV?")
                .setItems(list.map { it.name }.toTypedArray()) { _, i -> openSpeaker(list[i]) }
                .setNegativeButton("Cancelar", null).show()
        }
    }

    // ================================================================== sincronizar pelo microfone

    private var micBody: LinearLayout? = null
    private var micStatus = ""
    private val micResult = HashMap<String, String>()

    private fun showMicSync() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        if (Hub.tvs.isEmpty()) { toast("Nenhuma TV conectada. Abra o BeatTV nas TVs."); return }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(20), d(6), d(20), d(10)) }
        micBody = body
        renderMic()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Sincronizar pelo microfone")
            .setView(ScrollView(this).apply { addView(body) })
            .setPositiveButton("Fechar", null)
            .setOnDismissListener { micBody = null }
            .show()
    }

    private fun renderMic() {
        val body = micBody ?: return
        body.removeAllViews()
        fun lp(top: Int = 0) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = d(top) }
        body.addView(t("O celular escuta as TVs e acerta o atraso de cada uma sozinho. Cada TV apita num tom diferente.", 14f, Neon.soft))
        body.addView(t("Antes: aumente o volume das TVs e deixe o ambiente quieto.", 13f, Neon.soft), lp(8))

        body.addView(t("Todas de uma vez", 15f, Neon.white, true), lp(16))
        body.addView(t("Fique no meio, mais ou menos na mesma distância de cada TV ou caixa, com o celular parado.", 13f, Neon.soft), lp(2))
        body.addView(Neon.bigButton(this, if (MicSync.running) "Escutando…" else "Sincronizar todas", R.drawable.ic_wifi) {
            if (!MicSync.running) startMic(syncables())
        }, lp(10))

        body.addView(t("Uma por vez", 15f, Neon.white, true), lp(18))
        body.addView(t("Chegue pertinho de uma TV (ou da caixa dela) e toque em Medir. Depois vá na próxima.", 13f, Neon.soft), lp(2))
        for (tv in syncables()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = Neon.cardBg(this@MainActivity, Neon.card, 14, Neon.stroke, 1)
                setPadding(d(12), d(10), d(8), d(10))
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(t(tv.name, 15f, Neon.white, true))
            col.addView(t(micResult[tv.name] ?: "ajuste atual: ${tv.adj} ms", 12f, Neon.soft))
            row.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            row.addView(t("Medir", 13f, Color.WHITE, true).apply {
                background = Neon.buttonBg(this@MainActivity, 16); setPadding(d(14), d(8), d(14), d(8))
                setOnClickListener { if (!MicSync.running) startMic(listOf(tv)) }
            })
            body.addView(row, lp(8))
        }
        if (micStatus.isNotBlank()) {
            body.addView(t(micStatus, 14f, Neon.greenLight, true).apply {
                background = Neon.cardBg(this@MainActivity, Neon.cardHi, 12)
                setPadding(d(12), d(10), d(12), d(10))
            }, lp(14))
        }
        body.addView(t("Zerar medições", 13f, Neon.lilac, true).apply {
            setPadding(0, d(14), 0, d(4))
            setOnClickListener { MicSync.forget(); micResult.clear(); micStatus = "Medições zeradas."; renderMic() }
        })
    }

    /** TVs + o celular (quando ele está tocando junto) */
    private fun syncables(): List<Hub.Syncable> =
        Hub.groupTvs().toList<Hub.Syncable>() + listOfNotNull(PhoneSpeaker.takeIf { it.enabled })

    private fun startMic(list: List<Hub.Syncable>) {
        if (Hub.playing) Hub.togglePlay() // pausa pra música não atrapalhar
        micStatus = "Prepare-se… as TVs vão apitar"
        renderMic()
        val before = list.associateWith { it.adj }
        MicSync.run(list, progress = { micStatus = it; renderMic() }) { res ->
            var heard = 0
            for ((tv, e) in res) {
                if (e == null) { micResult[tv.name] = "não ouvi o apito (aumente o volume ou chegue mais perto)"; continue }
                heard++
                val diff = tv.adj - (before[tv] ?: tv.adj)
                micResult[tv.name] = when {
                    MicSync.measured.size < 2 -> "medida ok · agora meça outra TV pra comparar"
                    diff == 0 -> "já estava certinha ✓"
                    diff < 0 -> "estava atrasada ${-diff} ms → corrigido ✓"
                    else -> "estava adiantada $diff ms → corrigido ✓"
                }
            }
            // as outras TVs também podem ter sido corrigidas (alinhadas com a nova)
            for (tv in syncables()) if (tv !in res.keys && MicSync.measured.containsKey(tv.name)) micResult[tv.name] = "ajuste: ${tv.adj} ms"
            micStatus = when {
                heard == 0 -> "Não ouvi nenhum apito. Aumente o volume das TVs e tente de novo."
                MicSync.measured.size < 2 -> "Pronto! Agora meça outra TV."
                else -> "Pronto! As TVs foram alinhadas."
            }
            renderMic()
            refresh()
        }
    }

    // ================================================================== atraso das TVs

    private fun adjustDialog(only: Hub.Syncable? = null) {
        val list = only?.let { listOf(it) } ?: syncables()
        if (list.isEmpty()) { toast("Nenhuma TV conectada"); return }
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(20), d(10), d(20), d(4)) }
        c.addView(t("Se uma TV estiver adiantada, toque em + (ela espera mais). Se estiver atrasada, toque em −.", 13f, Neon.soft))
        for (tv in list) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, d(12), 0, 0) }
            row.addView(t(tv.name, 15f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            val v = t("${tv.adj} ms", 14f, Neon.lilac).apply { gravity = Gravity.CENTER }
            row.addView(smallButton("−") { tv.changeAdj(-20); v.text = "${tv.adj} ms" }, LinearLayout.LayoutParams(d(48), WRAP_CONTENT))
            row.addView(v, LinearLayout.LayoutParams(d(76), WRAP_CONTENT))
            row.addView(smallButton("+") { tv.changeAdj(20); v.text = "${tv.adj} ms" }, LinearLayout.LayoutParams(d(48), WRAP_CONTENT))
            c.addView(row)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Ajustar atraso").setView(c).setPositiveButton("Pronto", null).show()
    }

    // ================================================================== abertura

    private fun showSplash() {
        val s = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Neon.bgTop, Neon.bgMid, Neon.bgTop))
            isClickable = true
        }
        s.addView(ImageView(this).apply { setImageResource(R.drawable.logo) }, LinearLayout.LayoutParams(d(170), d(170)))
        s.addView(Neon.brand(this, "Beat", "Play", 42f).apply { gravity = Gravity.CENTER; setPadding(0, d(22), 0, d(6)) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        s.addView(t("Transmita para várias TVs\nao mesmo tempo", 18f, Neon.soft).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val tag = android.text.SpannableStringBuilder("Conecte • ").apply {
            val a = length; append("Transmita • Aproveite")
            setSpan(android.text.style.ForegroundColorSpan(Neon.lilac), a, length, 0)
        }
        s.addView(t(tag, 16f, Neon.white, true).apply { gravity = Gravity.CENTER; setPadding(0, d(40), 0, 0) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(s, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        ui.postDelayed({
            s.animate().alpha(0f).setDuration(350).withEndAction { root.removeView(s) }.start()
        }, 1300)
    }

    // ================================================================== atualização

    private fun refreshUpdate() {
        if (!::updateBar.isInitialized) return
        val r = Updater.release
        if (Updater.message.isNotEmpty()) { toast(Updater.message); Updater.clearMessage() }
        when (Updater.stage) {
            Updater.Stage.IDLE -> { updateBar.visibility = View.GONE; return }
            Updater.Stage.AVAILABLE -> {
                updateText.text = "Nova versão disponível (${r?.version})"; updateBtn.text = "Atualizar"; updateBtn.visibility = View.VISIBLE
            }
            Updater.Stage.DOWNLOADING -> {
                updateText.text = "Baixando atualização… ${Updater.percent}%"; updateBtn.visibility = View.GONE
            }
            Updater.Stage.READY -> {
                updateText.text = "Atualização pronta"; updateBtn.text = "Instalar"; updateBtn.visibility = View.VISIBLE
                if (autoUpdate() && !askedInstall) { askedInstall = true; onUpdateClick() }
            }
            Updater.Stage.INSTALLING -> { updateText.text = "Instalando…"; updateBtn.visibility = View.GONE }
            Updater.Stage.ERROR -> { updateText.text = "A atualização falhou"; updateBtn.text = "Tentar de novo"; updateBtn.visibility = View.VISIBLE }
        }
        updateBar.visibility = View.VISIBLE
    }

    private var askedInstall = false

    private fun onUpdateClick() {
        if (Updater.needsPermission(this)) {
            info("Falta uma permissão",
                "Pra atualizar sozinho, o Android precisa que você libere \"Instalar apps desconhecidos\" pro BeatPlay. " +
                    "Na próxima tela, ligue a chave e volte.")
            Updater.openPermissionScreen(this)
            return
        }
        when (Updater.stage) {
            Updater.Stage.READY -> Updater.install(this)
            else -> Updater.download(this, thenInstall = true)
        }
    }

    // ================================================================== arquivos

    private fun pickMedia() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try { startActivityForResult(i, REQ_PICK) } catch (_: Exception) { toast("Não achei o seletor de arquivos") }
    }

    // ================================================================== caixinha

    private fun toggleMirror() {
        if (Hub.mirroring) { CaptureService.stop(this); return }
        if (Hub.caixinha) CaptureService.stop(this)
        wantMirror = true
        // o som junto precisa da permissão de áudio (Android 10+); sem ela espelha só a imagem
        if (Build.VERSION.SDK_INT >= 29 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO)
            return
        }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION)
    }

    private fun toggleCaixinha() {
        wantMirror = false
        if (Hub.caixinha) { CaptureService.stop(this); return }
        if (Build.VERSION.SDK_INT < 29) { toast("O som do celular precisa de Android 10 ou mais novo"); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO)
            return
        }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) showMicSync()
            else toast("Sem o microfone não dá pra escutar as TVs")
        }
        if (requestCode == REQ_AUDIO) {
            val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            if (wantMirror) {
                if (!ok) toast("Sem a permissão de áudio a tela vai sem som")
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION)
            } else if (ok) toggleCaixinha()
            else toast("Sem a permissão de áudio não dá pra pegar o som")
        }
    }

    // ================================================================== DJ da Festa

    private var aiInput: android.widget.EditText? = null

    /** pede música por voz ou texto: ela procura e toca */
    private fun showAi(start: String = "") {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(20), d(4), d(20), 0) }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val bubble = t("E aí! Qual música você quer ouvir?", 16f, Neon.white, true).apply {
            background = Neon.cardBg(this@MainActivity, Neon.cardHi, 16, Neon.stroke, 1)
            setPadding(d(12), d(10), d(12), d(10))
        }
        head.addView(bubble, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        box.addView(head)
        fun reply(text: String) { bubble.text = text }

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, d(12), 0, 0) }
        val input = android.widget.EditText(this).apply {
            hint = "Ex.: toca Evidências do Chitãozinho"; setText(start); textSize = 16f; setSingleLine()
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        aiInput = input
        row.addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "🎤"; textSize = 22f; gravity = Gravity.CENTER
            background = Neon.circle(Neon.cardHi, Neon.stroke, d(1))
            contentDescription = "Falar o pedido"
            setOnClickListener { listenAi() }
        }, LinearLayout.LayoutParams(d(48), d(48)).apply { leftMargin = d(8) })
        box.addView(row)
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, d(6), 0, 0) }
        box.addView(results)

        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("DJ da Festa")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton("Procurar", null)
            .setNegativeButton("Fechar", null)
            .create()
        var pick: (MusicAi.Found) -> Unit = {}
        fun go() {
            val q = input.text.toString().trim()
            if (q.isEmpty()) { reply("Fala qual música você quer!"); return }
            bubble.text = "Procurando “$q”…"
            dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = false
            Thread {
                val list = try { MusicAi.findAll(q) } catch (_: Exception) { emptyList() }
                runOnUiThread {
                    dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
                    results.removeAllViews()
                    if (list.isEmpty()) { reply("Não achei essa. Tenta falar o nome do cantor junto!"); return@runOnUiThread }
                    reply("Achei essas! Toca na que você quer.")
                    list.forEach { f -> results.addView(resultRow(f) { pick(f) }.apply {
                        setOnLongClickListener { Library.Song.from(MusicAi.toItem(f))?.let { s -> pickPlaylist(s) }; true }
                    }) }
                }
            }.start()
        }
        fun pickImpl(f: MusicAi.Found) {
            val item = MusicAi.toItem(f)
            val g = if (Party.on) Party.group else null
            val ses = g?.let { Hub.sessionFor(it) }
            val busy = if (ses != null) ses.current != null else Hub.current != null
            val pos = (ses?.queue?.size ?: Hub.queue.size) + 1
            if (g != null) Hub.enqueueIn(g, item) else Hub.enqueue(item)
            val name = DjIa.speakable(f.title)
            results.removeAllViews()
            input.setText("")
            reply(if (busy) "Boa escolha! $name. Coloquei na fila, é a número $pos." else "Boa escolha! $name. Vai tocar agora!")
        }
        pick = ::pickImpl
        input.setOnEditorActionListener { _, _, _ -> go(); true }
        dlg.setOnShowListener { dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { go() } }
        dlg.setOnDismissListener { aiInput = null }
        dlg.show()
        if (start.isNotEmpty()) go()
    }

    /** uma linha da lista: capa, nome, canal e duração */
    private fun resultRow(f: MusicAi.Found, onPick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(6), d(6), d(10), d(6))
            background = Neon.cardBg(this@MainActivity, Neon.cardHi, 14, Neon.stroke, 1)
            isClickable = true; isFocusable = true
            setOnClickListener { onPick() }
        }
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFFE2E8F0.toInt())
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, d(10).toFloat()) }
            }
        }
        row.addView(img, LinearLayout.LayoutParams(d(112), d(63)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(10), 0, d(6), 0) }
        col.addView(t(f.title, 14f, Neon.white, true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
        col.addView(t((if (f.channel.isNotBlank()) f.channel + " · " else "") + MusicAi.minutes(f.durMs), 12f, Neon.soft).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        row.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "+"; textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = Neon.circle(Neon.blue, Neon.blue, 0)
        }, LinearLayout.LayoutParams(d(36), d(36)))
        val cover = MusicAi.cover(f.id)
        thread(isDaemon = true) {
            try {
                val c = URL(cover.replace("hqdefault", "mqdefault")).openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 8000
                val bytes = c.inputStream.use { it.readBytes() }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@thread
                ui.post { img.setImageBitmap(bmp) }
            } catch (_: Exception) {}
        }
        return row.apply { layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = d(8) } }
    }

    /** abre o reconhecimento de voz do Google (sem precisar de permissão) */
    private fun listenAi() {
        val i = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Qual música?")
        try { startActivityForResult(i, REQ_VOICE) } catch (_: Exception) { toast("Esse celular não tem reconhecimento de voz. Digita o nome.") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VOICE && resultCode == RESULT_OK) {
            val said = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!said.isNullOrBlank()) {
                val box = aiInput
                if (box != null) { box.setText(said); box.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) }
                else showAi(said)
            }
            return
        }
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null) {
            val uris = mutableListOf<Uri>()
            data.clipData?.let { c -> for (k in 0 until c.itemCount) uris += c.getItemAt(k).uri }
            data.data?.let { if (it !in uris) uris += it }
            for (u in uris) try {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            Hub.addTracks(uris)
        }
        if (requestCode == REQ_PROJECTION) {
            if (resultCode == RESULT_OK && data != null && (wantMirror || Build.VERSION.SDK_INT >= 29)) {
                Hub.lastError = null
                CaptureService.start(this, resultCode, data, mirror = wantMirror)
                irParaTv()
            } else toast(if (wantMirror) "Precisa da sua permissão pra espelhar a tela" else "Precisa da sua permissão pra pegar o som")
        }
    }

    companion object {
        const val REQ_PICK = 1
        const val REQ_AUDIO = 2
        const val REQ_PROJECTION = 3
        const val REQ_MIC = 4
        const val REQ_VOICE = 5
        const val EXTRA_MODE = "mode"
        const val EXTRA_CONTROL = "control"
    }
}
