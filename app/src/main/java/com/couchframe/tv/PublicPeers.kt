package com.couchframe.tv

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress

/** Compact peer records are untrusted; reject local/special-use addresses without DNS. */
internal object PublicPeers {
    fun allowed(ip:InetAddress):Boolean {
        if(ip.isAnyLocalAddress||ip.isLoopbackAddress||ip.isSiteLocalAddress||
            ip.isLinkLocalAddress||ip.isMulticastAddress)return false
        val b=ip.address.map{it.toInt() and 255}
        if(ip is Inet4Address) {
            val a=b[0];val c=b[1];val d=b[2]
            return a in 1..223 && !(a==100&&c in 64..127) &&
                !(a==192&&c==0&&d in listOf(0,2)) && !(a==198&&c in 18..19) &&
                !(a==198&&c==51&&d==100) && !(a==203&&c==0&&d==113)
        }
        // Global unicast only; exclude documentation and IPv4-mapped/scope-local forms.
        return b.size==16 && b[0] in 0x20..0x3f &&
            !(b[0]==0x20&&b[1]==1&&b[2]==0x0d&&b[3]==0xb8)
    }
    fun address(bytes:ByteArray,offset:Int,width:Int=4):InetSocketAddress? {
        if(width !in listOf(4,16)||offset<0||offset>bytes.size-width-2)return null
        val ip=InetAddress.getByAddress(bytes.copyOfRange(offset,offset+width))
        if(width==16&&ip !is Inet6Address)return null
        val port=((bytes[offset+width].toInt() and 255) shl 8) or (bytes[offset+width+1].toInt() and 255)
        return if(port>0&&allowed(ip))InetSocketAddress(ip,port) else null
    }
    fun compact(bytes:ByteArray,width:Int=4):List<InetSocketAddress> {
        val stride=width+2
        require(width in listOf(4,16)&&bytes.size%stride==0)
        return (0 until minOf(bytes.size,stride*300) step stride).mapNotNull{address(bytes,it,width)}.distinct()
    }
    fun compareDistance(a:ByteArray,b:ByteArray,target:ByteArray):Int {
        require(a.size==20&&b.size==20&&target.size==20)
        for(i in target.indices) {
            val x=(a[i].toInt() xor target[i].toInt()) and 255
            val y=(b[i].toInt() xor target[i].toInt()) and 255
            if(x!=y)return x-y
        }
        return 0
    }
}
