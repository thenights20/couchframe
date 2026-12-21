package com.couchframe.tv

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.KeyPair
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** One-use LAN listener: only an RSA-OAEP encrypted credential is accepted. */
class LibraryPairing private constructor(private val ip:String,private val keys:KeyPair):NanoHTTPD(ip,0){
    private val nonce=PairingCrypto.nonce()
    private val started=SystemClock.elapsedRealtime()
    private val used=AtomicBoolean(false)
    private val attempts=AtomicInteger(0)
    @Volatile var received:((String)->Unit)?=null
    private fun b64(bytes:ByteArray)=Base64.encodeToString(bytes,Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    fun qr():Bitmap {
        val config=JSONObject().put("v",1).put("ip",ip).put("port",listeningPort).put("nonce",nonce).put("key",b64(keys.public.encoded))
        val address="https://thenights20.github.io/couchframe/pair.html#"+b64(config.toString().toByteArray(Charsets.UTF_8))
        val matrix=QRCodeWriter().encode(address,BarcodeFormat.QR_CODE,720,720)
        return Bitmap.createBitmap(IntArray(720*720){i->if(matrix[i%720,i/720])Color.BLACK else Color.WHITE},720,720,Bitmap.Config.ARGB_8888)
    }
    override fun serve(session:IHTTPSession):Response {
        fun reply(status:Response.Status,text:String)=newFixedLengthResponse(status,"text/plain; charset=UTF-8",text).apply{
            addHeader("Cache-Control","no-store");addHeader("Referrer-Policy","no-referrer");addHeader("X-Content-Type-Options","nosniff")
            addHeader("Content-Security-Policy","default-src 'none'; frame-ancestors 'none'")
        }
        if(session.uri!="/pair/"+nonce||session.method!=Method.GET||used.get()||SystemClock.elapsedRealtime()-started>PairingCrypto.TTL)
            return reply(Response.Status.NOT_FOUND,"Sessão inválida ou expirada.")
        if(attempts.incrementAndGet()>5)return reply(Response.Status.FORBIDDEN,"Abra um novo QR Code na TV.")
        val value=session.parameters["packet"]?.singleOrNull().orEmpty()
        if(!value.matches(Regex("[A-Za-z0-9_-]{512}")))return reply(Response.Status.BAD_REQUEST,"Envio inválido.")
        val token=runCatching{PairingCrypto.decrypt(keys.private,Base64.decode(value,Base64.URL_SAFE or Base64.NO_WRAP),nonce)}.getOrNull()
            ?:return reply(Response.Status.BAD_REQUEST,"Envio inválido.")
        if(!used.compareAndSet(false,true))return reply(Response.Status.NOT_FOUND,"Sessão encerrada.")
        received?.invoke(token)
        return reply(Response.Status.OK,"Recebido. Confirme na televisão para concluir o pareamento.")
    }
    companion object {
        fun create():LibraryPairing {
            val ip=NetworkInterface.getNetworkInterfaces().toList().filter{it.isUp&&!it.isLoopback}
                .flatMap{it.inetAddresses.toList()}.filterIsInstance<Inet4Address>().mapNotNull{it.hostAddress}
                .firstOrNull{PairingCrypto.privateIp(it)}?:error("Rede local indisponível.")
            return LibraryPairing(ip,PairingCrypto.newKey())
        }
    }
}
