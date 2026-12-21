package com.couchframe.tv

import java.net.*
import java.security.SecureRandom
import java.util.ArrayDeque

/** Bounded IPv4 BEP5 get_peers lookup; no announcing or serving data. */
class DhtLookup(private val hash:ByteArray):AutoCloseable {
    private val random=SecureRandom()
    private val id=ByteArray(20).also{random.nextBytes(it)}
    @Volatile private var closed=false
    @Volatile private var socket:DatagramSocket?=null
    private fun publicAddress(a:InetAddress)=a is Inet4Address&&!a.isLoopbackAddress&&!a.isSiteLocalAddress&&!a.isAnyLocalAddress&&!a.isLinkLocalAddress&&!a.isMulticastAddress
    private fun address(b:ByteArray,offset:Int):InetSocketAddress?{
        if(offset<0||offset+6>b.size)return null
        val ip=InetAddress.getByAddress(b.copyOfRange(offset,offset+4))
        val port=(b[offset+4].toInt() and 255)*256+(b[offset+5].toInt() and 255)
        return if(publicAddress(ip)&&port>0)InetSocketAddress(ip,port) else null
    }
    fun query():List<InetSocketAddress>{
        val pending=ArrayDeque<InetSocketAddress>()
        for(host in listOf("router.bittorrent.com","router.utorrent.com","dht.transmissionbt.com")){
            if(closed)break
            runCatching{InetAddress.getAllByName(host).filter{publicAddress(it)}.take(2).forEach{pending.add(InetSocketAddress(it,6881))}}
        }
        val seen=mutableSetOf<InetSocketAddress>();val peers=linkedSetOf<InetSocketAddress>()
        val s=DatagramSocket();socket=s
        val end=System.nanoTime()+14_000_000_000L
        try{
            s.soTimeout=700
            while(!closed&&System.nanoTime()<end&&pending.isNotEmpty()&&seen.size<36&&peers.size<24){
                val node=pending.removeFirst();if(!seen.add(node))continue
                val tx=ByteArray(4).also{random.nextBytes(it)}
                val msg="d1:ad2:id20:".toByteArray()+id+"9:info_hash20:".toByteArray()+hash+"e1:q9:get_peers1:t4:".toByteArray()+tx+"1:y1:qe".toByteArray()
                runCatching{
                    s.connect(node);s.send(DatagramPacket(msg,msg.size));val packet=DatagramPacket(ByteArray(8192),8192);s.receive(packet)
                    val r=Bencode.parse(packet.data.copyOf(packet.length));require(r.get("t")?.bytes()?.contentEquals(tx)==true&&r.get("y")?.text()=="r")
                    val response=r.get("r")?:return@runCatching
                    response.get("values")?.list()?.forEach{v->val b=v.bytes();if(b.size==6)address(b,0)?.let{peers.add(it)}}
                    val nodes=response.get("nodes")?.bytes()?:byteArrayOf()
                    val candidates=(0 until nodes.size/26).mapNotNull{i->address(nodes,i*26+20)?.let{a->
                        val score=(0 until 20).map{j->(nodes[i*26+j].toInt() xor hash[j].toInt()) and 255}
                        a to score
                    }}.sortedWith(Comparator{a,b->var c=0;for(i in 0 until 20){c=a.second[i]-b.second[i];if(c!=0)break};c})
                    candidates.take(12).forEach{if(it.first !in seen&&!pending.contains(it.first)&&pending.size<72)pending.addFirst(it.first)}
                }
            }
        }finally{s.close();socket=null}
        return peers.toList()
    }
    override fun close(){closed=true;socket?.close()}
}
