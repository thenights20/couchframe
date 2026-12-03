package dev.framex.nativeapp;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import android.net.Uri;

final class Catalog {
 static final class Item {
  final String id,title,detail,torrent,art,source;
  Item(String id,String title,String detail,String torrent,String art,String source){this.id=id;this.title=title;this.detail=detail;this.torrent=torrent;this.art=art;this.source=source;}
 }
 static byte[] get(String url,int max) throws Exception {
  URL u=new URL(url);
  if(!u.getProtocol().equals("https"))throw new IOException("Endereço inseguro.");
  HttpURLConnection c=(HttpURLConnection)u.openConnection();
  c.setConnectTimeout(12000);c.setReadTimeout(20000);c.setRequestProperty("User-Agent","FrameXNative/0.1 (catalogo de midia livre)");
  try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] buf=new byte[16384];int n;while((n=in.read(buf))!=-1){if(out.size()+n>max)throw new IOException("Resposta muito grande.");out.write(buf,0,n);}return out.toByteArray();
  }finally{c.disconnect();}
 }
 static List<Item> web(String query){
  String[][] rows={{"big-buck-bunny","Big Buck Bunny","Animação • Blender Foundation"},{"sintel","Sintel","Fantasia • Blender Foundation"},{"tears-of-steel","Tears of Steel","Ficção científica • Blender Foundation"},{"cosmos-laundromat","Cosmos Laundromat","Animação • Blender Foundation"}};
  List<Item> out=new ArrayList<>();
  for(String[] r:rows)if((r[1]+" "+r[2]).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))out.add(new Item("web:"+r[0],r[1],r[2],"https://webtorrent.io/torrents/"+r[0]+".torrent","","WebTorrent Free Torrents"));
  return out;
 }
 static List<Item> archive(String query) throws Exception {
  String q=query.replaceAll("[^\\p{L}\\p{N} ]"," ").trim();
  String filter="mediatype:movies AND format:\"Archive BitTorrent\" AND (licenseurl:*creativecommons.org/publicdomain/* OR licenseurl:*creativecommons.org/licenses/by/* OR licenseurl:*creativecommons.org/licenses/by-sa/*)";
  if(!q.isEmpty())filter+=" AND ("+q+")";
  Uri u=Uri.parse("https://archive.org/advancedsearch.php").buildUpon().appendQueryParameter("q",filter).appendQueryParameter("fl[]","identifier").appendQueryParameter("fl[]","title").appendQueryParameter("fl[]","year").appendQueryParameter("fl[]","licenseurl").appendQueryParameter("rows","36").appendQueryParameter("page","1").appendQueryParameter("output","json").build();
  JSONArray docs=new JSONObject(new String(get(u.toString(),2_000_000),java.nio.charset.StandardCharsets.UTF_8)).getJSONObject("response").getJSONArray("docs");
  List<Item> out=new ArrayList<>();
  for(int i=0;i<docs.length();i++){
   JSONObject d=docs.getJSONObject(i);String id=d.optString("identifier"),license=d.optString("licenseurl");
   if(!id.matches("[A-Za-z0-9_.-]{1,180}")||!license.contains("creativecommons.org/"))continue;
   out.add(new Item("ia:"+id,d.optString("title",id),d.optString("year","")+" • licença aberta declarada","https://archive.org/download/"+id+"/"+id+"_archive.torrent","https://archive.org/services/img/"+id,"Internet Archive"));
  }return out;
 }
}
