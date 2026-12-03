package dev.framex.nativeapp;
import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.ui.PlayerView;

@UnstableApi public final class MainActivity extends Activity {
 static final int BG=0xff0b1020,PANEL=0xff172035,WHITE=0xfff6f7fb,MUTED=0xff9eacc3,RED=0xffff3b58;
 final ExecutorService network=Executors.newFixedThreadPool(4);
 final ExecutorService catalogSearch=Executors.newFixedThreadPool(3);
 final ExecutorService metadataWork=Executors.newFixedThreadPool(2);
 final ExecutorService healthWork=Executors.newFixedThreadPool(3);
 final ExecutorService subtitleWork=Executors.newSingleThreadExecutor();
 File externalSubtitle; TorrentEngine.Video playingVideo; List<SubtitleService.Result> subtitleResults=null; boolean subtitleSearchStarted;
 final ExecutorService torrentWork=Executors.newSingleThreadExecutor();
 final Handler main=new Handler(Looper.getMainLooper());
 LinearLayout page,results; TextView status; EditText search; ExoPlayer player; PlayerView playerView;
 TorrentEngine engine; Catalog.Item active; volatile int generation; int searchGeneration; boolean inPlayer;
 String query="";List<Catalog.Item> current=new ArrayList<>(); volatile boolean destroyed;
 final android.util.LruCache<String,android.graphics.Bitmap> images=new android.util.LruCache<String,android.graphics.Bitmap>(12*1024*1024){@Override protected int sizeOf(String k,android.graphics.Bitmap b){return b.getByteCount();}};
 int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
 @Override protected void attachBaseContext(Context base){
  Locale locale=new Locale("pt","BR");Locale.setDefault(locale);
  android.content.res.Configuration configuration=new android.content.res.Configuration(base.getResources().getConfiguration());
  configuration.setLocale(locale);super.attachBaseContext(base.createConfigurationContext(configuration));
 }
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);hideBars();clearSubtitles();home();load("");}
 void hideBars(){getWindow().getDecorView().setSystemUiVisibility(5894);}
 LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
 LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 TextView text(String value,int sp,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
 GradientDrawable shape(int fill,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(13));if(stroke!=0)d.setStroke(dp(3),stroke);return d;}
 StateListDrawable focusBg(){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},shape(0xff293651,RED));s.addState(new int[]{},shape(PANEL,0));return s;}
 Button btn(String name,Runnable action){Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(WHITE);b.setPadding(dp(16),dp(8),dp(16),dp(8));b.setBackground(focusBg());b.setFocusable(true);b.setOnClickListener(v->action.run());return b;}
 void add(LinearLayout p,View v,int w,int h){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));lp.setMargins(dp(5),dp(5),dp(5),dp(5));p.addView(v,lp);}
 void home(){
  inPlayer=false;page=col();page.setBackgroundColor(BG);page.setPadding(dp(35),dp(20),dp(35),dp(16));setContentView(page);
  LinearLayout top=row();TextView logo=text("FRAME X",30,RED,true);add(top,logo,-2,-2);add(top,text("NATIVE  /  BETA",12,MUTED,true),-2,-2);
  View gap=new View(this);top.addView(gap,new LinearLayout.LayoutParams(0,1,1));add(top,btn("Início",()->load("")),-2,46);add(top,btn("Favoritos",()->showFavorites()),-2,46);add(top,btn("Metadados",()->metadataSettings()),-2,46);add(top,btn("Sobre",()->about()),-2,46);page.addView(top);
  add(page,text("O cinema, em outra experiência.",26,WHITE,true),-1,-2);add(page,text("Explore filmes livres e licenciados • reprodução direta por torrent",14,MUTED,false),-1,-2);
  LinearLayout sr=row();search=new EditText(this);search.setSingleLine(true);search.setTextColor(WHITE);search.setHintTextColor(MUTED);search.setHint("Pesquisar por título ou tema");search.setText(query);search.setTextSize(18);search.setInputType(InputType.TYPE_CLASS_TEXT);search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);search.setPadding(dp(14),0,dp(14),0);search.setBackground(focusBg());sr.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));Button go=btn("Buscar",()->load(search.getText().toString().trim()));add(sr,go,125,48);page.addView(sr);
  search.setOnEditorActionListener((v,id,event)->{load(search.getText().toString().trim());((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);go.requestFocus();return true;});
  status=text("Catálogos",14,MUTED,false);add(page,status,-1,-2);ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setClipToPadding(false);results=col();scroll.addView(results);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  render(current);go.requestFocus();
 }
 static String filmKey(Catalog.Item i){
  String year=MovieMetadata.year(i);
  if(year.isEmpty())return i.id;
  return MovieMetadata.clean(i.title)+"|"+year;
 }
 static LinkedHashMap<String,List<Catalog.Item>> groupFilms(List<Catalog.Item> items){
  LinkedHashMap<String,List<Catalog.Item>> groups=new LinkedHashMap<>();
  for(Catalog.Item i:items){List<Catalog.Item> g=groups.computeIfAbsent(filmKey(i),k->new ArrayList<>());if(g.stream().noneMatch(x->x.torrent.equals(i.torrent)))g.add(i);}
  return groups;
 }
 interface SourceQuery{List<Catalog.Item> search(String q)throws Exception;}
 void load(String q){
  query=q;int token=++searchGeneration;current=new ArrayList<>();render(current);status.setText("Consultando 3 fontes em paralelo…");
  final int[] done={0};final List<String> errors=new ArrayList<>();
  SourceQuery[] searches={Catalog::web,Catalog::licensed,Catalog::archive};String[] names={"WebTorrent","µTorrent","Internet Archive"};
  for(int j=0;j<searches.length;j++){final SourceQuery fn=searches[j];final String name=names[j];
   catalogSearch.execute(()->{List<Catalog.Item> data;boolean ok=true;try{data=fn.search(q);}catch(Exception ex){data=new ArrayList<>();ok=false;}
    final List<Catalog.Item> found=data;final boolean success=ok;
    main.post(()->{if(token!=searchGeneration||destroyed||inPlayer)return;done[0]++;if(!success)errors.add(name);current.addAll(found);render(current);
     status.setText(groupFilms(current).size()+" títulos • "+current.size()+" opções • "+done[0]+"/3 fontes consultadas"+(errors.isEmpty()?"":" • Indisponível: "+String.join(", ",errors)));
    });
   });
  }
 }
 void render(List<Catalog.Item> items){
  if(results==null)return;View focused=getCurrentFocus();String focusedKey=focused!=null&&focused.getTag() instanceof String?(String)focused.getTag():null;
  results.removeAllViews();LinkedHashMap<String,List<Catalog.Item>> groups=groupFilms(items);
  add(results,text("Filmes encontrados",19,WHITE,true),-1,-2);
  if(groups.isEmpty()){add(results,text("Nenhum título encontrado nesta consulta.",16,MUTED,false),-1,-2);return;}
  LinearLayout line=null;int count=0;
  for(Map.Entry<String,List<Catalog.Item>> entry:groups.entrySet()){
   if(count%5==0){line=row();line.setGravity(Gravity.TOP);results.addView(line);}
   List<Catalog.Item> options=entry.getValue();Catalog.Item item=options.get(0);LinearLayout card=col();card.setPadding(dp(10),dp(10),dp(10),dp(10));card.setBackground(focusBg());card.setFocusable(true);card.setTag(entry.getKey());card.setOnClickListener(v->details(item,options));
   FrameLayout art=new FrameLayout(this);art.setBackground(shape(0xff263551,0));ImageView img=new ImageView(this);img.setScaleType(ImageView.ScaleType.CENTER_CROP);art.addView(img,new FrameLayout.LayoutParams(-1,-1));TextView placeholder=text("▶",36,WHITE,true);placeholder.setGravity(Gravity.CENTER);art.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));card.addView(art,new LinearLayout.LayoutParams(-1,dp(160)));
   TextView title=text(item.title,16,WHITE,true);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);add(card,title,-1,45);add(card,text(options.size()+" opções de reprodução",12,MUTED,false),-1,-2);
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(245),1);lp.setMargins(dp(5),dp(5),dp(5),dp(5));line.addView(card,lp);
   loadPoster(item.art,img,placeholder);final boolean[] requested={false};
   Runnable enrich=()->{if(requested[0])return;requested[0]=true;String key=getPreferences(0).getString("tmdb_key","");metadataWork.execute(()->{MovieMetadata.Info info=MovieMetadata.load(item,key);main.post(()->{if(!destroyed&&card.isAttachedToWindow()){title.setText(info.title);loadPoster(info.poster,img,placeholder);}});});};
   card.setOnFocusChangeListener((v,f)->{if(f)enrich.run();});if(count<10)enrich.run();if(entry.getKey().equals(focusedKey))card.requestFocus();count++;
  }
  if(line!=null&&count%5!=0)for(int j=count%5;j<5;j++)line.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
 }
 void about(){new AlertDialog.Builder(this).setTitle("FrameX Native • Beta").setMessage("Sem WebView, sem anúncios próprios. Fontes: WebTorrent Free Torrents, µTorrent (amostras licenciadas) e Internet Archive. Confira a licença e a validade no seu país. O protocolo P2P compartilha fragmentos com outros pares e expõe seu IP. O desempenho depende da disponibilidade de fontes, do aparelho e do formato do vídeo.").setPositiveButton("Entendi",null).show();}
 List<Catalog.Item> favorites(){
  List<Catalog.Item> list=new ArrayList<>();
  try{org.json.JSONArray a=new org.json.JSONArray(getPreferences(0).getString("favorites","[]"));
   for(int j=0;j<a.length();j++){org.json.JSONObject o=a.getJSONObject(j);list.add(new Catalog.Item(o.getString("id"),o.getString("title"),o.getString("detail"),o.getString("torrent"),o.getString("art"),o.getString("source")));}
  }catch(Exception ignored){}return list;
 }
 boolean favorite(Catalog.Item i){return favorites().stream().anyMatch(x->x.id.equals(i.id));}
 void toggleFavorite(Catalog.Item i){List<Catalog.Item> list=favorites();if(!list.removeIf(x->x.id.equals(i.id)))list.add(0,i);
  org.json.JSONArray a=new org.json.JSONArray();for(Catalog.Item x:list){if(a.length()>=100)break;try{org.json.JSONObject o=new org.json.JSONObject();o.put("id",x.id);o.put("title",x.title);o.put("detail",x.detail);o.put("torrent",x.torrent);o.put("art",x.art);o.put("source",x.source);a.put(o);}catch(Exception ignored){}}
  getPreferences(0).edit().putString("favorites",a.toString()).apply();
 }
 void showFavorites(){++searchGeneration;List<Catalog.Item> list=favorites();render(list);status.setText(list.size()+" favoritos salvos");}
 void loadPoster(String url,ImageView image,TextView placeholder){
  if(url==null||url.isEmpty())return;image.setTag(url);android.graphics.Bitmap cached=images.get(url);
  if(cached!=null){image.setImageBitmap(cached);placeholder.setVisibility(View.GONE);return;}
  network.execute(()->{try{byte[] raw=Catalog.get(url,1800000);BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(raw,0,raw.length,o);o.inSampleSize=Math.max(1,Math.max(o.outWidth,o.outHeight)/640);o.inJustDecodeBounds=false;android.graphics.Bitmap b=BitmapFactory.decodeByteArray(raw,0,raw.length,o);if(b!=null){images.put(url,b);main.post(()->{if(!destroyed&&url.equals(image.getTag())){image.setImageBitmap(b);placeholder.setVisibility(View.GONE);}});}}catch(Exception ignored){}});
 }
 void metadataSettings(){
  EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Chave API v3 do TMDB (opcional)");input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);input.setText(getPreferences(0).getString("tmdb_key",""));
  LinearLayout layout=col();layout.setPadding(dp(20),dp(12),dp(20),dp(12));add(layout,text("TMDB oferece capas e sinopses em português brasileiro. Obtenha a chave em themoviedb.org/settings/api. Sem chave, usamos a Wikipédia em português e informações locais.",15,WHITE,false),-1,-2);add(layout,input,-1,55);
  new AlertDialog.Builder(this).setTitle("Serviço de informações dos filmes").setView(layout).setPositiveButton("Salvar",(dialog,w)->{getPreferences(0).edit().putString("tmdb_key",input.getText().toString().trim()).apply();MovieMetadata.CACHE.clear();render(current);}).setNegativeButton("Cancelar",null).show();
 }
 void details(Catalog.Item i,List<Catalog.Item> options){
  LinearLayout panel=row();panel.setPadding(dp(20),dp(12),dp(20),dp(12));panel.setGravity(Gravity.TOP);
  FrameLayout poster=new FrameLayout(this);poster.setBackground(shape(PANEL,0));ImageView img=new ImageView(this);img.setScaleType(ImageView.ScaleType.FIT_CENTER);poster.addView(img,new FrameLayout.LayoutParams(-1,-1));TextView placeholder=text("▶",30,WHITE,true);placeholder.setGravity(Gravity.CENTER);poster.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));add(panel,poster,150,225);
  ScrollView scroll=new ScrollView(this);LinearLayout body=col();scroll.addView(body);panel.addView(scroll,new LinearLayout.LayoutParams(0,dp(260),1));
  TextView title=text(i.title,24,WHITE,true),description=text("Carregando sinopse…",16,WHITE,false),credit=text(i.source,12,MUTED,false);add(body,title,-1,-2);add(body,text(i.detail,14,MUTED,false),-1,-2);add(body,text("Sinopse",17,WHITE,true),-1,-2);add(body,description,-1,-2);add(body,credit,-1,-2);add(body,text("Reprodução P2P: os outros pares podem visualizar seu IP.",12,MUTED,false),-1,-2);
  AlertDialog dialog=new AlertDialog.Builder(this).setView(panel).setPositiveButton("Ver fontes / qualidade",(d,w)->showSources(options)).setNeutralButton(favorite(i)?"Remover favorito":"Favoritar",(d,w)->toggleFavorite(i)).setNegativeButton("Voltar",null).create();dialog.show();loadPoster(i.art,img,placeholder);
  String key=getPreferences(0).getString("tmdb_key","");metadataWork.execute(()->{MovieMetadata.Info info=MovieMetadata.load(i,key);main.post(()->{if(!destroyed&&dialog.isShowing()){title.setText(info.title);description.setText(info.synopsis);credit.setText(info.details+"\n"+info.credit+"\n"+options.size()+" opções de reprodução");loadPoster(info.poster,img,placeholder);}});});
 }
 void showSources(List<Catalog.Item> options){
  LinearLayout body=col();body.setPadding(dp(12),dp(10),dp(12),dp(10));TextView header=text("Selecione uma fonte. Seeds ajudam na disponibilidade, não na resolução. A licença declarada não garante segurança.",14,MUTED,false);add(body,header,-1,-2);
  ScrollView scroll=new ScrollView(this);LinearLayout entries=col();scroll.addView(entries);add(body,scroll,-1,280);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Fontes de reprodução").setView(body).setNegativeButton("Voltar",null).create();
  List<SourceHealth.Report> reports=new ArrayList<>();final int[] pending={options.size()};
  Runnable draw=()->{entries.removeAllViews();List<SourceHealth.Report> sorted=new ArrayList<>(reports);sorted.sort((x,y)->Integer.compare(y.seeds,x.seeds));
   for(SourceHealth.Report report:sorted){Button b=btn(report.line(),()->{dialog.dismiss();prepare(report.item);});b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);add(entries,b,-1,84);}
   if(pending[0]>0)add(entries,text("Verificando "+pending[0]+" fonte(s)…",15,MUTED,false),-1,42);
  };
  dialog.show();draw.run();
  for(Catalog.Item item:options)healthWork.execute(()->{SourceHealth.Report report=SourceHealth.inspect(item);main.post(()->{if(destroyed||!dialog.isShowing())return;reports.add(report);pending[0]--;draw.run();});});
 }
 void prepare(Catalog.Item item){
  int token=++generation;ProgressDialog dialog=new ProgressDialog(this);dialog.setMessage("Obtendo arquivos do torrent…");dialog.setCancelable(true);dialog.setOnCancelListener(d->generation++);dialog.show();
  torrentWork.execute(()->{TorrentEngine e=null;try{
   byte[] data=Catalog.get(item.torrent,16*1024*1024);e=new TorrentEngine(new File(getCacheDir(),"torrent-"+System.nanoTime()),data);TorrentEngine ready=e;
   main.post(()->{if(destroyed||token!=generation){torrentWork.execute(ready::close);return;}dialog.dismiss();String[] labels=ready.videos.stream().map(TorrentEngine.Video::label).toArray(String[]::new);
    AlertDialog pick=new AlertDialog.Builder(this).setTitle("Escolher arquivo / resolução").setItems(labels,(d,w)->start(item,ready,ready.videos.get(w))).setNegativeButton("Cancelar",(d,w)->torrentWork.execute(ready::close)).create();pick.setOnCancelListener(d->torrentWork.execute(ready::close));pick.show();
   });
  }catch(Throwable error){if(e!=null)e.close();main.post(()->{if(!destroyed&&token==generation){dialog.dismiss();message("Não foi possível abrir",error.getMessage());}});}});
 }
 void start(Catalog.Item item,TorrentEngine e,TorrentEngine.Video video){
  int token=++generation;ProgressDialog wait=new ProgressDialog(this);wait.setMessage("Conectando aos pares…");wait.setCancelable(true);wait.setOnCancelListener(d->generation++);wait.show();
  torrentWork.execute(()->{try{e.start(video);main.post(()->{if(destroyed||token!=generation){torrentWork.execute(e::close);return;}wait.dismiss();play(item,e,video);});}catch(Throwable ex){e.close();main.post(()->{if(!destroyed&&token==generation){wait.dismiss();message("Falha no torrent",ex.getMessage());}});}});
 }
 void play(Catalog.Item item,TorrentEngine e,TorrentEngine.Video v){
  ++searchGeneration;inPlayer=true;active=item;engine=e;playingVideo=v;externalSubtitle=null;subtitleResults=null;subtitleSearchStarted=false;LinearLayout base=col();base.setBackgroundColor(Color.BLACK);setContentView(base);LinearLayout top=row();add(top,btn("‹ Voltar",()->stopPlayer()),105,43);TextView name=text(item.title,18,WHITE,true);top.addView(name,new LinearLayout.LayoutParams(0,-2,1));TextView stats=text("Conectando…",13,MUTED,false);add(top,stats,-2,-2);add(top,btn("Áudio / Legendas",()->tracks()),170,43);add(top,btn("Legendas PT-BR",()->subtitleMenu()),155,43);add(base,top,-1,-2);
  playerView=new PlayerView(this);playerView.setShowSubtitleButton(true);playerView.setControllerShowTimeoutMs(6000);base.addView(playerView,new LinearLayout.LayoutParams(-1,0,1));
  player=new ExoPlayer.Builder(this).build();playerView.setPlayer(player);player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setPreferredAudioLanguage("pt-BR").setPreferredTextLanguage("pt-BR").build());
  MediaItem media=MediaItem.fromUri(Uri.parse("torrent://local/"+Uri.encode(v.path)));player.setMediaSource(new ProgressiveMediaSource.Factory(e.factory()).createMediaSource(media));
  long saved=getPreferences(0).getLong("pos:"+item.id+":"+v.path,0);if(saved>0)player.seekTo(saved);
  player.addListener(new Player.Listener(){@Override public void onTracksChanged(Tracks tracks){if(engine==e&&!subtitleSearchStarted&&!tracks.getGroups().isEmpty()){boolean pt=false;for(Tracks.Group g:tracks.getGroups())if(g.getType()==C.TRACK_TYPE_TEXT)for(int j=0;j<g.length;j++){String lang=g.getTrackFormat(j).language;if(lang!=null&&lang.toLowerCase(Locale.ROOT).startsWith("pt"))pt=true;}subtitleSearchStarted=true;if(!pt&&!getPreferences(0).getString("opensubs_key","").isEmpty())searchSubtitles(false);}} @Override public void onPlayerError(PlaybackException error){message("Falha de reprodução","O vídeo pode estar sem fontes ou usar um formato incompatível. "+error.getErrorCodeName());}});
  player.prepare();player.play();playerView.requestFocus();
  main.post(new Runnable(){public void run(){if(player==null||engine!=e)return;Format f=player.getVideoFormat();stats.setText(e.stats()+(f!=null?" • "+f.width+"×"+f.height:""));if(player.getCurrentPosition()>0)getPreferences(0).edit().putLong("pos:"+item.id+":"+v.path,player.getCurrentPosition()).apply();main.postDelayed(this,3000);}});
 }
 void subtitleSettings(){
  EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Chave API OpenSubtitles");input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);input.setText(getPreferences(0).getString("opensubs_key",""));
  new AlertDialog.Builder(this).setTitle("Legendas externas • OpenSubtitles").setMessage("Cadastre sua aplicação em opensubtitles.com e informe a chave oficial. A busca automática por título começa quando não há legenda em português. As buscas e os downloads estão sujeitos aos limites do serviço.").setView(input).setPositiveButton("Salvar",(d,w)->{getPreferences(0).edit().putString("opensubs_key",input.getText().toString().trim()).apply();subtitleResults=null;subtitleSearchStarted=false;}).setNegativeButton("Cancelar",null).show();
 }
 void subtitleMenu(){
  if(player==null)return;String[] choices={"Buscar legendas PT-BR","Importar arquivo SRT / VTT","Configurar OpenSubtitles","Remover legenda externa"};
  new AlertDialog.Builder(this).setTitle("Legendas externas").setItems(choices,(d,w)->{if(w==0){if(subtitleResults!=null&&!subtitleResults.isEmpty())showSubtitleResults(subtitleResults);else searchSubtitles(true);}
   else if(w==1){Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("*/*");try{startActivityForResult(intent,901);}catch(ActivityNotFoundException ex){message("Importar legenda","Este dispositivo não possui seletor de arquivos.");}}
   else if(w==2)subtitleSettings();else if(w==3)attachSubtitle(null);
  }).setNegativeButton("Voltar",null).show();
 }
 void searchSubtitles(boolean show){
  String key=getPreferences(0).getString("opensubs_key","");if(key.isEmpty()){if(show)subtitleSettings();return;}Catalog.Item item=active;TorrentEngine expected=engine;if(item==null||expected==null)return;
  if(show)Toast.makeText(this,"Buscando legendas em português…",Toast.LENGTH_SHORT).show();
  subtitleWork.execute(()->{try{List<SubtitleService.Result> found=SubtitleService.search(item,key);main.post(()->{if(destroyed||engine!=expected)return;subtitleResults=found;if(show)showSubtitleResults(found);else if(!found.isEmpty())Toast.makeText(this,"Legendas PT-BR encontradas. Abra Legendas PT-BR para escolher.",Toast.LENGTH_LONG).show();});}catch(Exception e){main.post(()->{if(show&&!destroyed&&engine==expected)message("Legendas",e.getMessage());});}});
 }
 void showSubtitleResults(List<SubtitleService.Result> found){
  if(found.isEmpty()){message("Legendas","Nenhuma legenda PT-BR correspondente encontrada.");return;}
  List<SubtitleService.Result> options=found.subList(0,Math.min(15,found.size()));
  String[] labels=options.stream().map(SubtitleService.Result::label).toArray(String[]::new);
  new AlertDialog.Builder(this).setTitle("Legendas PT-BR • confira a sincronização").setItems(labels,(d,w)->{
   TorrentEngine expected=engine;String key=getPreferences(0).getString("opensubs_key","");
   subtitleWork.execute(()->{try{File f=SubtitleService.save(getCacheDir(),SubtitleService.download(options.get(w),key));main.post(()->{if(!destroyed&&engine==expected&&player!=null)attachSubtitle(f);else f.delete();});}catch(Exception ex){main.post(()->{if(!destroyed&&engine==expected)message("Download de legenda",ex.getMessage());});}});
  }).setNegativeButton("Cancelar",null).show();
 }
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);
  if(request!=901||result!=RESULT_OK||data==null||data.getData()==null||player==null)return;
  Uri uri=data.getData();TorrentEngine expected=engine;
  subtitleWork.execute(()->{try{File f=SubtitleService.save(getCacheDir(),SubtitleService.read(getContentResolver().openInputStream(uri),SubtitleService.LIMIT));main.post(()->{if(!destroyed&&engine==expected&&player!=null)attachSubtitle(f);else f.delete();});}catch(Exception ex){main.post(()->{if(!destroyed&&engine==expected)message("Importar legenda",ex.getMessage());});}});
 }
 void attachSubtitle(File file){
  if(player==null||engine==null||playingVideo==null){if(file!=null)file.delete();return;}
  long pos=player.getCurrentPosition();boolean playing=player.getPlayWhenReady();
  File previous=externalSubtitle;externalSubtitle=file;MediaItem.Builder item=new MediaItem.Builder().setUri(Uri.parse("torrent://local/"+Uri.encode(playingVideo.path)));
  if(file!=null){MediaItem.SubtitleConfiguration sub=new MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file)).setMimeType(file.getName().endsWith(".vtt")?MimeTypes.TEXT_VTT:MimeTypes.APPLICATION_SUBRIP).setLanguage("pt-BR").setLabel("Legenda externa PT-BR").setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build();item.setSubtitleConfigurations(Collections.singletonList(sub));}
  androidx.media3.datasource.DataSource.Factory factory=()->new RoutingSource(engine.factory(),new androidx.media3.datasource.DefaultDataSource.Factory(this));
  player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).setPreferredTextLanguage("pt-BR").build());
  player.setMediaSource(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(factory).createMediaSource(item.build()),pos);player.prepare();player.setPlayWhenReady(playing);
  // Keep previous subtitle until the playback session ends; a loader may still be closing it.
  // Old copies are deleted by clearSubtitles after releasing the player.
 }
 static final class RoutingSource implements androidx.media3.datasource.DataSource{
  final androidx.media3.datasource.DataSource.Factory torrent,local;androidx.media3.datasource.DataSource delegate;
  final List<androidx.media3.datasource.TransferListener> listeners=new ArrayList<>();
  RoutingSource(androidx.media3.datasource.DataSource.Factory t,androidx.media3.datasource.DataSource.Factory l){torrent=t;local=l;}
  public void addTransferListener(androidx.media3.datasource.TransferListener l){listeners.add(l);if(delegate!=null)delegate.addTransferListener(l);}
  public long open(androidx.media3.datasource.DataSpec s)throws IOException{String scheme=s.uri.getScheme();if(!"torrent".equals(scheme)&&!"file".equals(scheme))throw new IOException("Fonte não suportada.");delegate=("torrent".equals(scheme)?torrent:local).createDataSource();for(androidx.media3.datasource.TransferListener l:listeners)delegate.addTransferListener(l);return delegate.open(s);}
  public int read(byte[] b,int offset,int len)throws IOException{return delegate.read(b,offset,len);}
  public Uri getUri(){return delegate==null?null:delegate.getUri();}
  public Map<String,List<String>> getResponseHeaders(){return delegate==null?Collections.emptyMap():delegate.getResponseHeaders();}
  public void close()throws IOException{if(delegate!=null)try{delegate.close();}finally{delegate=null;}}
 }
 void clearSubtitles(){File[] files=getCacheDir().listFiles((dir,n)->n.startsWith("legenda-")&&(n.endsWith(".srt")||n.endsWith(".vtt")));if(files!=null)for(File f:files)f.delete();externalSubtitle=null;playingVideo=null;subtitleResults=null;}
 void tracks(){if(player==null)return;List<String> labels=new ArrayList<>();List<TrackSelectionOverride> overrides=new ArrayList<>();List<Integer> types=new ArrayList<>();
  for(Tracks.Group g:player.getCurrentTracks().getGroups()){if(g.getType()!=C.TRACK_TYPE_AUDIO&&g.getType()!=C.TRACK_TYPE_TEXT)continue;for(int j=0;j<g.length;j++){if(!g.isTrackSupported(j))continue;Format f=g.getTrackFormat(j);String lang=f.language==null?"Idioma não informado":new Locale(f.language).getDisplayLanguage(new Locale("pt","BR"));labels.add((g.getType()==C.TRACK_TYPE_AUDIO?"Áudio: ":"Legenda: ")+lang+(f.label==null?"":" • "+f.label));overrides.add(new TrackSelectionOverride(g.getMediaTrackGroup(),j));types.add(g.getType());}}
  labels.add("Desativar legendas");new AlertDialog.Builder(this).setTitle("Áudio e legendas disponíveis").setItems(labels.toArray(new String[0]),(d,w)->{if(player==null)return;TrackSelectionParameters.Builder b=player.getTrackSelectionParameters().buildUpon();if(w==overrides.size())b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true);else b.setTrackTypeDisabled(types.get(w),false).setOverrideForType(overrides.get(w));player.setTrackSelectionParameters(b.build());}).setNegativeButton("Fechar",null).show();
 }
 void message(String title,String msg){if(!destroyed)new AlertDialog.Builder(this).setTitle(title).setMessage(msg==null?"Erro desconhecido.":msg).setPositiveButton("OK",null).show();}
 void stopPlayer(){++generation;TorrentEngine e=engine;if(e!=null)e.closed=true;if(player!=null){player.release();player=null;}clearSubtitles();engine=null;if(e!=null)torrentWork.execute(e::close);inPlayer=false;home();}
 @Override public void onBackPressed(){if(inPlayer)stopPlayer();else super.onBackPressed();}
 @Override protected void onStop(){super.onStop();if(player!=null)player.pause();}
 @Override protected void onDestroy(){destroyed=true;generation++;TorrentEngine e=engine;if(e!=null)e.closed=true;if(player!=null)player.release();if(e!=null)torrentWork.execute(e::close);network.shutdownNow();catalogSearch.shutdownNow();metadataWork.shutdownNow();healthWork.shutdownNow();subtitleWork.shutdownNow();clearSubtitles();torrentWork.shutdown();main.removeCallbacksAndMessages(null);super.onDestroy();}
}
