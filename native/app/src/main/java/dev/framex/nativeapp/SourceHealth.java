package dev.framex.nativeapp;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.libtorrent4j.*;

// Read-only tracker scrape, no peer connection and no video download.
final class SourceHealth {
 static class Report {
  final Catalog.Item item; final int seeds,leeches; final String resolution,files,state;
  Report(Catalog.Item i,int s,int l,String r,String f,String state){item=i;seeds=s;leeches=l;resolution=r;files=f;this.state=state;}
  String line(){return item.source+"\n"+resolution+" • "+(seeds<0?"Seeds não informados":seeds+" seeds (tracker)")+(leeches<0?"":" • "+leeches+" leechers")+"\n"+state+" • "+files;}
 }
 static String resolution(String name){
  String n=name.toLowerCase(Locale.ROOT);
  if(n.matches(".*(?:2160p|\\b4k\\b|3840[x_ -]2160).*"))return "4K indicada";
  if(n.matches(".*(?:1080p|1920[x_ -]1080).*"))return "1080p indicada";
  if(n.matches(".*(?:720p|1280[x_ -]720).*"))return "720p indicada";
  if(n.matches(".*(?:480p|854[x_ -]480).*"))return "480p indicada";
  return "Resolução a confirmar";
 }
 static Report inspect(Catalog.Item i){
  try{
   byte[] data=Catalog.get(i.torrent,16*1024*1024);
   TorrentInfo ti=new TorrentInfo(data);if(!ti.isValid())throw new IllegalArgumentException("Torrent inválido");
   FileStorage fs=ti.files();int videos=0;Set<String> res=new LinkedHashSet<>();
   for(int n=0;n<Math.min(fs.numFiles(),2000);n++){String p=fs.filePath(n);if(p.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|mkv|webm|m4v|ts)$")&&fs.fileSize(n)>0&&fs.fileSize(n)<=TorrentEngine.MAX_VIDEO){videos++;res.add(resolution(p));}}
   if(videos==0)return new Report(i,-1,-1,"Sem vídeo compatível","0 arquivos","Metadados válidos");
   int[] counts={-1,-1};String raw=new String(data,StandardCharsets.ISO_8859_1);
   // Only scrape this known public tracker when it is listed in the authorized torrent.
   if(raw.contains("udp://tracker.opentrackr.org:1337"))try{counts=scrape(ti.infoHash().toHex());}catch(Exception ignored){}
   return new Report(i,counts[0],counts[1],String.join(" / ",res),videos+" vídeo(s)","Torrent válido; licença conforme catálogo");
  }catch(Throwable e){return new Report(i,-1,-1,"Resolução a confirmar","Sem dados","Fonte não verificada nesta consulta");}
 }
 static int[] scrape(String hash)throws Exception{
  if(!hash.matches("[a-fA-F0-9]{40}"))throw new IllegalArgumentException();
  byte[] ih=new byte[20];for(int i=0;i<20;i++)ih[i]=(byte)Integer.parseInt(hash.substring(i*2,i*2+2),16);
  InetAddress address=InetAddress.getByName("tracker.opentrackr.org");java.security.SecureRandom rnd=new java.security.SecureRandom();
  try(DatagramSocket sock=new DatagramSocket()){
   sock.connect(address,1337);sock.setSoTimeout(3500);int tx=rnd.nextInt();
   ByteBuffer request=ByteBuffer.allocate(16).putLong(0x41727101980L).putInt(0).putInt(tx);
   sock.send(new DatagramPacket(request.array(),16,address,1337));byte[] buf=new byte[128];DatagramPacket reply=new DatagramPacket(buf,buf.length);sock.receive(reply);
   if(reply.getLength()<16)throw new IllegalStateException("Resposta incompleta");
   ByteBuffer b=ByteBuffer.wrap(buf,0,reply.getLength());if(b.getInt()!=0||b.getInt()!=tx)throw new IllegalStateException("Resposta inválida");
   long connection=b.getLong();tx=rnd.nextInt();request=ByteBuffer.allocate(36).putLong(connection).putInt(2).putInt(tx).put(ih);
   sock.send(new DatagramPacket(request.array(),36,address,1337));reply.setLength(buf.length);sock.receive(reply);
   if(reply.getLength()<20)throw new IllegalStateException("Scrape indisponível");
   b=ByteBuffer.wrap(buf,0,reply.getLength());if(b.getInt()!=2||b.getInt()!=tx)throw new IllegalStateException("Resposta inválida");
   int seeds=b.getInt();b.getInt();int leeches=b.getInt();return new int[]{Math.max(-1,seeds),Math.max(-1,leeches)};
  }
 }
}
