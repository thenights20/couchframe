package com.couchframe.tv

import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.MessageDigest
import java.security.spec.MGF1ParameterSpec
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

object PairingCrypto {
    const val TTL=180000L
    private val tokenPattern=Regex("github_pat_[A-Za-z0-9_]{20,180}")
    fun validToken(token:String)=tokenPattern.matches(token)
    fun newKey()=KeyPairGenerator.getInstance("RSA").apply{initialize(3072)}.generateKeyPair()
    fun nonce()=ByteArray(16).also{SecureRandom().nextBytes(it)}.joinToString(""){"%02x".format(it.toInt() and 255)}
    fun privateIp(ip:String):Boolean {
        val a=ip.split('.').map{it.toIntOrNull()?:return false}
        return a.size==4&&a.all{it in 0..255}&&(a[0]==10||a[0]==172&&a[1] in 16..31||a[0]==192&&a[1]==168)
    }
    fun decrypt(key:PrivateKey,packet:ByteArray,nonce:String):String {
        require(packet.size==384)
        val cipher=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        cipher.init(Cipher.DECRYPT_MODE,key,OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA256,PSource.PSpecified.DEFAULT))
        val plain=cipher.doFinal(packet)
        try{
            val text=String(plain,Charsets.UTF_8)
            val prefix=nonce+":"
            require(text.startsWith(prefix)&&MessageDigest.isEqual(text.substringBefore(':').toByteArray(),nonce.toByteArray()))
            return text.removePrefix(prefix).also{require(validToken(it))}
        }finally{plain.fill(0)}
    }
}
