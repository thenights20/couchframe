package dev.framex.nativeapp;
import android.net.Uri;
import org.json.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class MovieMetadata {
 static final class Info {
  final String title,poster,synopsis,details,credit;
  Info(String t,String p,String s,String d,String c){title=t;poster=p;synopsis=s;details=d;credit=c;}
 }
 static final Map<String,Info> CACHE=new ConcurrentHashMap<>();
 static JSONObject json(Uri u)throws Exception{return new JSONObject(new String(Catalog.get(u.toString(),1500000),java.nio.charset.StandardCharsets.UTF_8));}
 static String clean(String s){return Catalog.normalized(s).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();}
 static String year(Catalog.Item i){java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\b(?:18|19|20)\\d{2}\\b").matcher(i.detail);return m.find()?m.group():"";}
 static boolean titleMatch(String a,String b){return !clean(a).isEmpty()&&clean(a).equals(clean(b));}
 static Info tmdb(Catalog.Item i,String key)throws Exception{
  Uri.Builder b=Uri.parse("https://api.themoviedb.org/3/search/movie").buildUpon().appendQueryParameter("api_key",key).appendQueryParameter("language","pt-BR").appendQueryParameter("include_adult","false").appendQueryParameter("query",i.title);
  String y=year(i);if(!y.isEmpty())b.appendQueryParameter("year",y);
  JSONArray results=json(b.build()).getJSONArray("results");
  JSONObject match=null;for(int j=0;j<results.length();j++){
   JSONObject o=results.getJSONObject(j);String date=o.optString("release_date");
   if(!y.isEmpty()&&!date.startsWith(y))continue;
   if(!titleMatch(i.title,o.optString("title"))&&!titleMatch(i.title,o.optString("original_title")))continue;
   if(match!=null)return null;match=o;
  }
  if(match==null)return null;
  String p=match.optString("poster_path","");if(!p.matches("/[A-Za-z0-9_.-]+"))p="";
  String date=match.optString("release_date"),overview=match.optString("overview","");
  if(p.isEmpty()&&overview.isEmpty())return null;
  return new Info(match.optString("title",i.title),p.isEmpty()?i.art:"https://image.tmdb.org/t/p/w342"+p,overview.isEmpty()?"Sinopse em português não disponível.":overview,date.length()>=4?date.substring(0,4):"", "TMDB • Este produto usa a API TMDB, mas não é endossado nem certificado pelo TMDB.");
 }
 static Info wiki(Catalog.Item i)throws Exception{
  Uri u=Uri.parse("https://pt.wikipedia.org/w/api.php").buildUpon().appendQueryParameter("action","query").appendQueryParameter("format","json").appendQueryParameter("formatversion","2").appendQueryParameter("redirects","1").appendQueryParameter("titles",i.title+"|"+i.title+" (filme)").appendQueryParameter("prop","extracts|pageimages|description|info|pageprops").appendQueryParameter("exintro","1").appendQueryParameter("explaintext","1").appendQueryParameter("exchars","1200").appendQueryParameter("piprop","thumbnail").appendQueryParameter("pithumbsize","360").appendQueryParameter("inprop","url").build();
  JSONArray pages=json(u).getJSONObject("query").getJSONArray("pages");for(int j=0;j<pages.length();j++){
   JSONObject o=pages.getJSONObject(j);String t=o.optString("title"),desc=o.optString("description"),s=o.optString("extract");
   if(o.has("missing")||s.isEmpty()||(o.optJSONObject("pageprops")!=null&&o.getJSONObject("pageprops").has("disambiguation")))continue;
   if(!titleMatch(i.title,t.replaceFirst(" \\(filme\\)$",""))||!clean(desc+" "+s).matches("(?s).*(\\bfilme\\b|\\bcurta metragem\\b|\\banimacao\\b).*"))continue;
   String y=year(i);if(!y.isEmpty()&&!s.contains(y))continue;
   JSONObject image=o.optJSONObject("thumbnail");String p=image==null?i.art:image.optString("source",i.art);
   return new Info(t.replaceFirst(" \\(filme\\)$",""),p,s,"","Wikipédia em português • CC BY-SA • "+o.optString("fullurl"));
  }return null;
 }
 static Info archiveInfo(Catalog.Item i)throws Exception{
  if(!i.id.startsWith("ia:"))return null;String id=i.id.substring(3);
  if(!id.matches("[A-Za-z0-9_.-]{1,180}"))return null;
  JSONObject d=json(Uri.parse("https://archive.org/metadata/"+id)).getJSONObject("metadata");
  String language=d.optString("language","").toLowerCase(Locale.ROOT);
  if(!language.matches("(?s).*(?:\\bpor\\b|\\bpt\\b|portuguese|português).*"))return null;
  String synopsis=android.text.Html.fromHtml(d.optString("description",""),android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();
  if(synopsis.isEmpty())return null;if(synopsis.length()>1600)synopsis=synopsis.substring(0,1600)+"…";
  return new Info(i.title,i.art,synopsis,year(i),"Internet Archive • descrição do catálogo; idioma declarado português");
 }
 static Info local(Catalog.Item i){
  String id=i.id.replaceFirst("^(web|ut):","");String s="";
  switch(id){
   case "big-buck-bunny":s="Um coelho gentil decide enfrentar três pequenos animais que perturbam a tranquilidade da floresta.";break;
   case "sintel":s="Uma jovem guerreira parte em busca de um dragão que se tornou seu amigo.";break;
   case "tears-of-steel":s="Em um futuro dominado por robôs, um grupo tenta impedir uma catástrofe usando tecnologia experimental.";break;
   case "cosmos-laundromat":s="Uma ovelha solitária encontra um misterioso viajante e embarca em uma aventura fantástica.";break;
  }
  return new Info(i.title,i.art,s.isEmpty()?"Sinopse em português indisponível para este título.":s,"",s.isEmpty()?i.source:"Resumo original • filme aberto");
 }
 static Info load(Catalog.Item i,String key){
  String cacheKey=i.id+"|"+(!key.isEmpty()?"tmdb":"wiki");Info old=CACHE.get(cacheKey);if(old!=null)return old;
  Info info=null;if(!key.isEmpty())try{info=tmdb(i,key);}catch(Exception ignored){}
  if(info==null)try{info=wiki(i);}catch(Exception ignored){}
  if(info==null)try{info=archiveInfo(i);}catch(Exception ignored){}
  if(info==null)info=local(i);
  if(CACHE.size()>400)CACHE.clear();CACHE.put(cacheKey,info);return info;
 }
}
