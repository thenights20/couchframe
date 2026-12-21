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
    private fun flags()=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    @Suppress("DEPRECATION")
    private fun signatures(info:PackageInfo):Set<String> {
        val certs=if(Build.VERSION.SDK_INT>=28)info.signingInfo?.apkContentsSigners else info.signatures
        return certs.orEmpty().map{sha(it.toByteArray())}.toSet()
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
    @Synchronized fun latest(context:Context):Release? {
        val installed=code(context.packageManager.getPackageInfo(context.packageName,0))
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
        for(i in 0 until releases.length()){
            val r=releases.getJSONObject(i)
            val tag=r.optString("tag_name")
            if(r.optBoolean("draft")||!tag.matches(Regex("v2\\.0\\.[0-9]+-ptbr")))continue
            val version=Regex("(?m)^android-version-code: ([0-9]+)\\s*$").find(r.optString("body"))?.groupValues?.get(1)?.toLongOrNull()?:continue
            if(version<=installed)continue
            val cert=Regex("(?m)^android-certificate-sha256: ([a-fA-F0-9]{64})\\s*$").find(r.optString("body"))?.groupValues?.get(1)?.lowercase()?:continue
            if(cert !in signatures(context.packageManager.getPackageInfo(context.packageName,flags())))continue
            val a=r.optJSONArray("assets")?:continue
            for(j in 0 until a.length()){
                val item=a.getJSONObject(j)
                val size=item.optLong("size")
                val hash=item.optString("digest").removePrefix("sha256:")
                val url=item.optString("browser_download_url")
                if(item.optString("name")==assetName && url=="https://github.com/$repo/releases/download/$tag/$assetName" &&
                    size in 1..maxApk && hash.matches(Regex("[a-fA-F0-9]{64}")))result.add(Release(tag,version,url,size,hash.lowercase(),cert))
            }
        }
        return result.maxByOrNull{it.version}
    }
    private fun java.io.InputStream.readNBytesCompat(limit:Int):ByteArray {
        val out=java.io.ByteArrayOutputStream()
        val buffer=ByteArray(8192)
        while(true){val n=read(buffer);if(n<0)break;require(out.size()+n<=limit){"Resposta muito grande."};out.write(buffer,0,n)}
        return out.toByteArray()
    }
    fun download(context:Context,r:Release):File {
        require(r.certificate in signatures(context.packageManager.getPackageInfo(context.packageName,flags()))){"Certificado não corresponde ao instalado."}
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
            val trusted=signatures(installed)
            require(trusted.isNotEmpty() && signatures(candidate)==trusted){"Assinatura diferente da versão instalada. Atualização bloqueada para sua segurança."}
            return file
        }catch(e:Exception){file.delete();throw e}
    }
}
