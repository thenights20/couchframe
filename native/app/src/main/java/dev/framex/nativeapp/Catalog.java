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
 static String normalized(String s){
  return java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim();
 }
 static boolean matches(String query,String text){String hay=normalized(text);for(String token:normalized(query).split("\\s+"))if(!hay.contains(token))return false;return true;}
 static final String[][] OPEN_FILMS={
  {"big-buck-bunny","Big Buck Bunny","Animação • 2008 • CC BY 3.0","coelho grande desenho","Big%20Buck%20Bunny.torrent"},
  {"sintel","Sintel","Fantasia • 2010 • CC BY 3.0","dragão aventura animação","Sintel.torrent"},
  {"tears-of-steel","Tears of Steel","Ficção científica • 2012 • CC BY 3.0","lágrimas de aço robôs","Tears%20of%20Steel.torrent"},
  {"cosmos-laundromat","Cosmos Laundromat","Animação • 2015 • CC BY 4.0","lavanderia cósmica fantasia",""}
 };
 static List<Item> web(String query){
  List<Item> out=new ArrayList<>();
  for(String[] r:OPEN_FILMS)if(matches(query,r[1]+" "+r[2]+" "+r[3]))out.add(new Item("web:"+r[0],r[1],r[2],"https://webtorrent.io/torrents/"+r[0]+".torrent","","WebTorrent Free Torrents"));
  return out;
 }
 static List<Item> licensed(String query){
  List<Item> out=new ArrayList<>();
  for(String[] r:OPEN_FILMS)if(!r[4].isEmpty()&&matches(query,r[1]+" "+r[2]+" "+r[3]))out.add(new Item("ut:"+r[0],r[1],r[2]+" • fonte alternativa","https://d2rkvwn9o31ezi.cloudfront.net/"+r[4],"","µTorrent • amostras licenciadas"));
  return out;
 }
 static boolean openLicense(String value){
  try{
   URI u=new URI(value.trim());String host=u.getHost();
   if(!"creativecommons.org".equalsIgnoreCase(host)&&!"www.creativecommons.org".equalsIgnoreCase(host))return false;
   if(!"https".equalsIgnoreCase(u.getScheme())&&!"http".equalsIgnoreCase(u.getScheme()))return false;
   String p=u.getPath();
   return p!=null&&p.matches("^/(?:publicdomain/(?:zero|mark)/[0-9.]+|licenses/(?:by|by-sa)/[0-9.]+(?:/[a-z]{2})?|licenses/publicdomain)/?$");
  }catch(Exception ex){return false;}
 }
 static String licenseValue(JSONObject d){
  Object value=d.opt("licenseurl");if(value instanceof JSONArray){JSONArray a=(JSONArray)value;for(int i=0;i<a.length();i++){String s=a.optString(i);if(openLicense(s))return s;}return "";}
  String s=d.optString("licenseurl");return openLicense(s)?s:"";
 }
 static List<Item> archive(String query) throws Exception {
  String q=query.replaceAll("[^\\p{L}\\p{N} ]"," ").trim();
  String filter="mediatype:movies AND (licenseurl:*creativecommons.org/publicdomain/* OR licenseurl:*creativecommons.org/licenses/publicdomain* OR licenseurl:*creativecommons.org/licenses/by/* OR licenseurl:*creativecommons.org/licenses/by-sa/*)";
  if(!q.isEmpty()){
   StringBuilder tokens=new StringBuilder();for(String t:q.split("\\s+")){if(tokens.length()>0)tokens.append(" AND ");tokens.append('"').append(t).append('"');}
   filter+=" AND ("+tokens+")";
  }
  Uri u=Uri.parse("https://archive.org/advancedsearch.php").buildUpon().appendQueryParameter("q",filter).appendQueryParameter("fl[]","identifier").appendQueryParameter("fl[]","title").appendQueryParameter("fl[]","year").appendQueryParameter("fl[]","licenseurl").appendQueryParameter("fl[]","format").appendQueryParameter("rows","80").appendQueryParameter("page","1").appendQueryParameter("output","json").build();
  JSONArray docs=new JSONObject(new String(get(u.toString(),4_000_000),java.nio.charset.StandardCharsets.UTF_8)).getJSONObject("response").getJSONArray("docs");
  List<Item> out=new ArrayList<>();Set<String> ids=new HashSet<>();
  for(int i=0;i<docs.length();i++){
   JSONObject d=docs.getJSONObject(i);String id=d.optString("identifier"),license=licenseValue(d);
   if(!id.matches("[A-Za-z0-9_.-]{1,180}")||license.isEmpty()||!ids.add(id))continue;
   if(!d.optString("format").toLowerCase(Locale.ROOT).contains("archive bittorrent"))continue;
   out.add(new Item("ia:"+id,d.optString("title",id),d.optString("year","")+" • licença aberta declarada","https://archive.org/download/"+id+"/"+id+"_archive.torrent","https://archive.org/services/img/"+id,"Internet Archive"));
  }return out;
 }
}
