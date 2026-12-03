package dev.framex.nativeapp;

import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class SubtitleService {
 static final int LIMIT=2*1024*1024;
 static class Result {
  final int id; final String name,release; final int downloads;
  Result(int id,String name,String release,int downloads){this.id=id;this.name=name;this.release=release;this.downloads=downloads;}
  String label(){return "PT-BR • "+release+"\n"+downloads+" downloads • "+name;}
 }
 static byte[] read(InputStream in,int limit)throws IOException{
  if(in==null)throw new IOException("Arquivo não disponível.");
  try(InputStream src=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] buf=new byte[8192];int n;while((n=src.read(buf))!=-1){if(out.size()+n>limit)throw new IOException("Legenda excede 2 MB.");out.write(buf,0,n);}return out.toByteArray();
  }
 }
 static JSONObject request(String path,String key,JSONObject payload)throws Exception{
  URL url=new URL("https://api.opensubtitles.com/api/v1/"+path);
  HttpURLConnection c=(HttpURLConnection)url.openConnection();
  c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(15000);
  c.setRequestProperty("Api-Key",key);c.setRequestProperty("User-Agent","FrameXNative v0.5");c.setRequestProperty("Accept","application/json");
  try{
   if(payload!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream out=c.getOutputStream()){out.write(payload.toString().getBytes(StandardCharsets.UTF_8));}}
   int code=c.getResponseCode();if(code==401||code==403)throw new IOException("Chave OpenSubtitles inválida ou sem autorização.");
   if(code==429)throw new IOException("Limite de consultas atingido. Tente mais tarde.");
   if(code<200||code>=300)throw new IOException("OpenSubtitles respondeu "+code+".");
   return new JSONObject(new String(read(c.getInputStream(),LIMIT),StandardCharsets.UTF_8));
  }finally{c.disconnect();}
 }
 static List<Result> search(Catalog.Item item,String key)throws Exception{
  String query=item.title.toLowerCase(Locale.ROOT).trim(),year=MovieMetadata.year(item);
  Uri.Builder u=new Uri.Builder().appendQueryParameter("languages","pt-br").appendQueryParameter("query",query);
  if(!year.isEmpty())u.appendQueryParameter("year",year);
  JSONArray data=request("subtitles?"+u.build().getEncodedQuery(),key,null).getJSONArray("data");
  List<Result> list=new ArrayList<>();Set<Integer> seen=new HashSet<>();
  for(int j=0;j<Math.min(data.length(),40);j++){
   JSONObject a=data.getJSONObject(j).optJSONObject("attributes");if(a==null||!"pt-br".equalsIgnoreCase(a.optString("language")))continue;
   JSONObject feature=a.optJSONObject("feature_details");if(feature==null)continue;
   if(!MovieMetadata.titleMatch(item.title,feature.optString("title"))&&!MovieMetadata.titleMatch(item.title,feature.optString("movie_name")))continue;
   if(!year.isEmpty()&&!year.equals(feature.optString("year")))continue;
   JSONArray files=a.optJSONArray("files");if(files==null||files.length()!=1)continue;
   JSONObject f=files.getJSONObject(0);int id=f.optInt("file_id",-1);
   if(id>0&&seen.add(id))list.add(new Result(id,f.optString("file_name","Legenda"),a.optString("release","Versão não informada"),a.optInt("download_count",0)));
  }
  list.sort((a,b)->Integer.compare(b.downloads,a.downloads));return list;
 }
 static byte[] download(Result result,String key)throws Exception{
  JSONObject p=new JSONObject();p.put("file_id",result.id);p.put("sub_format","srt");
  String link=request("download",key,p).optString("link");
  URL u=new URL(link);String host=u.getHost().toLowerCase(Locale.ROOT);
  if(!"https".equals(u.getProtocol())||!(host.equals("opensubtitles.com")||host.endsWith(".opensubtitles.com")||host.equals("opensubtitles.org")||host.endsWith(".opensubtitles.org")))throw new IOException("Servidor de legenda não reconhecido.");
  // No application key is sent to the temporary download host.
  HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(15000);
  try{if(c.getResponseCode()!=200)throw new IOException("Download de legenda indisponível.");return read(c.getInputStream(),LIMIT);}finally{c.disconnect();}
 }
 static File save(File dir,byte[] raw)throws IOException{
  String value=new String(raw,StandardCharsets.UTF_8).replaceFirst("^\\uFEFF","");
  boolean vtt=value.startsWith("WEBVTT");
  if(!vtt&&!value.matches("(?s).*\\d{2}:\\d{2}:\\d{2}[,.]\\d{3}\\s*-->\\s*\\d{2}:\\d{2}:\\d{2}[,.]\\d{3}.*"))throw new IOException("Formato inválido. Use SRT ou WebVTT.");
  File f=File.createTempFile("legenda-",vtt?".vtt":".srt",dir);
  try(FileOutputStream out=new FileOutputStream(f)){out.write(raw);}catch(IOException ex){f.delete();throw ex;}
  return f;
 }
}
