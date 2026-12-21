package com.couchframe.tv

import java.net.*
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.ArrayDeque

/** Bounded, concurrent IPv4 BEP5 get_peers lookup; no announce_peer or serving data. */
class DhtLookup internal constructor(
    private val hash:ByteArray,
    private val hints:List<InetSocketAddress> = emptyList(),
    private val testBootstrap:List<InetSocketAddress>? = null
):AutoCloseable {
    private val random=SecureRandom()
    private val id=ByteArray(20).also{random.nextBytes(it)}
    @Volatile private var closed=false
    @Volatile private var socket:DatagramSocket?=null
    internal var responsiveNodes:List<InetSocketAddress> = emptyList();private set
    private data class Node(val address:InetSocketAddress,val id:ByteArray)
    private data class Request(val address:InetSocketAddress,val expires:Long)
    fun query():List<InetSocketAddress>{
        val seeds=ArrayDeque<InetSocketAddress>()
        if(testBootstrap!=null)seeds.addAll(testBootstrap)
        else {
            seeds.addAll(hints.filter{it.address is Inet4Address&&PublicPeers.allowed(it.address)}.take(8))
            for(host in listOf("router.bittorrent.com","router.utorrent.com","dht.transmissionbt.com")){
                if(closed)break
                runCatching{InetAddress.getAllByName(host).filter{it is Inet4Address&&PublicPeers.allowed(it)}.take(2).forEach{seeds.add(InetSocketAddress(it,6881))}}
            }
        }
        val candidates=mutableMapOf<InetSocketAddress,Node>()
        val seen=mutableSetOf<InetSocketAddress>();val peers=linkedSetOf<InetSocketAddress>()
        val responses=linkedMapOf<InetSocketAddress,Node>()
        val pending=mutableMapOf<Int,Request>()
        val s=DatagramSocket();socket=s
        val end=System.nanoTime()+14_000_000_000L
        try{
            s.soTimeout=200
            while(!closed&&System.nanoTime()<end&&peers.size<40){
                val now=System.nanoTime()
                pending.entries.removeAll{it.value.expires<=now}
                while(pending.size<6&&seen.size<96){
                    val node=if(seeds.isNotEmpty())seeds.removeFirst() else {
                        val closest=candidates.values.minWithOrNull(Comparator{a,b->PublicPeers.compareDistance(a.id,b.id,hash)})?:break
                        candidates.remove(closest.address);closest.address
                    }
                    if(!seen.add(node))continue
                    var tx=random.nextInt()
                    while(tx in pending)tx=random.nextInt()
                    val msg="d1:ad2:id20:".toByteArray()+id+"9:info_hash20:".toByteArray()+hash+
                        "4:wantl2:n4ee1:q9:get_peers1:t4:".toByteArray()+
                        ByteBuffer.allocate(4).putInt(tx).array()+"1:y1:qe".toByteArray()
                    if(runCatching{s.send(DatagramPacket(msg,msg.size,node))}.isSuccess)
                        pending[tx]=Request(node,System.nanoTime()+1_500_000_000L)
                }
                if(pending.isEmpty())break
                val packet=DatagramPacket(ByteArray(8192),8192)
                try{s.receive(packet)}catch(_:SocketTimeoutException){continue}catch(_:SocketException){break}
                runCatching{
                    val r=Bencode.parse(packet.data.copyOf(packet.length))
                    val txBytes=r.get("t")?.bytes()?:return@runCatching
                    if(txBytes.size!=4)return@runCatching
                    val tx=ByteBuffer.wrap(txBytes).int
                    val request=pending[tx]?:return@runCatching
                    if(request.address!=packet.socketAddress||r.get("y")?.text()!="r")return@runCatching
                    val response=r.get("r")?:return@runCatching
                    val nodeId=response.get("id")?.bytes()?:return@runCatching
                    if(nodeId.size!=20)return@runCatching
                    pending.remove(tx)
                    responses[request.address]=Node(request.address,nodeId)
                    response.get("values")?.list()?.forEach{v->
                        val b=v.bytes()
                        if(b.size==6||b.size==18)PublicPeers.address(b,0,b.size-2)?.let{if(peers.size<80)peers.add(it)}
                    }
                    val nodes=response.get("nodes")?.bytes()?:byteArrayOf()
                    if(nodes.size%26==0)for(i in 0 until minOf(nodes.size/26,64)){
                        val address=PublicPeers.address(nodes,i*26+20)?:continue
                        if(address !in seen)candidates.putIfAbsent(address,Node(address,nodes.copyOfRange(i*26,i*26+20)))
                    }
                    if(candidates.size>192){
                        val keep=candidates.values.sortedWith(Comparator{a,b->PublicPeers.compareDistance(a.id,b.id,hash)}).take(192)
                        candidates.clear();keep.forEach{candidates[it.address]=it}
                    }
                }
            }
        }finally{
            s.close();socket=null
            responsiveNodes=responses.values.sortedWith(Comparator{a,b->PublicPeers.compareDistance(a.id,b.id,hash)}).take(8).map{it.address}
        }
        return peers.toList()
    }
    override fun close(){closed=true;socket?.close()}
}
