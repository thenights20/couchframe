package com.couchframe.tv

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import fi.iki.elonen.NanoHTTPD
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Ephemeral, one-use LAN inbox. No catalog, credentials, or downloads are exposed. */
class PhoneInbox(private val received: (String)->Unit) : NanoHTTPD(0) {
    private val token=UUID.randomUUID().toString().replace("-","")
    private val used=AtomicBoolean(false)
    private val started=System.currentTimeMillis()
    private val ip: String = NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.hostAddress
        ?: error("Sem endereço de rede local.")
    fun address()="http://$ip:$listeningPort/$token"
    fun qr(): Bitmap {
        val matrix=QRCodeWriter().encode(address(),BarcodeFormat.QR_CODE,440,440)
        val pixels=IntArray(440*440) { i -> if(matrix[i%440,i/440]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels,440,440,Bitmap.Config.ARGB_8888)
    }
    override fun serve(session: IHTTPSession): Response {
        fun reply(status:Response.Status,text:String)=newFixedLengthResponse(status,"text/html; charset=UTF-8",text).apply {
            addHeader("Cache-Control","no-store")
            addHeader("Referrer-Policy","no-referrer")
            addHeader("X-Content-Type-Options","nosniff")
            addHeader("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'")
        }
        if(session.uri!="/$token" || used.get() || System.currentTimeMillis()-started>120000)
            return reply(Response.Status.NOT_FOUND,"Sessão expirada")
        if(session.method==Method.GET) return reply(Response.Status.OK,
            """<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>FrameXTV</title><body style="background:#101014;color:white;font:18px sans-serif;padding:24px"><h1>FrameXTV</h1><form method="post"><label>Link HTTPS, Magnet ou código Downloader<br><input name="link" required maxlength="4096" style="width:95%;padding:12px"></label><p><button style="padding:12px">Enviar à TV</button></p></form><p>O envio será confirmado na TV. Use somente arquivos autorizados; não envie links privados.</p></body></html>""")
        if(session.method!=Method.POST) return reply(Response.Status.METHOD_NOT_ALLOWED,"Método inválido")
        val length=session.headers["content-length"]?.toLongOrNull() ?: 0
        if(length !in 1L..16384L)return reply(Response.Status.BAD_REQUEST,"Tamanho inválido")
        try {
            session.parseBody(HashMap<String,String>())
            val value=session.parameters["link"]?.singleOrNull()?.trim().orEmpty()
            if(value.length !in 3..4096 || runCatching { if(value.startsWith("magnet:",true))Magnet.parse(value) else SourceResolver.normalize(value) }.isFailure)
                return reply(Response.Status.BAD_REQUEST,"Link inválido")
            if(!used.compareAndSet(false,true))return reply(Response.Status.NOT_FOUND,"Sessão encerrada")
            received(value)
            return reply(Response.Status.OK,"Link encaminhado. Confirme na televisão.")
        } catch (_:Exception) { return reply(Response.Status.BAD_REQUEST,"Dados inválidos") }
    }
}
