package com.couchframe.tv

/** Pure trust rules shared by installed and downloaded APK inspection. No signature bypass. */
internal object UpdateTrust {
    private val fingerprint=Regex("[a-fA-F0-9]{64}")
    fun certificateSet(modern:Set<String>,legacy:Set<String>):Set<String> {
        // OEMs can omit SigningInfo for an archive even when GET_SIGNATURES is available.
        // Only fallback if the modern API reported no certificates; never hide a mismatch.
        val values=if(modern.isNotEmpty())modern else legacy
        require(values.all{fingerprint.matches(it)}){"Certificado inválido."}
        return values.map{it.lowercase(java.util.Locale.ROOT)}.toSet()
    }
    fun officialTag(tag:String)=tag.matches(Regex("v2\\.0\\.[0-9]+-ptbr"))
    fun isNewer(version:Long,installed:Long)=version>installed
    fun compatible(installed:Set<String>,advertised:String):Boolean =
        fingerprint.matches(advertised)&&installed==setOf(advertised.lowercase(java.util.Locale.ROOT))

    fun verify(installed:Set<String>,archive:Set<String>,advertised:String) {
        require(installed.isNotEmpty()){"Android não retornou o certificado do FrameXTV instalado."}
        require(archive.isNotEmpty()){"Android não retornou o certificado do APK baixado. Não foi possível validar a atualização."}
        require(compatible(installed,advertised)){"O certificado da release não corresponde à versão instalada."}
        require(archive==installed){"Assinatura diferente da versão instalada. Atualização bloqueada para sua segurança."}
    }
}
