package com.couchframe.tv
object PlaybackRules {
    enum class Launch { NATIVE, DRIVE_PREVIEW, WEB_PAGE, UNAVAILABLE }
    /** Drive previews require explicit consent; known media without partial access never opens in a browser. */
    fun launchRoute(video:Boolean?,partial:Boolean,drive:Boolean,directCandidate:Boolean):Launch = when {
        video==true && partial -> Launch.NATIVE
        drive -> Launch.DRIVE_PREVIEW
        video==true || directCandidate -> Launch.UNAVAILABLE
        else -> Launch.WEB_PAGE
    }
    enum class Route { NATIVE, PROVIDER, UNAVAILABLE }
    fun route(video:Boolean,partial:Boolean,drivePreview:Boolean):Route = when{
        video&&partial->Route.NATIVE
        drivePreview||!video->Route.PROVIDER
        else->Route.UNAVAILABLE
    }
    fun onProbeFailure(drivePreview:Boolean,directCandidate:Boolean):Route =
        if(drivePreview||!directCandidate)Route.PROVIDER else Route.UNAVAILABLE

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
