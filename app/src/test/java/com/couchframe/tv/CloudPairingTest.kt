package com.couchframe.tv

import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
import java.security.spec.MGF1ParameterSpec
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

class CloudPairingTest {
    @Test fun encryptionAndNonceBinding(){
        val key=PairingCrypto.newKey()
        val nonce=PairingCrypto.nonce()
        val token="github_pat_"+ "A".repeat(82)
        val c=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        c.init(Cipher.ENCRYPT_MODE,key.public,OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA256,PSource.PSpecified.DEFAULT))
        val encrypted=c.doFinal("$nonce:$token".toByteArray())
        assertEquals(token,PairingCrypto.decrypt(key.private,encrypted,nonce))
        assertTrue(runCatching{PairingCrypto.decrypt(key.private,encrypted,PairingCrypto.nonce())}.isFailure)
        encrypted[0]=(encrypted[0].toInt() xor 1).toByte()
        assertTrue(runCatching{PairingCrypto.decrypt(key.private,encrypted,nonce)}.isFailure)
        assertFalse(PairingCrypto.validToken("ghp_legacy"))
        assertTrue(PairingCrypto.privateIp("192.168.0.10"))
        assertFalse(PairingCrypto.privateIp("8.8.8.8"))
    }
    @Test fun additiveSyncPreservesLocalHistoryAndSkipsHidden(){
        val old=JSONObject().put("origin","https://example.org/old.mp4").put("favorite",true).put("position",123).put("title","Local")
        val movies=mutableListOf(old)
        val list=listOf(CloudLibrary.Entry("old_item","Remote","https://example.org/old.mp4",0,false),CloudLibrary.Entry("new_item","New","https://example.org/new.mp4",42,false,"2024","/test.jpg","Synopsis",listOf("Drama")),CloudLibrary.Entry("hidden_item","Hidden","https://example.org/hidden.mp4",0,false))
        assertEquals(2,CloudMerge.merge(movies,list,setOf("hidden_item")))
        assertEquals(2,movies.size)
        assertEquals("Local",old.getString("title"))
        assertEquals(123,old.getInt("position"))
        assertTrue(old.getBoolean("favorite"))
        assertTrue(movies.first().getBoolean("cloud_pending"))
        assertEquals(42,movies.first().getJSONObject("meta").getInt("id"))
        assertEquals(0,CloudMerge.merge(movies,list,setOf("hidden_item")))
        assertEquals(0,CloudMerge.merge(movies,emptyList(),emptySet()))
        assertEquals(2,movies.size)
    }
}
