package com.couchframe.tv

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Only project releases; no installation until Android's installer is explicitly launched. */
object UpdateClient {
    private const val repo="thenights20/couchframe"
    private const val assetName="FrameXTV-para-TV-pt-BR.apk"
    private const val maxApk=64L*1024*1024
    data class Release(val tag:String,val version:Long,val url:String,val size:Long,val hash:String,val certificate:String)
    private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun sha(bytes:ByteArray)=hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    @Suppress("DEPRECATION")
    private fun code(info:PackageInfo)=if(Build.VERSION.SDK_INT>=28)info.longVersionCode else info.versionCode.toLong()
    @Suppress("DEPRECATION")
    private fun flags()=PackageManager.GET_SIGNATURES or
        (if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else 0)
    @Suppress("DEPRECATION")
    private fun signatures(info:PackageInfo):Set<String> {
        val modern=if(Build.VERSION.SDK_INT>=28)info.signingInfo?.apkContentsSigners.orEmpty().map{sha(it.toByteArray())}.toSet() else emptySet()
        val legacy=info.signatures.orEmpty().map{sha(it.toByteArray())}.toSet()
        return UpdateTrust.certificateSet(modern,legacy)
    }
    fun installedSummary(context:Context):String {
        val info=context.packageManager.getPackageInfo(context.packageName,flags())
        val cert=signatures(info).joinToString(", ") { it.take(16) }.ifBlank{"indisponível"}
        return "Versão: ${info.versionName} (código ${code(info)})\nCertificado SHA-256 (prefixo): $cert"
    }
    private fun connect(input:String,api:Boolean,etag:String=""):HttpURLConnection {
        var current=input
        repeat(6){
            val u=URL(current)
            require(u.protocol=="https" && u.userInfo==null && u.port in listOf(-1,443) &&
                u.host in (if(api) setOf("api.github.com") else setOf("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com","github-releases.githubusercontent.com"))){"Destino de atualização inválido."}
            val c=u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects=false;c.connectTimeout=15000;c.readTimeout=30000
            c.setRequestProperty("User-Agent","FrameXTV-Update")
            c.setRequestProperty("Accept",if(api)"application/vnd.github+json" else "application/octet-stream")
            c.setRequestProperty("Accept-Encoding","identity")
            if(api&&etag.isNotBlank())c.setRequestProperty("If-None-Match",etag)
            val status=c.responseCode
            if(api&&status==304)return c
            if(status in 300..399){
                val location=c.getHeaderField("Location");c.disconnect()
                require(!location.isNullOrEmpty()){"Redirecionamento inválido."}
                current=URL(u,location).toString()
            }else{
                if(status!=200){c.disconnect();error("GitHub respondeu HTTP $status.")}
                return c
            }
        }
        error("Redirecionamentos em excesso.")
    }
    @Synchronized fun latest(context:Context,explainMismatch:Boolean=false):Release? {
        val installedInfo=context.packageManager.getPackageInfo(context.packageName,flags())
        val installed=code(installedInfo)
        val trusted=signatures(installedInfo)
        require(trusted.isNotEmpty()){"Android não retornou o certificado do FrameXTV instalado."}
        val prefs=context.getSharedPreferences("updates_v5",Context.MODE_PRIVATE)
        val c=connect("https://api.github.com/repos/$repo/releases?per_page=15",true,prefs.getString("etag","").orEmpty())
        val releases=try{
            val body=if(c.responseCode==304)prefs.getString("response","[]").orEmpty() else {
                val value=String(c.inputStream.use{it.readNBytesCompat(1024*1024)},Charsets.UTF_8)
                JSONArray(value)
                prefs.edit().putString("etag",c.getHeaderField("ETag").orEmpty()).putString("response",value).apply();value
            }
            JSONArray(body)
        }finally{c.disconnect()}
        val result=mutableListOf<Release>()
        var incompatible=false
        for(i in 0 until releases.length()){
            val r=releases.getJSONObject(i)
            val tag=r.optString("tag_name")
            if(r.optBoolean("draft")||!UpdateTrust.officialTag(tag))continue
            val version=Regex("(?m)^android-version-code: ([0-9]+)\\s*$").find(r.optString("body"))?.groupValues?.get(1)?.toLongOrNull()?:continue
            if(!UpdateTrust.isNewer(version,installed))continue
            val cert=Regex("(?m)^android-certificate-sha256: ([a-fA-F0-9]{64})\\s*$").find(r.optString("body"))?.groupValues?.get(1)?.lowercase()?:continue
            val a=r.optJSONArray("assets")?:continue
            for(j in 0 until a.length()){
                val item=a.getJSONObject(j)
                val size=item.optLong("size")
                val hash=item.optString("digest").removePrefix("sha256:")
                val url=item.optString("browser_download_url")
                if(item.optString("name")==assetName && url=="https://github.com/$repo/releases/download/$tag/$assetName" &&
                    size in 1..maxApk && hash.matches(Regex("[a-fA-F0-9]{64}"))){
                    if(UpdateTrust.compatible(trusted,cert))result.add(Release(tag,version,url,size,hash.lowercase(),cert))
                    else incompatible=true
                }
            }
        }
        val selected=result.maxByOrNull{it.version}
        if(selected==null&&incompatible&&explainMismatch)
            error("Há uma versão mais nova, mas o certificado da publicação não corresponde ao instalado. Não desinstale o app; confira Sobre e faça backup.")
        return selected
    }
    private fun java.io.InputStream.readNBytesCompat(limit:Int):ByteArray {
        val out=java.io.ByteArrayOutputStream()
        val buffer=ByteArray(8192)
        while(true){val n=read(buffer);if(n<0)break;require(out.size()+n<=limit){"Resposta muito grande."};out.write(buffer,0,n)}
        return out.toByteArray()
    }
    @Synchronized fun download(context:Context,r:Release):File {
        val before=context.packageManager.getPackageInfo(context.packageName,flags())
        require(UpdateTrust.officialTag(r.tag)&&UpdateTrust.isNewer(r.version,code(before))){"A atualização não é mais recente ou não é uma publicação oficial."}
        require(UpdateTrust.compatible(signatures(before),r.certificate)){"Certificado da publicação não corresponde ao instalado."}
        val dir=File(context.cacheDir,"updates").apply{mkdirs()}
        val file=File(dir,"FrameXTV-update.apk")
        file.delete()
        try{
            val digest=MessageDigest.getInstance("SHA-256")
            val c=connect(r.url,false)
            var count=0L
            try {
                c.inputStream.use{input->file.outputStream().use{out->
                    val buffer=ByteArray(65536)
                    while(true){val n=input.read(buffer);if(n<0)break;count+=n;require(count<=r.size && count<=maxApk){"APK excede tamanho declarado."};digest.update(buffer,0,n);out.write(buffer,0,n)}
                }}
            }finally{c.disconnect()}
            require(count==r.size && hex(digest.digest())==r.hash){"Integridade SHA-256 inválida."}
            val pm=context.packageManager
            val installed=pm.getPackageInfo(context.packageName,flags())
            val candidate=pm.getPackageArchiveInfo(file.absolutePath,flags())?:error("APK inválido.")
            require(candidate.packageName==context.packageName && code(candidate)==r.version && code(candidate)>code(installed)){"Pacote ou versão incompatível."}
            UpdateTrust.verify(signatures(installed),signatures(candidate),r.certificate)
            return file
        }catch(e:Exception){file.delete();throw e}
    }
}
