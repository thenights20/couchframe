package com.couchframe.tv
object PlaybackRules {
    fun seek(position:Long,duration:Long,direction:Int,repeat:Int):Long {
        val seconds=when { repeat>=12 -> 60; repeat>=5 -> 30; else -> 10 }
        return (position+direction*seconds*1000L).coerceIn(0L,if(duration>0)duration else Long.MAX_VALUE)
    }
    fun time(ms:Long):String {
        val s=ms.coerceAtLeast(0)/1000
        return if(s>=3600) "%d:%02d:%02d".format(java.util.Locale.ROOT,s/3600,s/60%60,s%60) else "%02d:%02d".format(java.util.Locale.ROOT,s/60,s%60)
    }
    fun episode(name:String):Triple<String,Int,Int>? {
        val m=Regex("(?i)^(.+?)[ ._-]+S(\\d{1,2})E(\\d{1,3})(?:[^0-9]|$)").find(name)?:return null
        return Triple(m.groupValues[1].replace(Regex("[._-]+")," ").trim().lowercase(java.util.Locale.ROOT),m.groupValues[2].toInt(),m.groupValues[3].toInt())
    }
}
