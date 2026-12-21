package com.couchframe.tv

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.load
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

@UnstableApi
class MainActivity : Activity() {
    private lateinit var catalog: Catalog
    private lateinit var root: FrameLayout
    private var player: ExoPlayer? = null
    private var active: JSONObject? = null
    private var browser: WebView? = null
    private var pairing: PhoneInbox? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private var filter = "Todos"
    private val bg = Color.rgb(9,9,11)
    private val panel = Color.rgb(36,36,43)
    private val accent = Color.rgb(224,59,75)
    private val tick = object : Runnable {
        override fun run() {
            persistPlayback()
            if (player != null) ui.postDelayed(this, 5000)
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        File(cacheDir,"stream").deleteRecursively() // remove old beta media cache
        File(cacheDir,"updates").deleteRecursively()
        catalog = Catalog(this)
        root = FrameLayout(this).apply { setBackgroundColor(bg) }
        setContentView(root)
        home()
    }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(text: String, size: Float = 16f) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(Color.WHITE)
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun button(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text; isAllCaps = false; setTextColor(Color.WHITE); textSize = 15f
        isFocusable = true
        setPadding(dp(14),dp(8),dp(14),dp(8))
        setBackgroundColor(panel)
        setOnFocusChangeListener { _, focused -> setBackgroundColor(if (focused) accent else panel) }
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-2,-2).apply { setMargins(dp(3),dp(3),dp(3),dp(3)) }
    }
    private fun screen(view: View) { root.removeAllViews(); root.addView(view, FrameLayout.LayoutParams(-1,-1)) }
    private fun arr(o: JSONObject?, key: String): List<JSONObject> {
        val a = o?.optJSONArray(key) ?: JSONArray()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }
    private fun movieTitle(m: JSONObject) = m.optString("title", "Sem título")
    private fun genres(m: JSONObject) = arr(m.optJSONObject("meta"),"genres").map { it.optString("name") }
    private fun collection(m: JSONObject) = m.optJSONObject("meta")?.optJSONObject("belongs_to_collection")?.optString("name").orEmpty()
    private fun people(m: JSONObject) = m.optJSONObject("meta")?.optJSONObject("credits")
    private fun personNames(m: JSONObject) = (arr(people(m),"cast").take(15) +
        arr(people(m),"crew").filter { it.optString("job") == "Director" }).map { it.optString("name") }
    private fun home() {
        val outer = column().apply { setPadding(dp(28),dp(18),dp(28),dp(12)) }
        val nav = row()
        nav.addView(label("FrameXTV",30f).apply { setTypeface(null,Typeface.BOLD); setTextColor(accent) },
            LinearLayout.LayoutParams(0,-2,1f))
        nav.addView(button("+ Adicionar") { addMenu() })
        nav.addView(button("Categorias") { categories() })
        nav.addView(button("Buscar") { input("Buscar na biblioteca") { filter = "Busca: $it"; home() } })
        nav.addView(button("Configurações") { settings() })
        outer.addView(nav)
        outer.addView(label(if (filter=="Todos") "Minha biblioteca" else filter,24f))
        val scroll = ScrollView(this)
        val list = column()
        val movies = catalog.movies.filter { m -> when {
            filter == "Todos" -> true
            filter == "Favoritos" -> m.optBoolean("favorite")
            filter == "Histórico" -> m.optLong("watched") > 0
            filter == "Continuar assistindo" -> m.optLong("position") > 0
            filter == "4K" -> m.optInt("height") >= 2160
            filter.startsWith("Busca: ") -> (movieTitle(m) + " " + personNames(m).joinToString()).contains(filter.removePrefix("Busca: "),true)
            else -> filter in genres(m) || filter == collection(m) || filter in personNames(m)
        } }.let { if (filter=="Histórico") it.sortedByDescending { m -> m.optLong("watched") } else it }
        fun shelf(title: String, items: List<JSONObject>) {
            if (items.isEmpty()) return
            list.addView(label(title,19f).apply { setPadding(0,dp(10),0,dp(5)) })
            val h = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val r = row()
            items.forEach { m ->
                val card = column().apply {
                    isFocusable = true; isClickable = true; setBackgroundColor(panel)
                    setPadding(dp(5),dp(5),dp(5),dp(5))
                    setOnFocusChangeListener { _, focus -> setBackgroundColor(if(focus) accent else panel) }
                    setOnClickListener { details(m) }
                    contentDescription = movieTitle(m)
                }
                val poster = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(panel) }
                val path = m.optJSONObject("meta")?.optString("poster_path").orEmpty()
                if (path.startsWith("/")) poster.load("https://image.tmdb.org/t/p/w342$path") { size(342,513) }
                else poster.setImageResource(android.R.drawable.ic_media_play)
                card.addView(poster,LinearLayout.LayoutParams(-1,dp(160)))
                card.addView(label(movieTitle(m),14f).apply { maxLines = 2 })
                val hgt = m.optInt("height")
                val progress = m.optLong("position")
                val duration = m.optLong("duration")
                if (hgt > 0) card.addView(label("${hgt}p",12f))
                if (progress > 0 && duration > 0) card.addView(ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply {
                    max=100; this.progress=(progress * 100 / duration).coerceIn(0,100).toInt()
                })
                r.addView(card,LinearLayout.LayoutParams(dp(116),dp(226)).apply { setMargins(dp(3),0,dp(7),0) })
            }
            h.addView(r); list.addView(h)
        }
        if (filter=="Todos") {
            shelf("Continuar assistindo",movies.filter { it.optLong("position") > 0 }.sortedByDescending { it.optLong("watched") }.take(15))
            shelf("Adicionados recentemente",movies.take(30))
            movies.drop(30).chunked(30).forEachIndexed { i, chunk -> shelf("Mais filmes • ${i+1}",chunk) }
            movies.flatMap(::genres).distinct().take(8).forEach { g -> shelf(g,movies.filter { g in genres(it) }.take(15)) }
        } else shelf(filter,movies)
        if (movies.isEmpty()) list.addView(label("Nenhum filme nesta categoria. Use + Adicionar para inserir um vídeo autorizado."))
        scroll.addView(list); outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        outer.addView(label("Metadados: TMDB • Este produto usa a API TMDB, mas não é endossado nem certificado pelo TMDB.",11f))
        screen(outer); nav.getChildAt(1).requestFocus()
    }
    private fun categories() {
        val options = (listOf("Todos","Continuar assistindo","Favoritos","Histórico","4K") +
            catalog.movies.flatMap(::genres) + catalog.movies.map(::collection).filter { it.isNotBlank() }).distinct()
        AlertDialog.Builder(this).setTitle("Categorias").setItems(options.toTypedArray()) { _, n -> filter=options[n]; home() }.show()
    }
    private fun input(title: String, initial: String = "", secret: Boolean = false, done: (String)->Unit) {
        val edit = EditText(this).apply {
            setText(initial); setSingleLine(true)
            inputType = if(secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this).setTitle(title).setView(edit).setPositiveButton("Confirmar") { _,_ ->
            done(edit.text.toString().trim())
        }.setNegativeButton("Cancelar",null).show()
    }
    private fun error(message: String) { if (!isFinishing) AlertDialog.Builder(this).setMessage(message).setPositiveButton("OK",null).show() }
    private fun <T> work(message: String, job: ()->T, done: (T)->Unit, failed: ((Throwable)->Unit)?=null) {
        val wait = ProgressBar(this)
        val dialog = AlertDialog.Builder(this).setTitle(message).setView(wait).setCancelable(false).create()
        dialog.show()
        worker.execute {
            val result = runCatching(job)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                dialog.dismiss()
                result.fold(done) { if (failed != null) failed(it) else error(it.message ?: "Não foi possível concluir.") }
            }
        }
    }
    private fun checkUpdate() {
        work("Consultando GitHub Releases…",{UpdateClient.latest(this)},{ release ->
            if(release==null)error("Nenhuma atualização compatível encontrada.")
            else AlertDialog.Builder(this).setTitle("Nova versão: "+release.tag)
                .setMessage("Baixar e verificar o APK oficial? O Android solicitará confirmação para instalar. Nenhum vídeo será baixado.")
                .setPositiveButton("Verificar e baixar"){_,_->
                    if(android.os.Build.VERSION.SDK_INT>=26 && !packageManager.canRequestPackageInstalls()){
                        error("Autorize a instalação pelo FrameXTV nas configurações do Android e depois verifique a atualização novamente.")
                        runCatching{startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+packageName)))}
                    }else work("Verificando integridade e assinatura…",{UpdateClient.download(this,release)},{apk ->
                        val uri=androidx.core.content.FileProvider.getUriForFile(this,packageName+".updates",apk)
                        AlertDialog.Builder(this).setTitle("APK verificado").setMessage("Assinatura, integridade e versão conferidas. Abrir instalador do Android?")
                            .setPositiveButton("Instalar"){_,_->runCatching{startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))}.onFailure{error("Instalador do Android indisponível.")}}
                            .setNegativeButton("Cancelar",null).show()
                    })
                }.setNegativeButton("Agora não",null).show()
        })
    }
    private fun settings() {
        AlertDialog.Builder(this).setTitle("Configurações").setItems(arrayOf("Token de leitura TMDB","Limpar cache de vídeo","Sobre","Verificar atualização do APK")) { _,n ->
            when(n) {
                0 -> input("Token de leitura da API TMDB",secret=true) { catalog.token=it; Toast.makeText(this,"Configuração salva",Toast.LENGTH_SHORT).show() }
                1 -> { File(cacheDir,"stream").deleteRecursively(); Toast.makeText(this,"Cache limpo",Toast.LENGTH_SHORT).show() }
                2 -> error("FrameXTV 2.0 Beta 3 • Biblioteca de arquivos autorizados.\nTMDB: themoviedb.org\nStreaming sem cache de vídeo em disco; buffer em memória de aproximadamente 32 MB. Qualidade depende do arquivo e da TV.")
                3 -> checkUpdate()
            }
        }.show()
    }
    private fun addMenu(replace: JSONObject? = null) {
        AlertDialog.Builder(this).setTitle(if (replace == null) "Adicionar vídeo autorizado" else "Substituir link").setItems(arrayOf("Link HTTPS ou código Downloader","Enviar pelo celular (QR Code)")) { _, n ->
            if(n==0) input("Link HTTPS ou código Downloader") { accept(it,replace) }
            else phone { accept(it,replace) }
        }.show()
    }
    private fun accept(value: String, replace: JSONObject? = null) {
        val url = runCatching { SourceResolver.normalize(value) }.getOrElse { error(it.message.orEmpty()); return }
        if(TransferIt.handle(url)!=null){ selectTransfer(url,replace);return }
        work("Verificando arquivo…",{ SourceResolver.probe(url) },{ result ->
            when {
                TransferIt.handle(result.url)!=null -> selectTransfer(result.url,replace)
                result.video && result.seekable -> register(result,url,replace)
                result.video -> error("Este servidor não permite streaming parcial. Nenhum arquivo foi baixado.")
                else -> browse(url,replace)
            }
        }, { browse(url,replace) })
    }
    private fun selectTransfer(origin:String,replace:JSONObject?) {
        work("Localizando vídeos no Transfer.it…",{TransferIt.list(origin)},{ entries ->
            fun choose(entry:TransferIt.FileEntry){
                work("Validando streaming por partes…",{SourceResolver.probe(entry.url,entry.name)},{ result ->
                    if(result.video && result.seekable)register(result,origin,replace)
                    else transferUnavailable(origin,replace)
                },{transferUnavailable(origin,replace)})
            }
            if(entries.size==1)choose(entries.first())
            else AlertDialog.Builder(this).setTitle("Escolha o vídeo para streaming")
                .setItems(entries.map{"${it.name} • ${String.format(java.util.Locale.ROOT,"%.2f",it.size/1e9)} GB"}.toTypedArray()){_,n->choose(entries[n])}
                .setNegativeButton("Cancelar",null).show()
        },{transferUnavailable(origin,replace)})
    }
    private fun transferUnavailable(origin:String,replace:JSONObject?) {
        AlertDialog.Builder(this).setTitle("Streaming não confirmado")
            .setMessage("O Transfer.it não forneceu um endereço de vídeo com acesso parcial ou a transferência não está acessível. Nenhum vídeo foi baixado. Você pode localizar o arquivo individual no navegador; o FrameXTV só aceitará uma fonte de streaming válida.")
            .setPositiveButton("Localizar no navegador"){_,_->browse(origin,replace)}
            .setNegativeButton("Voltar",null).show()
    }
    private fun browse(origin: String, replace: JSONObject?) {

        val box = column()
        val nav = row()
        val web = WebView(this)
        browser=web
        nav.addView(button("Voltar") { if(web.canGoBack()) web.goBack() else closeBrowser() })
        
        nav.addView(button("Fechar") { closeBrowser() })
        box.addView(nav); box.addView(web,LinearLayout.LayoutParams(-1,0,1f))
        web.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
        val capturing=java.util.concurrent.atomic.AtomicBoolean(false)
        val detected=linkedSetOf<String>()
        fun candidate(url:String,name:String="") {
            if(!MediaLinks.https(url)||browser!==web||!capturing.compareAndSet(false,true))return
            capture(url,name,origin,replace){capturing.set(false)}
        }
        fun scan(manual:Boolean) {
            web.evaluateJavascript("""JSON.stringify(Array.from(document.querySelectorAll('video')).filter(v=>!v.mediaKeys && !v.srcObject).flatMap(v=>[v.currentSrc,v.src,...Array.from(v.querySelectorAll('source')).map(s=>s.src)]).filter(u=>u&&u.startsWith('https://')))""") { result ->
                if(browser!==web)return@evaluateJavascript
                val urls=runCatching {
                    val a=JSONArray(org.json.JSONTokener(result).nextValue() as String)
                    (0 until a.length()).map{a.getString(it)}
                }.getOrDefault(emptyList())
                val choices=(urls+detected).filter{MediaLinks.https(it) && !Uri.parse(it).host.orEmpty().endsWith("googlevideo.com")}.distinct().take(30)
                if(manual){
                    if(choices.isEmpty())error("Nenhuma fonte HTML5 acessível encontrada. Clique em Play na página e tente novamente.")
                    else if(choices.size==1)candidate(choices.first())
                    else AlertDialog.Builder(this).setTitle("Escolha a fonte de vídeo")
                        .setItems(choices.map{Uri.parse(it).host+" • "+Uri.parse(it).lastPathSegment.orEmpty().take(90)}.toTypedArray()){_,n->candidate(choices[n])}.setNegativeButton("Cancelar",null).show()
                }
            }
        }
        nav.addView(button("Capturar streaming"){scan(true)},1)
        web.settings.mediaPlaybackRequiresUserGesture=true
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):android.webkit.WebResourceResponse? {
                val url=request.url.toString()
                val mime=request.requestHeaders.entries.firstOrNull{it.key.equals("Accept",true)}?.value?.substringBefore(',')
                val media=MediaLinks.candidate(url,mime)||TransferIt.requestHeaders(url).isNotEmpty()
                if(request.method=="GET" && media && MediaLinks.driveFile(url)==null){
                    runOnUiThread {
                        if(browser===web && detected.size<30)detected.add(url)
                    }
                    // Do not fetch an identified media payload in WebView; native player validates ranges.
                    return android.webkit.WebResourceResponse("text/plain","UTF-8",java.io.ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url=request.url.toString()
                if(!MediaLinks.https(url))return true
                if(request.hasGesture() && MediaLinks.candidate(url) && MediaLinks.driveFile(url)==null){
                    candidate(url);return true
                }
                return false
            }
            override fun onPageFinished(view:WebView,url:String){super.onPageFinished(view,url);scan(false)}
        }
        web.setDownloadListener { url, _, disposition, mime, _ ->
            val name = android.webkit.URLUtil.guessFileName(url,disposition,mime)
            if(MediaLinks.candidate(url,mime)||SourceResolver.isVideo(mime,name)||TransferIt.requestHeaders(url).isNotEmpty())candidate(url,name)
            else error("O endereço não é uma fonte de vídeo identificável. Nenhum download foi iniciado.")
        }
        screen(box); web.loadUrl(origin); web.requestFocus()
    }
    private fun closeBrowser() { browser?.apply { stopLoading(); clearCache(true); (parent as? android.view.ViewGroup)?.removeView(this); destroy() }; browser=null; home() }
    private fun capture(url: String, name: String, origin: String, replace: JSONObject?, finished:()->Unit = {}) {
        work("Verificando streaming…",{ SourceResolver.probe(url,name) },{ result ->
            finished()
            if(result.video && result.seekable) { closeBrowser(); register(result,origin,replace) }
            else error("O servidor não confirmou streaming parcial. ZIP, blob, login e arquivos protegidos não são suportados.")
        },{finished();error("Não foi possível confirmar streaming parcial. Nenhum vídeo foi baixado.")})
    }
    private fun register(source: SourceResolver.Result, origin: String, replace: JSONObject?) {
        if(!source.seekable){error("O servidor não permite streaming parcial.");return}
        val notice = "Fonte compatível com streaming. Não será salvo um arquivo de vídeo."
        AlertDialog.Builder(this).setTitle(source.filename).setMessage("$notice\nAdicionar somente arquivos que você tem autorização para assistir?")
            .setPositiveButton("Confirmar") { _,_ ->
                if (replace != null) {
                    replace.put("source",source.url).put("origin",origin).put("filename",source.filename).put("mime",source.mime.orEmpty()).put("seekable",source.seekable)
                    catalog.save(); details(replace)
                } else {
                    val guess = MovieNames.guess(source.filename)
                    identify(guess.title,guess.year) { meta,title -> details(catalog.add(source,origin,meta,title)) }
                }
            }.setNegativeButton("Cancelar",null).show()
    }
    private fun identify(title: String, year: String?, done: (JSONObject?,String)->Unit) {
        if(catalog.token.isBlank()) { input("Título (TMDB ainda não configurado)",title) { done(null,it.ifBlank { title }) }; return }
        work("Buscando no TMDB…",{ Tmdb(catalog.token).search(title,year) },{ results ->
            val names = results.map { "${it.optString("title")} (${it.optString("release_date").take(4)})" } + listOf("Corrigir título","Inserir ID do TMDB","Salvar sem metadados")
            AlertDialog.Builder(this).setTitle("Confirme o filme").setItems(names.toTypedArray()) { _,n ->
                when {
                    n < results.size -> fetchMeta(results[n].optInt("id"),done)
                    n == results.size -> input("Título para pesquisa",title) { identify(it,null,done) }
                    n == results.size+1 -> input("ID do filme no TMDB") { v -> v.toIntOrNull()?.let { fetchMeta(it,done) } ?: error("ID inválido.") }
                    else -> done(null,title)
                }
            }.setNegativeButton("Cancelar",null).show()
        }, { e -> AlertDialog.Builder(this).setMessage(e.message ?: "TMDB indisponível").setPositiveButton("Salvar sem metadados") { _,_->done(null,title) }.setNegativeButton("Cancelar",null).show() })
    }
    private fun fetchMeta(id:Int,done:(JSONObject?,String)->Unit) {
        work("Carregando detalhes…",{ Tmdb(catalog.token).details(id) },{ meta -> done(meta,meta.optString("title")) })
    }
    private fun details(m: JSONObject) {
        val meta=m.optJSONObject("meta")
        val credits=people(m)
        val directors=arr(credits,"crew").filter { it.optString("job")=="Director" }
        val cast=arr(credits,"cast").take(15)
        val scroll=ScrollView(this)
        val content=column().apply { setPadding(dp(32),dp(22),dp(32),dp(22)) }
        val top=row()
        val poster=ImageView(this).apply { scaleType=ImageView.ScaleType.CENTER_CROP }
        val path=meta?.optString("poster_path").orEmpty()
        if(path.startsWith("/")) poster.load("https://image.tmdb.org/t/p/w342$path")
        top.addView(poster,LinearLayout.LayoutParams(dp(135),dp(202)))
        val info=column().apply { setPadding(dp(18),0,0,0) }
        info.addView(label(movieTitle(m),30f))
        info.addView(label(listOf(meta?.optString("release_date")?.take(4).orEmpty(),genres(m).joinToString(" • "), if(m.optInt("height")>0) "${m.optInt("height")}p" else "").filter { it.isNotBlank() }.joinToString(" • ")))
        info.addView(label(meta?.optString("overview").orEmpty().ifBlank { "Sem sinopse disponível." }))
        info.addView(label("Direção: "+directors.joinToString { it.optString("name") }.ifBlank {"Não informada"}))
        info.addView(label("Coleção: "+collection(m).ifBlank {"—"}))
        top.addView(info,LinearLayout.LayoutParams(0,-2,1f))
        content.addView(top)
        val actions=row()
        actions.addView(button(if(m.optLong("position")>0) "Continuar" else "Assistir") { play(m) })
        actions.addView(button(if(m.optBoolean("favorite")) "Remover favorito" else "Favoritar") { m.put("favorite",!m.optBoolean("favorite"));catalog.save();details(m) })
        actions.addView(button("Trocar link") { addMenu(m) })
        actions.addView(button("Editar identificação") { identify(movieTitle(m),null) { metadata,title -> if(metadata!=null)m.put("meta",metadata);m.put("title",title);catalog.save();details(m) } })
        val trailer=arr(meta?.optJSONObject("videos"),"results").firstOrNull { it.optString("site")=="YouTube" && it.optString("type")=="Trailer" }
        if(trailer!=null) actions.addView(button("Trailer") {
            val key=trailer.optString("key")
            if(key.matches(Regex("[A-Za-z0-9_-]{11}"))) runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/watch?v=$key"))) }.onFailure { error("Nenhum aplicativo para assistir ao trailer.") }
        })
        content.addView(actions)
        val actors=HorizontalScrollView(this); val r=row()
        (directors+cast).distinctBy { it.optInt("id") }.forEach { p ->
            val col=column(); val image=ImageView(this)
            val photo=p.optString("profile_path")
            if(photo.startsWith("/")) image.load("https://image.tmdb.org/t/p/w185$photo")
            col.addView(image,LinearLayout.LayoutParams(dp(90),dp(110)))
            col.addView(button(p.optString("name")) { filter=p.optString("name"); home() })
            r.addView(col)
        }; actors.addView(r); content.addView(actors)
        content.addView(button("Remover da biblioteca") { AlertDialog.Builder(this).setMessage("Remover filme e progresso?").setPositiveButton("Remover") { _,_->catalog.movies.remove(m);catalog.save();home() }.setNegativeButton("Cancelar",null).show() })
        content.addView(button("Voltar") { home() })
        scroll.addView(content);screen(scroll);actions.getChildAt(0).requestFocus()
    }
    private fun play(m: JSONObject) {
        releasePlayer()
        val manifest=SourceResolver.isManifest(m.optString("mime"),m.optString("filename"))
        val factory: androidx.media3.datasource.DataSource.Factory =
            if(manifest) DefaultHttpDataSource.Factory().setConnectTimeoutMs(10000).setReadTimeoutMs(20000)
            else androidx.media3.datasource.DataSource.Factory { RangeDataSource() }
        val exo=ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15000,45000,1500,3000).setTargetBufferBytes(32*1024*1024).setPrioritizeTimeOverSizeThresholds(false).build()).build()
        player=exo;active=m
        val view=PlayerView(this).apply { player=exo; useController=true; controllerShowTimeoutMs=5000 }
        val overlay=FrameLayout(this);overlay.addView(view,FrameLayout.LayoutParams(-1,-1));screen(overlay)
        val tracks=button("Áudio / legendas") { trackMenu(exo) }
        overlay.addView(tracks,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.END))
        exo.trackSelectionParameters=exo.trackSelectionParameters.buildUpon().setPreferredAudioLanguages("pt-BR","pt").setPreferredTextLanguages("pt-BR","pt").clearVideoSizeConstraints().build()
        exo.addListener(object:Player.Listener {
            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) { if(size.height>0){m.put("height",size.height);catalog.save()} }
            override fun onPlayerError(e: PlaybackException) {
                val pos=exo.currentPosition
                persistPlayback();releasePlayer();home()
                AlertDialog.Builder(this@MainActivity).setTitle("Não foi possível reproduzir").setMessage("O endereço pode ter expirado ou o formato não é compatível. Posição salva.")
                    .setPositiveButton("Tentar novamente"){_,_->m.put("position",pos);play(m)}
                    .setNeutralButton("Abrir origem"){_,_->accept(m.optString("origin"),m)}
                    .setNegativeButton("Voltar",null).show()
            }
            override fun onPlaybackStateChanged(state:Int) { if(state==Player.STATE_ENDED){m.put("position",0);catalog.save()} }
        })
        val item=MediaItem.Builder().setUri(m.optString("source"))
        when {
            m.optString("mime").substringBefore(';') in listOf("application/vnd.apple.mpegurl","application/x-mpegurl") || m.optString("filename").endsWith(".m3u8",true) -> item.setMimeType("application/x-mpegURL")
            m.optString("mime").substringBefore(';') == "application/dash+xml" || m.optString("filename").endsWith(".mpd",true) -> item.setMimeType("application/dash+xml")
        }
        exo.setMediaItem(item.build());exo.seekTo(m.optLong("position"));exo.prepare();exo.playWhenReady=true
        m.put("watched",System.currentTimeMillis());catalog.save();ui.postDelayed(tick,5000);view.requestFocus()
    }
    private fun trackMenu(exo: ExoPlayer) {
        val opts=mutableListOf<Pair<String,()->Unit>>()
        opts.add("Legendas desativadas" to { exo.trackSelectionParameters=exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT,true).build() })
        exo.currentTracks.groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO || it.type == androidx.media3.common.C.TRACK_TYPE_TEXT }.forEach { group ->
            for(i in 0 until group.length) if(group.isTrackSupported(i)) {
                val f=group.getTrackFormat(i)
                val type=if(group.type==androidx.media3.common.C.TRACK_TYPE_AUDIO)"Áudio" else "Legenda"
                opts.add("$type: ${f.label ?: f.language ?: "Faixa ${i+1}"}" to {
                    exo.trackSelectionParameters=exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(group.type,false)
                        .setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup,i)).build()
                })
            }
        }
        AlertDialog.Builder(this).setTitle("Faixas disponíveis").setItems(opts.map{it.first}.toTypedArray()){_,n->opts[n].second()}.show()
    }
    private fun persistPlayback() { val p=player ?: return; val m=active ?: return
        m.put("position",if(p.playbackState==Player.STATE_ENDED)0 else p.currentPosition.coerceAtLeast(0))
        if(p.duration>0)m.put("duration",p.duration);catalog.save()
    }
    private fun releasePlayer() { persistPlayback(); ui.removeCallbacks(tick);val old=player;player=null;active=null;old?.release() }
    private fun phone(done:(String)->Unit) {
        runCatching {
            var qrDialog: AlertDialog? = null
            val inbox=PhoneInbox { value -> ui.postDelayed({
                qrDialog?.dismiss(); pairing?.stop();pairing=null
                AlertDialog.Builder(this).setTitle("Link recebido").setMessage(value.take(250)).setPositiveButton("Usar"){_,_->done(value)}.setNegativeButton("Recusar",null).show()
            },350) }
            pairing=inbox;inbox.start()
            val box=column();box.addView(label("Escaneie na mesma rede Wi-Fi. Não envie links privados."))
            val qr=ImageView(this);qr.setImageBitmap(inbox.qr());box.addView(qr,LinearLayout.LayoutParams(dp(220),dp(220)))
            box.addView(label(inbox.address(),14f))
            val dialog=AlertDialog.Builder(this).setTitle("Enviar pelo celular").setView(box).setNegativeButton("Fechar",null).create()
            qrDialog=dialog
            dialog.setOnDismissListener { inbox.stop();if(pairing===inbox)pairing=null };dialog.show()
            ui.postDelayed({if(pairing===inbox)dialog.dismiss()},120000)
        }.onFailure { pairing?.stop();pairing=null;error("Rede local indisponível.") }
    }
    override fun onBackPressed() { when { player!=null->{releasePlayer();home()};browser!=null->closeBrowser();else->{filter="Todos";home()} } }
    override fun onStop() { super.onStop(); if(player!=null){releasePlayer();home()};pairing?.stop();pairing=null }
    override fun onDestroy() { releasePlayer();browser?.destroy();pairing?.stop();worker.shutdownNow();ui.removeCallbacksAndMessages(null);super.onDestroy() }
}
