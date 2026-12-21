package com.couchframe.tv

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Tracks
import org.json.JSONObject

object QualityInfo {
    fun label(width:Int,height:Int):String=when {
        width>=3800 && height>=1600 || height>=2160 -> "4K UHD"
        height>=1440 -> "1440p"
        height>=1080 || width>=1900 && height>=800 -> "1080p"
        height>0 -> "${height}p"
        else -> "Não verificada"
    }
    fun hdr(f:Format):String=when{
        f.sampleMimeType=="video/dolby-vision"||f.codecs.orEmpty().startsWith("dv") -> "Dolby Vision"
        f.colorInfo?.colorTransfer==C.COLOR_TRANSFER_ST2084 -> "HDR (PQ)"
        f.colorInfo?.colorTransfer==C.COLOR_TRANSFER_HLG -> "HDR HLG"
        else -> ""
    }
    fun source(tracks:Tracks):Format?=tracks.groups.filter{it.type==C.TRACK_TYPE_VIDEO}.flatMap{g->(0 until g.length).map{g.getTrackFormat(it)}}.filter{it.width>0&&it.height>0}.maxByOrNull{it.width.toLong()*it.height}
    fun describe(f:Format):JSONObject=JSONObject().put("width",f.width).put("height",f.height).put("codec",f.sampleMimeType.orEmpty())
        .put("hdr",hdr(f)).put("fps",if(f.frameRate>0)f.frameRate.toDouble() else 0.0).put("bitrate",f.bitrate.coerceAtLeast(0))
    fun summary(o:JSONObject?):String=if(o==null)"Qualidade não verificada" else label(o.optInt("width"),o.optInt("height"))+" • "+o.optInt("width")+" × "+o.optInt("height")+
        o.optString("hdr").takeIf{it.isNotBlank()}?.let{" • $it"}.orEmpty()
}
