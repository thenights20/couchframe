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
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebChromeClient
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
    private var playback: TvPlayback? = null
    private var torrent: TorrentStream? = null
    private var pendingTorrentReplace: JSONObject? = null
    private var retryCount=0
    private var libraryPairing: LibraryPairing? = null
    private var libraryPairDialog: AlertDialog? = null
    private var cloudBusy=false
    private var availableUpdate:UpdateClient.Release?=null
    private var foreground=false
    private var currentHome=false
    private var autoBusy=false
    private var lastCloud=0L
    private val auto=object:Runnable{override fun run(){
        if(!foreground)return
        if(player==null&&browser==null&&!resolving&&!autoBusy){
            val p=getSharedPreferences("updates_v5",MODE_PRIVATE)
            val now=System.currentTimeMillis()
            val check=now-p.getLong("last_check",0)>=6*60*60*1000L
            val token=catalog.cloudToken()
            val sync=now-lastCloud>=5*60*1000L&&token.isNotBlank()&&!cloudBusy&&libraryPairing==null
            if(check||sync){
                autoBusy=true
                if(check)p.edit().putLong("last_check",now).apply()
                if(sync){lastCloud=now;cloudBusy=true}
                worker.execute{
                    val update=if(check)runCatching{UpdateClient.latest(this@MainActivity)} else null
                    val cloud=if(sync)runCatching{CloudLibrary(CloudLibrary.REPO,token).read()} else null
                    runOnUiThread{
                        autoBusy=false
                        if(isDestroyed||isFinishing)return@runOnUiThread
                        if(update?.isSuccess==true){availableUpdate=update.getOrNull();availableUpdate?.let{Toast.makeText(this@MainActivity,"Atualização do FrameXTV disponível em Configurações",Toast.LENGTH_LONG).show()}}
                        if(sync){cloudBusy=false;if(cloud?.isSuccess==true&&token==catalog.cloudToken()){applyCloud(cloud.getOrThrow(),false)} }
                    }
                }
            }
        }
        ui.postDelayed(this,60000)
    }}

    private var active: JSONObject? = null
    private var browser: WebView? = null
    private var browserMovie:JSONObject?=null
    private var providerHost:FrameLayout?=null
    private var providerRemote:ProviderRemote?=null
    private var webFullscreen:View?=null
    private var webFullscreenCallback:WebChromeClient.CustomViewCallback?=null
    private var immersive=false
    private var pairing: PhoneInbox? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val playbackWorker = Executors.newSingleThreadExecutor()
    private var resolveGeneration=0L
    private var resolving=false
    private val ui = Handler(Looper.getMainLooper())
    private var filter = "Todos"
    private val bg = Color.rgb(11,13,18)
    private val panel = Color.rgb(24,29,38)
    private val accent = Color.rgb(187,145,238)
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
        fun style(focused:Boolean)=GradientDrawable().apply { cornerRadius=dp(22).toFloat();if(focused){orientation=GradientDrawable.Orientation.LEFT_RIGHT;colors=intArrayOf(0xff7949d0.toInt(),0xffc44eaa.toInt(),0xffdb737d.toInt())}else setColor(0x773e354f);setStroke(dp(if(focused)2 else 1),if(focused)Color.WHITE else 0x35ffffff) }
        background=style(false)
        setOnFocusChangeListener { _, focused -> background=style(focused) }
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-2,-2).apply { setMargins(dp(3),dp(3),dp(3),dp(3)) }
    }
    private fun screen(view: View, full:Boolean=false) {
        currentHome=false;root.removeAllViews();root.addView(view, FrameLayout.LayoutParams(-1,-1))
        immersive=full;applyImmersive()
    }
    @Suppress("DEPRECATION")
    private fun applyImmersive(){
        window.decorView.systemUiVisibility=if(immersive) View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE else 0
    }
    override fun onWindowFocusChanged(hasFocus:Boolean){super.onWindowFocusChanged(hasFocus);if(hasFocus){applyImmersive();providerRemote?.focusTarget()}else providerRemote?.cancelPress()}
    override fun dispatchKeyEvent(event:KeyEvent):Boolean{
        if(browser!=null&&providerRemote?.key(event)==true)return true
        return super.dispatchKeyEvent(event)
    }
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
        val movies = catalog.movies.filter { m -> when {
            filter == "Todos" -> true
            filter == "Favoritos" -> m.optBoolean("favorite")
            filter == "Histórico" -> m.optLong("watched") > 0
            filter == "Continuar assistindo" -> m.optLong("position") > 0
            filter == "4K" -> m.optJSONObject("technical")?.let{QualityInfo.label(it.optInt("width"),it.optInt("height"))=="4K UHD"}==true
            filter.startsWith("Busca: ") -> (movieTitle(m) + " " + personNames(m).joinToString()).contains(filter.removePrefix("Busca: "),true)
            else -> filter in genres(m) || filter == collection(m) || filter in personNames(m)
        } }.let { if (filter=="Histórico" || filter=="Continuar assistindo") it.sortedByDescending { m -> m.optLong("watched") } else it }
        val featured=if(filter=="Todos")movies.filter{it.optLong("position")>0}.maxByOrNull{it.optLong("watched")}?:movies.firstOrNull() else null
        val shelves=mutableListOf<CinemaHome.Shelf>()
        fun shelf(title:String,items:List<JSONObject>,resume:Boolean=false){if(items.isNotEmpty())shelves.add(CinemaHome.Shelf(title,items,resume))}
        if(filter=="Todos"){
            shelf("Continuar assistindo",movies.filter{it.optLong("position")>0}.sortedByDescending{it.optLong("watched")},true)
            shelf("Adicionados recentemente",movies.sortedByDescending{it.optLong("added")}.take(30))
            shelf("Favoritos",movies.filter{it.optBoolean("favorite")})
            movies.flatMap(::genres).distinct().take(8).forEach{g->shelf(g,movies.filter{g in genres(it)})}
            shelf("Toda a biblioteca",movies)
        }else shelf(filter,movies,filter=="Continuar assistindo")
        val nav=listOf<Pair<String,()->Unit>>(
            "Início" to {filter="Todos";home()},
            "Buscar" to {input("Buscar na biblioteca"){filter="Busca: $it";home()}},
            "+ Adicionar" to {addMenu()},
            "Categorias" to {categories()},
            "Sincronizar" to {syncCloud()},
            "Configurações" to {settings()}
        )
        val cinema=CinemaHome(this,featured,shelves,filter,nav,{play(it)},{details(it)})
        screen(cinema);currentHome=true;cinema.focusInitial()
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
        work("Consultando GitHub Releases…",{UpdateClient.latest(this,true)},{ release ->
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
        AlertDialog.Builder(this).setTitle("Configurações").setItems(arrayOf("Token de leitura TMDB","Limpar cache de vídeo","Sobre","Verificar atualização do APK","Configurar biblioteca GitHub privada","Sincronizar biblioteca","Exportar backup","Restaurar backup")) { _,n ->
            when(n) {
                0 -> input("Token de leitura da API TMDB",secret=true) { token ->
                    work("Validando token TMDB…",{Tmdb(token).search("Big Buck Bunny",null);token},{catalog.token=it;Toast.makeText(this,"Token protegido e salvo",Toast.LENGTH_SHORT).show()})
                }
                1 -> { File(cacheDir,"stream").deleteRecursively(); Toast.makeText(this,"Cache limpo",Toast.LENGTH_SHORT).show() }
                2 -> error("FrameXTV • Biblioteca de arquivos autorizados.\n"+runCatching{UpdateClient.installedSummary(this)}.getOrDefault("Versão/certificado indisponível.")+"\nTMDB: themoviedb.org\nStreaming sem cache de vídeo em disco; buffer Media3 de aproximadamente 32 MB; cache P2P de até 48 MiB em RAM, sem vídeo em disco. Qualidade depende do arquivo e da TV.")
                3 -> checkUpdate()
                4 -> configureCloud()
                5 -> syncCloud()
                6 -> backup(true)
                7 -> backup(false)
            }
        }.show()
    }
    private fun configureCloud(){
        val connected=catalog.cloudToken().isNotBlank()
        AlertDialog.Builder(this).setTitle(if(connected)"Biblioteca privada • conectada" else "Biblioteca privada • parear")
            .setItems(arrayOf("Parear celular por QR Code","Inserir token manualmente","Sincronizar agora")){_,n->when(n){
                0->pairLibrary()
                1->input("Token FrameXTV-TV • somente leitura",secret=true){validateLibraryToken(it)}
                2->if(connected)syncCloud() else pairLibrary()
            }}.setNegativeButton("Fechar",null).show()
    }
    private fun validateLibraryToken(token:String){
        if(!PairingCrypto.validToken(token)){error("Informe o token fine-grained FrameXTV-TV de leitura.");return}
        work("Conferindo acesso privado…",{CloudLibrary(CloudLibrary.REPO,token).read()},{entries->
            runCatching{catalog.saveCloudToken(token)}.onSuccess{
                lastCloud=System.currentTimeMillis();applyCloud(entries,true)
            }.onFailure{error("Não foi possível proteger a credencial.")}
        },{error("Acesso não confirmado. Confira validade e permissão Contents: Read-only do token FrameXTV-TV.")})
    }
    private fun pairLibrary(){
        if(libraryPairing!=null)return
        work("Preparando pareamento seguro…",{LibraryPairing.create()},{inbox->
            if(!foreground){inbox.stop();return@work}
            libraryPairing=inbox
            inbox.received={token->ui.postDelayed({
                if(libraryPairing===inbox&&foreground){
                    libraryPairDialog?.dismiss()
                    AlertDialog.Builder(this).setTitle("Autorizar biblioteca nesta TV?")
                        .setMessage("Confirme somente se você acabou de enviar seu token FrameXTV-TV pelo celular.")
                        .setPositiveButton("Autorizar"){_,_->validateLibraryToken(token)}
                        .setNegativeButton("Recusar",null).show()
                }
            },500)}
            runCatching{
                inbox.start()
                val box=column()
                box.addView(label("Escaneie pelo celular na mesma rede Wi-Fi. Use somente o token FrameXTV-TV. O QR expira em 3 minutos."))
                val qr=ImageView(this);qr.setImageBitmap(inbox.qr());box.addView(qr,LinearLayout.LayoutParams(dp(320),dp(320)))
                val dialog=AlertDialog.Builder(this).setTitle("Parear biblioteca • FrameXTV").setView(box).setNegativeButton("Cancelar",null).create()
                libraryPairDialog=dialog
                dialog.setOnDismissListener{inbox.stop();if(libraryPairing===inbox){libraryPairing=null;libraryPairDialog=null}}
                dialog.show()
                ui.postDelayed({if(libraryPairing===inbox)dialog.dismiss()},180000)
            }.onFailure{inbox.stop();libraryPairing=null;libraryPairDialog=null;error("Pareamento local indisponível. Você ainda pode inserir o token manualmente.")}
        },{error("Rede local indisponível. Conecte a TV e o celular à mesma rede.")})
    }
    private fun syncCloud(){
        val token=catalog.cloudToken()
        if(token.isBlank()){configureCloud();return}
        if(cloudBusy){Toast.makeText(this,"Sincronização em andamento.",Toast.LENGTH_SHORT).show();return}
        cloudBusy=true
        work("Sincronizando biblioteca privada…",{CloudLibrary(CloudLibrary.REPO,token).read()},{entries->
            cloudBusy=false;lastCloud=System.currentTimeMillis()
            if(token==catalog.cloudToken())applyCloud(entries,true)
        },{cloudBusy=false;error("Não foi possível sincronizar. Verifique sua conexão ou validade do token. Sua biblioteca foi preservada.")})
    }
    private fun applyCloud(entries:List<CloudLibrary.Entry>,manual:Boolean){
        val changed=CloudMerge.merge(catalog.movies,entries,catalog.hiddenCloudIds())
        if(changed>0){catalog.save();if(currentHome&&player==null&&browser==null)home()}
        if(manual||changed>0)Toast.makeText(this,if(changed>0)"Biblioteca sincronizada: $changed inclusão(ões) ou ajuste(s)." else "Biblioteca sincronizada. Nenhum novo conteúdo.",Toast.LENGTH_LONG).show()
    }
    private fun backup(export:Boolean){
        if(export)AlertDialog.Builder(this).setTitle("Exportar biblioteca").setMessage("O backup contém links privados e metadados, mas não credenciais ou vídeos. Guarde-o em local seguro.").setPositiveButton("Escolher destino"){_,_->
            runCatching{startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"FrameXTV-backup.json"),51)}.onFailure{error("Seletor de arquivos indisponível.")}
        }.setNegativeButton("Cancelar",null).show()
        else runCatching{startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),52)}.onFailure{error("Seletor de arquivos indisponível.")}
    }
    private fun addMenu(replace: JSONObject? = null) {
        AlertDialog.Builder(this).setTitle(if (replace == null) "Adicionar vídeo autorizado" else "Substituir link").setItems(arrayOf("Link HTTPS, Magnet ou código Downloader","Enviar pelo celular (QR Code)","Abrir arquivo .torrent")) { _, n ->
            when(n){
                0->input("Link HTTPS, Magnet ou código Downloader"){accept(it,replace)}
                1->phone{accept(it,replace)}
                2->{pendingTorrentReplace=replace;runCatching{startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),41)}.onFailure{error("Seletor de arquivos indisponível. Use um link .torrent.")}}
            }
        }.show()
    }
    private fun accept(value: String, replace: JSONObject? = null, startNow:Boolean=false) {
        if(value.startsWith("magnet:",true)||value.substringBefore('?').endsWith(".torrent",true)){
            AlertDialog.Builder(this).setTitle("Streaming P2P").setMessage("Somente conteúdo autorizado. A TV conecta aos trackers e peers do torrent, que poderão ver seu endereço IP. Este modo não envia peças do vídeo. Continuar?")
                .setPositiveButton("Continuar"){_,_->work("Localizando arquivos do torrent…",{TorrentInput.fromLink(value)},{selectTorrent(it,value,replace,startNow)})}.setNegativeButton("Cancelar",null).show()
            return
        }
        val url = runCatching { SourceResolver.normalize(value) }.getOrElse { error(it.message.orEmpty()); return }
        if(TransferIt.handle(url)!=null){ selectTransfer(url,replace,startNow);return }
        work("Verificando arquivo…",{ SourceResolver.probe(url) },{ result ->
            if(TransferIt.handle(result.url)!=null){selectTransfer(result.url,replace,startNow);return@work}
            when(PlaybackRules.route(result.video,result.seekable,MediaLinks.drivePreview(url)!=null)){
                PlaybackRules.Route.NATIVE->register(result,url,replace,startNow)
                PlaybackRules.Route.PROVIDER->browse(url,replace,startNow)
                PlaybackRules.Route.UNAVAILABLE->error("Este servidor não permite streaming parcial. Nenhum arquivo foi baixado.")
            }
        }, { if(PlaybackRules.onProbeFailure(MediaLinks.drivePreview(url)!=null,MediaLinks.candidate(url))==PlaybackRules.Route.PROVIDER)browse(url,replace,startNow) else error("Fonte indisponível ou sem acesso parcial autorizado.") })
    }
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode==RESULT_OK&&requestCode in listOf(51,52)){
            val uri=data?.data?:return
            if(requestCode==51){
                val snapshot=catalog.movies.map{JSONObject(it.toString())}
                work("Exportando backup…",{val bytes=LibraryBackup.export(snapshot,filesDir);contentResolver.openOutputStream(uri)?.use{it.write(bytes)}?:throw java.io.IOException("Destino indisponível.")},{error("Backup exportado.")})
            }else {
                val snapshot=catalog.movies.toList()
                work("Lendo backup…",{val bytes=contentResolver.openInputStream(uri)?.use{CloudLibrary.bounded(it,12*1024*1024)}?:throw java.io.IOException("Arquivo indisponível.");LibraryBackup.restore(bytes,snapshot,filesDir)},{entries->
                    catalog.movies.addAll(entries);catalog.save();home();error("${entries.size} itens restaurados; itens existentes preservados.")
                })
            }
            return
        }
        if(requestCode==41 && resultCode==RESULT_OK){
            val uri=data?.data?:return
            val replace=pendingTorrentReplace;pendingTorrentReplace=null
            work("Lendo metadados .torrent…",{val raw=contentResolver.openInputStream(uri)?.use{TorrentInput.read(it)}?:throw java.io.IOException("Arquivo indisponível.");TorrentInput.fromFile(raw)},{selectTorrent(it,"",replace)})
        }
    }
    private fun selectTorrent(pair:Pair<ByteArray,TorrentMeta>,origin:String,replace:JSONObject?,startNow:Boolean=false){
        val (raw,meta)=pair
        val files=meta.files.filter{it.length>0&&SourceResolver.isVideo(null,it.name)}
        if(files.isEmpty()){error("Nenhum vídeo compatível encontrado.");return}
        
        fun choose(n:Int){
            val f=files[n]
            fun store(m:JSONObject){
                val dir=File(filesDir,"torrent-meta").apply{mkdirs()}
                val previous=m.optString("torrent_meta")
                val id=java.util.UUID.randomUUID().toString()
                File(dir,id).writeBytes(raw)
                m.remove("cloud_pending");m.remove("technical");m.remove("height");m.put("torrent_meta",id).put("torrent_trackers",JSONArray(meta.trackers)).put("torrent_index",f.index)
                    .put("source","torrent://$id").put("origin",origin).put("filename",f.name).put("mime","video/torrent").put("seekable",true)
                catalog.save()
                if(previous.matches(Regex("[a-f0-9-]{36}")))File(dir,previous).delete()
                if(startNow)play(m) else details(m)
            }
            fun save(){
                if(replace!=null)store(replace) else {val guess=MovieNames.guess(f.name);identify(guess.title,guess.year){metadata,title->store(catalog.add(SourceResolver.Result("torrent://pending",f.name,"video/torrent",true,true),origin,metadata,title))}}
            }
            if(startNow&&replace!=null)save() else AlertDialog.Builder(this).setMessage("Adicionar à biblioteca? Somente metadados serão salvos; o vídeo será lido por partes, sem upload de peças.")
                .setPositiveButton("Adicionar"){_,_->save()}.setNegativeButton("Cancelar",null).show()
        }
        if(startNow&&files.size==1)choose(0) else AlertDialog.Builder(this).setTitle("Escolha o vídeo autorizado (P2P)")
            .setItems(files.map{it.name+" • "+String.format(java.util.Locale.ROOT,"%.2f GB",it.length/1e9)}.toTypedArray()){_,n->choose(n)}
            .setNegativeButton("Cancelar",null).show()
    }
    private fun selectTransfer(origin:String,replace:JSONObject?,startNow:Boolean=false) {
        work("Localizando vídeos no Transfer.it…",{TransferIt.list(origin)},{ entries ->
            fun choose(entry:TransferIt.FileEntry){
                work("Validando streaming por partes…",{SourceResolver.probe(entry.url,entry.name)},{ result ->
                    if(result.video && result.seekable)register(result,origin,replace,startNow)
                    else transferUnavailable(origin,replace,startNow)
                },{transferUnavailable(origin,replace,startNow)})
            }
            if(entries.size==1)choose(entries.first())
            else AlertDialog.Builder(this).setTitle("Escolha o vídeo para streaming")
                .setItems(entries.map{"${it.name} • ${String.format(java.util.Locale.ROOT,"%.2f",it.size/1e9)} GB"}.toTypedArray()){_,n->choose(entries[n])}
                .setNegativeButton("Cancelar",null).show()
        },{transferUnavailable(origin,replace,startNow)})
    }
    private fun transferUnavailable(origin:String,replace:JSONObject?,startNow:Boolean=false) {
        AlertDialog.Builder(this).setTitle("Streaming não confirmado")
            .setMessage("O Transfer.it não forneceu um endereço de vídeo com acesso parcial ou a transferência não está acessível. Nenhum vídeo foi baixado. Você pode localizar o arquivo individual no navegador; o FrameXTV só aceitará uma fonte de streaming válida.")
            .setPositiveButton("Localizar no navegador"){_,_->browse(origin,replace,startNow)}
            .setNegativeButton("Voltar",null).show()
    }
    private fun browse(origin:String, replace:JSONObject?,startNow:Boolean=false){
        releasePlayer();destroyBrowser()
        val web=WebView(this)
        val provider=MediaLinks.drivePreview(origin)
        val tried=mutableSetOf<String>()
        var checking=false
        var resumed=false
        browser=web;browserMovie=replace
        val host=FrameLayout(this).apply{setBackgroundColor(Color.BLACK);addView(web,FrameLayout.LayoutParams(-1,-1))}
        providerHost=host
        web.setBackgroundColor(Color.BLACK)
        web.settings.apply {
            javaScriptEnabled=true;domStorageEnabled=true;allowFileAccess=false;allowContentAccess=false
            cacheMode=WebSettings.LOAD_NO_CACHE;mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically=false;setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture=false
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
        fun attempt(url:String,name:String="",mime:String?=null){
            if(browser!==web||checking||tried.size>=8||!MediaLinks.candidate(url,mime)||!tried.add(url))return
            checking=true
            worker.execute{
                val source=runCatching{SourceResolver.probe(url,name)}.getOrNull()
                ui.post{
                    if(browser!==web)return@post
                    checking=false
                    if(source!=null&&source.video&&source.seekable){
                        destroyBrowser()
                        register(source,origin,replace,startNow)
                    }
                }
            }
        }
        val poll=object:Runnable{
            override fun run(){
                if(browser!==web)return
                if(provider==null){
                    // Only visible, ordinary HTML5 video; no provider internals, cookies, blobs or DRM.
                    web.evaluateJavascript("""(function(){const v=Array.from(document.querySelectorAll('video')).find(v=>v.getBoundingClientRect().width>100&&v.getBoundingClientRect().height>70);if(!v||v.mediaKeys||v.srcObject)return null;const u=v.currentSrc||v.src||'';if(!u.startsWith('https://'))return null;return JSON.stringify({url:u,position:v.currentTime,duration:Number.isFinite(v.duration)?v.duration:0,paused:v.paused,ended:v.ended});})()"""){raw->
                        if(browser!==web)return@evaluateJavascript
                        val obj=runCatching{JSONObject(org.json.JSONTokener(raw).nextValue() as String)}.getOrNull()?:return@evaluateJavascript
                        val url=obj.optString("url");if(!MediaLinks.candidate(url))return@evaluateJavascript
                        if(!resumed&&obj.optDouble("duration",0.0)>0){
                            resumed=true
                            val pos=replace?.optLong("position")?:0L
                            val sec=pos/1000.0
                            web.evaluateJavascript("(function(){const v=Array.from(document.querySelectorAll('video')).find(v=>(v.currentSrc||v.src)==="+JSONObject.quote(url)+");if(v&&!v.mediaKeys&&!v.srcObject){if("+sec+">0&&"+sec+"<v.duration)v.currentTime="+sec+";if(v.paused)v.play().catch(()=>{});}})()",null)
                        }else if(resumed&&replace!=null&&!obj.optBoolean("paused")&&obj.optDouble("duration",0.0)>0){
                            replace.put("position",if(obj.optBoolean("ended"))0L else (obj.optDouble("position",0.0)*1000).toLong())
                            replace.put("duration",(obj.optDouble("duration")*1000).toLong());replace.put("watched",System.currentTimeMillis());catalog.save()
                        }
                        attempt(url)
                    }
                }
                ui.postDelayed(this,3000)
            }
        }
        web.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean{
                // Leave standard HTTPS navigation and media requests to the provider.
                return !MediaLinks.https(request.url.toString())
            }
            override fun onPageFinished(view:WebView,url:String){super.onPageFinished(view,url);if(browser===web){providerRemote?.focusTarget();ui.removeCallbacks(poll);ui.post(poll)}}
            override fun onRenderProcessGone(view:WebView,detail:android.webkit.RenderProcessGoneDetail):Boolean{
                if(browser===web){closeBrowser();error("O player do provedor foi encerrado pela TV. Tente uma fonte direta compatível ou reabra o preview.")}
                return true
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,error:android.webkit.WebResourceError){
                if(request.isForMainFrame&&browser===web)Toast.makeText(this@MainActivity,"Não foi possível carregar o preview. Verifique o acesso à fonte.",Toast.LENGTH_LONG).show()
            }
        }
        web.webChromeClient=object:WebChromeClient(){
            override fun onShowCustomView(view:View,callback:WebChromeClient.CustomViewCallback){
                if(browser!==web||webFullscreen!=null){callback.onCustomViewHidden();return}
                webFullscreen=view;webFullscreenCallback=callback
                web.visibility=View.GONE;host.addView(view,FrameLayout.LayoutParams(-1,-1));providerRemote?.changeTarget(view)
            }
            override fun onHideCustomView(){hideWebFullscreen()}
        }
        web.setDownloadListener { url,_,disposition,mime,_->
            if(provider==null&&MediaLinks.candidate(url,mime))attempt(url,android.webkit.URLUtil.guessFileName(url,disposition,mime),mime)
            else Toast.makeText(this,"O provedor não disponibilizou reprodução direta. Nenhum download foi iniciado.",Toast.LENGTH_LONG).show()
        }
        screen(host,true);providerRemote=ProviderRemote(host,web,initialPointerMode=false);web.loadUrl(provider?:origin)
        if(startNow)Toast.makeText(this,"Player do provedor • OK: selecionar • Menu: cursor opcional • Voltar: sair",Toast.LENGTH_LONG).show()
    }
    private fun hideWebFullscreen(){
        webFullscreen?.let{providerHost?.removeView(it)};webFullscreen=null
        val cb=webFullscreenCallback;webFullscreenCallback=null;cb?.onCustomViewHidden()
        browser?.let{it.visibility=View.VISIBLE;providerRemote?.changeTarget(it)}
    }
    private fun destroyBrowser(){
        val old=browser;browser=null;browserMovie=null
        providerRemote?.close();providerRemote=null
        hideWebFullscreen();providerHost=null
        old?.apply{onPause();stopLoading();(parent as? android.view.ViewGroup)?.removeView(this);destroy()}
    }
    private fun closeBrowser(){val movie=browserMovie;destroyBrowser();if(movie!=null)details(movie,false) else home()}
    private fun register(source:SourceResolver.Result,origin:String,replace:JSONObject?,startNow:Boolean=false,resolvedForPlayback:Boolean=false){
        if(!source.seekable){error("O servidor não permite streaming parcial.");return}
        fun save(){
            if(replace!=null){
                removeTorrentMeta(replace)
                replace.remove("cloud_pending");replace.remove("technical");replace.remove("height");replace.put("source",source.url).put("origin",origin).put("filename",source.filename).put("mime",source.mime.orEmpty()).put("seekable",source.seekable)
                catalog.save();if(startNow)play(replace,if(resolvedForPlayback) 1 else 0) else details(replace)
            }else{
                val guess=MovieNames.guess(source.filename)
                identify(guess.title,guess.year){meta,title->details(catalog.add(source,origin,meta,title))}
            }
        }
        if(startNow&&replace!=null)save() else AlertDialog.Builder(this).setTitle(source.filename)
            .setMessage("Fonte compatível com streaming. Adicionar somente arquivos que você tem autorização para assistir?")
            .setPositiveButton("Confirmar"){_,_->save()}.setNegativeButton("Cancelar",null).show()
    }
    private fun identify(title: String, year: String?, done: (JSONObject?,String)->Unit) {
        if(catalog.token.isBlank()) { input("Título (TMDB ainda não configurado)",title) { done(null,it.ifBlank { title }) }; return }
        work("Buscando no TMDB…",{ Tmdb(catalog.token).search(title,year) },{ results ->
            val names = results.map { "${it.optString("title")} (${it.optString("release_date").take(4)})" } + listOf("Corrigir título","Inserir ID do TMDB","Salvar sem metadados")
            AlertDialog.Builder(this).setTitle("Confirme o filme").setItems(names.toTypedArray()) { _,n ->
                when {
                    n < results.size -> fetchMeta(results[n].optInt("id"),done,results[n].optString("media_type")=="tv")
                    n == results.size -> input("Título para pesquisa",title) { identify(it,null,done) }
                    n == results.size+1 -> input("ID do filme no TMDB") { v -> v.toIntOrNull()?.let { fetchMeta(it,done) } ?: error("ID inválido.") }
                    else -> done(null,title)
                }
            }.setNegativeButton("Cancelar",null).show()
        }, { e -> AlertDialog.Builder(this).setMessage(e.message ?: "TMDB indisponível").setPositiveButton("Salvar sem metadados") { _,_->done(null,title) }.setNegativeButton("Cancelar",null).show() })
    }
    private fun fetchMeta(id:Int,done:(JSONObject?,String)->Unit,tv:Boolean=false) {
        work("Carregando detalhes…",{ Tmdb(catalog.token).details(id,tv) },{ meta -> done(meta,meta.optString("title")) })
    }
    private fun details(m: JSONObject, enrich:Boolean=true) {
        val meta=m.optJSONObject("meta")
        if(enrich&&m.optString("cloud_id").isNotBlank()&&meta!=null&&meta.optInt("id")>0&&!meta.has("credits")&&catalog.token.isNotBlank()){
            val token=catalog.token
            val id=meta.optInt("id");val tv=meta.optString("media_type")=="tv"
            worker.execute{val full=runCatching{Tmdb(token).details(id,tv)}.getOrNull()
                if(full!=null)ui.post{if(!isDestroyed&&m in catalog.movies&&m.optJSONObject("meta")?.optInt("id")==id){m.put("meta",full);catalog.save()}}}
            // Existing title and artwork stay usable; metadata is persisted for the next visit.
        }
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
        info.addView(label(listOf(meta?.optString("release_date")?.take(4).orEmpty(),genres(m).joinToString(" • "), QualityInfo.summary(m.optJSONObject("technical"))).filter { it.isNotBlank() }.joinToString(" • ")))
        info.addView(label(meta?.optString("overview").orEmpty().ifBlank { "Sem sinopse disponível." }))
        m.optJSONObject("technical")?.let{t->
            info.addView(label(listOf(t.optString("codec"),t.optDouble("fps",0.0).takeIf{it>0}?.let{"$it FPS"}.orEmpty(),t.optInt("bitrate").takeIf{it>0}?.let{String.format(java.util.Locale.ROOT,"%.1f Mbps",it/1e6)}.orEmpty()).filter{it.isNotBlank()}.joinToString(" • "),14f))
        }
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
        content.addView(button("Remover da biblioteca") { AlertDialog.Builder(this).setMessage("Remover filme e progresso?").setPositiveButton("Remover") { _,_->catalog.hideCloud(m.optString("cloud_id"));removeTorrentMeta(m);catalog.movies.remove(m);catalog.save();home() }.setNegativeButton("Cancelar",null).show() })
        content.addView(button("Voltar") { home() })
        scroll.addView(content);screen(scroll);actions.getChildAt(0).requestFocus()
    }
    private fun removeTorrentMeta(m:JSONObject){
        val id=m.optString("torrent_meta")
        if(id.matches(Regex("[a-f0-9-]{36}")))File(File(filesDir,"torrent-meta"),id).delete()
        m.remove("torrent_meta");m.remove("torrent_index");m.remove("torrent_trackers")
    }
    private fun resolvePlayback(m:JSONObject,origin:String){
        destroyBrowser();releasePlayer()
        val request=++resolveGeneration
        resolving=true
        val stage=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
        val loading=column().apply{gravity=Gravity.CENTER;setPadding(dp(20),dp(20),dp(20),dp(20))}
        loading.addView(ProgressBar(this),LinearLayout.LayoutParams(dp(46),dp(46)))
        loading.addView(label(movieTitle(m),24f).apply{gravity=Gravity.CENTER;setPadding(0,dp(15),0,dp(6))})
        loading.addView(label("Preparando reprodução…",15f).apply{gravity=Gravity.CENTER})
        val cancel=button("Cancelar"){resolveGeneration++;resolving=false;details(m,false)}
        loading.addView(cancel);stage.addView(loading,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        screen(stage,true);cancel.requestFocus()
        playbackWorker.execute{
            val result=runCatching{SourceResolver.probe(origin)}
            ui.post{
                if(request!=resolveGeneration||isDestroyed||isFinishing)return@post
                resolving=false
                val source=result.getOrNull()
                when(PlaybackRules.launchRoute(source?.video,source?.seekable==true,MediaLinks.drivePreview(origin)!=null,MediaLinks.candidate(origin))){
                    PlaybackRules.Launch.NATIVE->register(requireNotNull(source),origin,m,true,true)
                    PlaybackRules.Launch.DRIVE_PREVIEW->providerChoice(m,origin,"O Drive não liberou streaming parcial do arquivo original. O preview pode exigir interação ou acesso à conta.")
                    PlaybackRules.Launch.WEB_PAGE->browse(origin,m,true)
                    PlaybackRules.Launch.UNAVAILABLE->{details(m,false);error("A fonte não oferece streaming parcial autorizado ou está indisponível. Troque o link e tente novamente.")}
                }
            }
        }
    }
    private fun providerChoice(m:JSONObject,origin:String,message:String){
        details(m,false)
        AlertDialog.Builder(this).setTitle("Reprodução direta indisponível").setMessage(message)
            .setPositiveButton("Abrir preview do provedor"){_,_->browse(origin,m,true)}
            .setNeutralButton("Trocar link"){_,_->addMenu(m)}
            .setNegativeButton("Voltar",null).show()
    }
    private fun play(m: JSONObject, retry:Int=0) {
        if(m.optBoolean("cloud_pending")){
            val origin=m.optString("origin")
            if(origin.startsWith("magnet:",true)||origin.substringBefore('?').endsWith(".torrent",true)||TransferIt.handle(origin)!=null){accept(origin,m,true);return}
            resolvePlayback(m,origin);return
        }
        destroyBrowser()
        releasePlayer()
        retryCount=retry
        if(m.optString("source").startsWith("torrent:")){
            try {
                val id=m.optString("torrent_meta");require(id.matches(Regex("[a-f0-9-]{36}")))
                val a=m.optJSONArray("torrent_trackers")?:JSONArray()
                val meta=TorrentMeta.parseInfo(File(File(filesDir,"torrent-meta"),id).readBytes(),(0 until a.length()).map{a.getString(it)})
                torrent=TorrentStream(meta,meta.files.first{it.index==m.optInt("torrent_index")})
            }catch(e:Exception){error("Metadados torrent indisponíveis: "+e.message);return}
        }
        val manifest=SourceResolver.isManifest(m.optString("mime"),m.optString("filename"))
        val session=torrent
        val factory: androidx.media3.datasource.DataSource.Factory =
            if(session!=null) androidx.media3.datasource.DataSource.Factory { TorrentDataSource(session) }
            else if(manifest) DefaultHttpDataSource.Factory().setConnectTimeoutMs(10000).setReadTimeoutMs(20000)
            else androidx.media3.datasource.DataSource.Factory { RangeDataSource() }
        val exo=ExoPlayer.Builder(this,androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(true)).setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(10000,30000,1200,2500).setTargetBufferBytes(32*1024*1024).setPrioritizeTimeOverSizeThresholds(false).build()).build()
        player=exo;active=m
        val view=TvPlayback(this,exo,movieTitle(m),{releasePlayer();details(m)},{trackMenu(exo)},{qualityMenu(exo)},{episodeMenu(m)},{playerOptions(exo)}) {
            val source=active?.optJSONObject("technical")
            (if(source!=null)"Máx. da fonte: "+QualityInfo.label(source.optInt("width"),source.optInt("height")) else "Fonte: não verificada")+
                torrent?.let{" • Peers encontrados: ${it.peerCount} • Seeders tracker: ${it.seeders}  •  ${String.format(java.util.Locale.ROOT,"%.1f",it.speed/1048576.0)} MB/s"}.orEmpty()
        }
        playback=view;screen(view,true)
        exo.trackSelectionParameters=exo.trackSelectionParameters.buildUpon().setPreferredAudioLanguages("pt-BR","pt").setPreferredTextLanguages("pt-BR","pt").clearVideoSizeConstraints().setForceHighestSupportedBitrate(catalog.quality=="original").build()
        var firstFrame=false
        var videoSelected=false
        var playingSince=0L
        val diagnostic=object:Runnable{override fun run(){
            if(player!==exo||firstFrame)return
            val now=android.os.SystemClock.elapsedRealtime()
            if(exo.isPlaying&&videoSelected){
                if(playingSince==0L)playingSince=now
                if(now-playingSince>=15000L){
                    val pos=exo.currentPosition
                    persistPlayback();releasePlayer();details(m,false)
                    AlertDialog.Builder(this@MainActivity).setTitle("Vídeo sem imagem")
                        .setMessage("O vídeo começou sem apresentar um quadro. Pode ser incompatibilidade do decodificador ou da superfície da TV. Sua posição foi preservada.")
                        .setPositiveButton("Tentar novamente"){_,_->m.put("position",pos);play(m)}
                        .setNeutralButton("Trocar link"){_,_->addMenu(m)}
                        .setNegativeButton("Voltar",null).show()
                    return
                }
            }else playingSince=0L
            ui.postDelayed(this,1000L)
        }}
        exo.addListener(object:Player.Listener {
            override fun onRenderedFirstFrame(){firstFrame=true;ui.removeCallbacks(diagnostic)}
            override fun onTracksChanged(tracks:androidx.media3.common.Tracks){
                videoSelected=tracks.isTypeSelected(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                QualityInfo.source(tracks)?.let{f->val technical=QualityInfo.describe(f);if(m.optJSONObject("technical")?.toString()!=technical.toString()){m.put("technical",technical);m.put("height",f.height);catalog.save()}}
                val choice=catalog.quality
                if(choice!="original"&&choice!="auto"){
                    val height=choice.toIntOrNull()
                    if(height!=null){
                        val group=tracks.groups.firstOrNull{g->g.type==androidx.media3.common.C.TRACK_TYPE_VIDEO&&(0 until g.length).any{g.isTrackSupported(it)&&g.getTrackFormat(it).height==height}}
                        if(group!=null){val i=(0 until group.length).first{group.isTrackSupported(it)&&group.getTrackFormat(it).height==height}
                            val params=exo.trackSelectionParameters.buildUpon().setForceHighestSupportedBitrate(false).setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup,i)).build()
                            if(params!=exo.trackSelectionParameters)exo.trackSelectionParameters=params
                        }
                    }
                }
            }
            override fun onPlayerError(e: PlaybackException) {
                if(player!==exo)return
                val pos=exo.currentPosition
                if(retryCount<2 && e.errorCode in 2000..2004 && player===exo){
                    retryCount++;view.keepVisible();ui.postDelayed({if(player===exo){exo.seekTo(pos);exo.prepare();exo.play()}},1500L*retryCount);return
                }
                persistPlayback();releasePlayer()
                if(MediaLinks.drivePreview(m.optString("origin"))!=null){
                    if(retry==0){resolvePlayback(m,m.optString("origin"));return}
                    providerChoice(m,m.optString("origin"),"O arquivo não pôde ser decodificado ou o acesso mudou. O preview é opcional.");return
                }
                home()
                AlertDialog.Builder(this@MainActivity).setTitle("Não foi possível reproduzir").setMessage("O endereço pode ter expirado ou o formato não é compatível. Posição salva.")
                    .setPositiveButton("Tentar novamente"){_,_->m.put("position",pos);play(m)}
                    .setNeutralButton("Trocar origem"){_,_->addMenu(m)}
                    .setNegativeButton("Voltar",null).show()
            }
            override fun onPlaybackStateChanged(state:Int) { if(state==Player.STATE_ENDED){m.put("position",0);catalog.save()} }
        })
        val item=MediaItem.Builder().setUri(m.optString("source"))
        when {
            m.optString("mime").substringBefore(';') in listOf("application/vnd.apple.mpegurl","application/x-mpegurl") || m.optString("filename").endsWith(".m3u8",true) -> item.setMimeType("application/x-mpegURL")
            m.optString("mime").substringBefore(';') == "application/dash+xml" || m.optString("filename").endsWith(".mpd",true) -> item.setMimeType("application/dash+xml")
        }
        exo.setMediaItem(item.build());exo.seekTo(m.optLong("position"));exo.prepare();exo.playWhenReady=true;ui.postDelayed(diagnostic,1000L)
        m.put("watched",System.currentTimeMillis());catalog.save();ui.postDelayed(tick,5000);view.focusPlay()
    }
    private fun qualityMenu(exo:ExoPlayer){
        val groups=exo.currentTracks.groups.filter{it.type==androidx.media3.common.C.TRACK_TYPE_VIDEO}
        val choices=mutableListOf<Pair<String,()->Unit>>()
        choices.add("Original • maior faixa suportada" to {catalog.quality="original";exo.trackSelectionParameters=exo.trackSelectionParameters.buildUpon().clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_VIDEO).clearVideoSizeConstraints().setForceHighestSupportedBitrate(true).build()})
        choices.add("Automática • adaptativa" to {catalog.quality="auto";exo.trackSelectionParameters=exo.trackSelectionParameters.buildUpon().clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_VIDEO).clearVideoSizeConstraints().setForceHighestSupportedBitrate(false).build()})
        groups.forEach{g->for(i in 0 until g.length)if(g.isTrackSupported(i)){
            val f=g.getTrackFormat(i)
            choices.add("${f.width} × ${f.height} • ${if(f.bitrate>0)String.format(java.util.Locale.ROOT,"%.1f Mbps",f.bitrate/1e6) else "original"}" to {
                catalog.quality=f.height.toString();exo.trackSelectionParameters=exo.trackSelectionParameters.buildUpon().clearVideoSizeConstraints().setForceHighestSupportedBitrate(false).setOverrideForType(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup,i)).build()
            })
        }}
        AlertDialog.Builder(this).setTitle("Qualidades disponíveis na fonte").setItems(choices.map{it.first}.toTypedArray()){_,n->choices[n].second()}.show()
    }
    private fun episodeMenu(current:JSONObject){
        val ep=PlaybackRules.episode(current.optString("filename"))
        val matches=if(ep==null)emptyList()else catalog.movies.filter{PlaybackRules.episode(it.optString("filename"))?.first==ep.first}.sortedWith(compareBy({PlaybackRules.episode(it.optString("filename"))?.second?:0},{PlaybackRules.episode(it.optString("filename"))?.third?:0}))
        if(matches.isEmpty()){error("Nenhum episódio relacionado na biblioteca.");return}
        AlertDialog.Builder(this).setTitle("Episódios").setItems(matches.map{it.optString("filename")}.toTypedArray()){_,n->play(matches[n])}.show()
    }
    private fun playerOptions(exo:ExoPlayer){
        AlertDialog.Builder(this).setTitle("Opções de reprodução").setItems(arrayOf("Tamanho das legendas","Velocidade","Reiniciar do começo","Reconectar")){_,n->when(n){
            0->AlertDialog.Builder(this).setTitle("Legendas").setItems(arrayOf("Pequenas","Padrão","Grandes")){_,i->playback?.captions(listOf(0.8f,1f,1.3f)[i])}.show()
            1->AlertDialog.Builder(this).setTitle("Velocidade").setItems(arrayOf("0,75×","1×","1,25×","1,5×")){_,i->exo.setPlaybackSpeed(listOf(0.75f,1f,1.25f,1.5f)[i])}.show()
            2->exo.seekTo(0)
            3->{exo.prepare();exo.play()}
        }}.show()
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
    private fun releasePlayer() { persistPlayback(); ui.removeCallbacks(tick);playback?.dispose();playback=null;torrent?.close();torrent=null;val old=player;player=null;active=null;old?.release() }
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
    override fun onBackPressed() { when { resolving->{resolveGeneration++;resolving=false;home()};player!=null->{if(playback?.hideOrExit()!=true){releasePlayer();home()}};browser!=null->closeBrowser();else->{filter="Todos";home()} } }
    override fun onStart(){super.onStart();foreground=true;ui.removeCallbacks(auto);ui.post(auto)}
    override fun onStop() { foreground=false;if(resolving){resolveGeneration++;resolving=false;home()};ui.removeCallbacks(auto);super.onStop(); if(player!=null){releasePlayer();home()};if(browser!=null){destroyBrowser();home()};pairing?.stop();pairing=null;libraryPairDialog?.dismiss();libraryPairing?.stop();libraryPairing=null }
    override fun onDestroy() { releasePlayer();destroyBrowser();pairing?.stop();libraryPairing?.stop();worker.shutdownNow();playbackWorker.shutdownNow();ui.removeCallbacksAndMessages(null);super.onDestroy() }
}
