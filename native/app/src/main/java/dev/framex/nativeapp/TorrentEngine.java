package dev.framex.nativeapp;
import java.io.*;
import java.util.*;
import org.libtorrent4j.*;
import android.net.Uri;
import android.os.SystemClock;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.*;

@UnstableApi final class TorrentEngine implements AutoCloseable {
 static final long MAX_VIDEO=3L*1024*1024*1024;
 final TorrentInfo info; final File root; final List<Video> videos=new ArrayList<>();
 volatile SessionManager session; volatile TorrentHandle handle; volatile boolean closed; Video selected;
 static class Video{
  final int index;final String path;final long size,offset;
  Video(int i,String p,long s,long o){index=i;path=p;size=s;offset=o;}
  String label(){return SourceHealth.resolution(path)+" • "+new File(path).getName()+"  •  "+String.format(Locale.US,"%.2f GB",size/1073741824.0);}
 }
 TorrentEngine(File root,byte[] data)throws Exception{
  this.root=root; if(!root.mkdirs()&&!root.isDirectory())throw new IOException("Cache indisponível");
  info=new TorrentInfo(data);if(!info.isValid())throw new IOException("Torrent inválido.");
  FileStorage f=info.files();if(f.numFiles()>2000)throw new IOException("Torrent com arquivos demais.");
  for(int i=0;i<f.numFiles();i++){
   String path=f.filePath(i);File target=new File(root,path);
   if(!target.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator))throw new IOException("Caminho inseguro no torrent");
   long size=f.fileSize(i);
   if(path.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|mkv|webm|m4v|ts)$")&&size>0&&size<=MAX_VIDEO)videos.add(new Video(i,path,size,f.fileOffset(i)));
  }
  videos.sort((a,b)->Long.compare(b.size,a.size));
  if(videos.isEmpty())throw new IOException("Nenhum vídeo compatível de até 3 GB.");
 }
 synchronized void start(Video v)throws Exception{
  if(closed)throw new IOException("Sessão cancelada.");
  if(root.getUsableSpace()<v.size+128L*1024*1024)throw new IOException("Espaço insuficiente na TV.");
  selected=v;session=new SessionManager();session.start();session.download(info,root);
  long limit=SystemClock.elapsedRealtime()+12000;
  while((handle=session.find(info.infoHash()))==null&&SystemClock.elapsedRealtime()<limit){Thread.sleep(100);}
  if(handle==null)throw new IOException("Não foi possível iniciar o torrent.");
  Priority[] priorities=Priority.array(Priority.IGNORE,info.numFiles());priorities[v.index]=Priority.DEFAULT;handle.prioritizeFiles(priorities);handle.resume();
 }
 String stats(){try{if(handle==null||closed)return "";TorrentStatus st=handle.status();return String.format(Locale.US,"%.1f MB/s • %d seeds conectados • %d pares",st.downloadRate()/1048576.0,st.numSeeds(),st.numPeers());}catch(Exception e){return "";}}
 synchronized void prioritize(long pos){
  if(closed||handle==null)return;
  int first=(int)((selected.offset+pos)/info.pieceLength());
  int last=(int)((selected.offset+selected.size-1)/info.pieceLength());
  for(int i=first;i<=Math.min(last,first+15);i++)if(!handle.havePiece(i))handle.setPieceDeadline(i,200+(i-first)*200);
 }
 void waitPiece(int piece)throws IOException{
  long deadline=SystemClock.elapsedRealtime()+60000;
  while(!closed){
   synchronized(this){if(handle!=null&&handle.isValid()&&handle.havePiece(piece))return;}
   if(SystemClock.elapsedRealtime()>deadline)throw new IOException("Sem fragmentos suficientes. Verifique as fontes do torrent.");
   try{Thread.sleep(150);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Leitura interrompida.",e);}
  }throw new IOException("Sessão encerrada.");
 }
 DataSource.Factory factory(){return ()->new PieceSource();}
 final class PieceSource extends BaseDataSource {
  RandomAccessFile file;long pos,remaining;Uri uri;boolean opened;
  PieceSource(){super(true);}
  @Override public long open(DataSpec spec)throws IOException{
   transferInitializing(spec);uri=spec.uri;pos=spec.position;
   if(pos<0||pos>selected.size)throw new IOException("Posição inválida.");
   remaining=spec.length==C.LENGTH_UNSET?selected.size-pos:Math.min(spec.length,selected.size-pos);
   if(remaining>0){prioritize(pos);waitPiece((int)((selected.offset+pos)/info.pieceLength()));file=new RandomAccessFile(new File(root,selected.path),"r");file.seek(pos);}
   opened=true;transferStarted(spec);return remaining;
  }
  @Override public int read(byte[] b,int off,int len)throws IOException{
   if(len==0)return 0;if(remaining==0)return C.RESULT_END_OF_INPUT;
   long absolute=selected.offset+pos;int piece=(int)(absolute/info.pieceLength());
   prioritize(pos);waitPiece(piece);
   int n=(int)Math.min(Math.min((long)len,remaining),info.pieceLength()-absolute%info.pieceLength());
   int got=file.read(b,off,n);if(got<=0)throw new EOFException("Fragmento não disponível.");
   remaining-=got;pos+=got;bytesTransferred(got);return got;
  }
  @Override public Uri getUri(){return uri;}
  @Override public void close()throws IOException{try{if(file!=null)file.close();}finally{file=null;uri=null;if(opened){opened=false;transferEnded();}}}
 }
 @Override public synchronized void close(){closed=true;if(session!=null){try{session.stop();}catch(Exception ignored){}session=null;}handle=null;delete(root);}
 static void delete(File f){File[] children=f.listFiles();if(children!=null)for(File c:children)delete(c);f.delete();}
}
