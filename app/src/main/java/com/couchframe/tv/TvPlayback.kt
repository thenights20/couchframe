package com.couchframe.tv

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.*
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

/** FrameXTV's native TV controller; no WebView or duplicated decoder. */
@UnstableApi
class TvPlayback(context:Context,private val exo:ExoPlayer,title:String,
    private val onExit:()->Unit,private val onTracks:()->Unit,private val onQuality:()->Unit,
    private val onEpisodes:()->Unit,private val onSettings:()->Unit,private val info:()->String):FrameLayout(context) {
    private val ui=Handler(Looper.getMainLooper())
    private val controls=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(32),dp(44),dp(32),dp(20))
        background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.TRANSPARENT,0xe8090b12.toInt(),0xff090b12.toInt()))}
    private val video=PlayerView(context).apply { player=exo;useController=false;isFocusable=false }
    private val spinner=ProgressBar(context)
    private val status=txt("",14f)
    private val quality=txt("",14f)
    private val elapsed=txt("",15f)
    private val timeline=SeekBar(context).apply{max=10000;isFocusable=true;progressTintList=android.content.res.ColorStateList.valueOf(0xffeb5263.toInt());thumbTintList=android.content.res.ColorStateList.valueOf(Color.WHITE)}
    private var scrubbing=false
    private val playPause=action("Pausar"){toggle()}
    private val actions=LinearLayout(context).apply{gravity=Gravity.CENTER_VERTICAL}
    private var shown=true
    private var released=false
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun txt(t:String,s:Float)=TextView(context).apply{text=t;textSize=s;setTextColor(Color.WHITE)}
    private fun action(t:String,f:()->Unit)=Button(context).apply{
        text=t;isAllCaps=false;setTextColor(Color.WHITE);textSize=15f;minWidth=0;minimumWidth=0;minimumHeight=dp(44);isFocusable=true
        setPadding(dp(12),dp(3),dp(12),dp(3))
        fun style(focused:Boolean)=GradientDrawable().apply{cornerRadius=dp(12).toFloat();setColor(if(focused)0xffee5969.toInt() else 0xff232936.toInt());if(focused)setStroke(dp(2),Color.WHITE)}
        background=style(false)
        setOnFocusChangeListener{_,focus->background=style(focus);if(focus)keepVisible()}
        setOnClickListener{keepVisible();f()}
        layoutParams=LinearLayout.LayoutParams(-2,dp(48)).apply{setMargins(dp(4),0,dp(4),0)}
    }
    private val hide=Runnable{if(exo.isPlaying&&!scrubbing){controls.visibility=View.INVISIBLE;shown=false;requestFocus()}}
    private val refresh=object:Runnable{override fun run(){if(released)return;update();ui.postDelayed(this,400)}}
    init {
        isFocusableInTouchMode=true;descendantFocusability=FOCUS_AFTER_DESCENDANTS
        addView(video,LayoutParams(-1,-1))
        addView(spinner,LayoutParams(dp(52),dp(52),Gravity.CENTER))
        controls.addView(txt(title,27f).apply{setTypeface(null,Typeface.BOLD);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END})
        val stats=LinearLayout(context).apply{gravity=Gravity.CENTER_VERTICAL}
        stats.addView(status,LinearLayout.LayoutParams(0,-2,1f));stats.addView(quality)
        controls.addView(stats)
        controls.addView(timeline,LinearLayout.LayoutParams(-1,dp(46)))
        controls.addView(elapsed)
        actions.addView(action("−10 s"){seek(-1,0)})
        actions.addView(playPause)
        actions.addView(action("+10 s"){seek(1,0)})
        actions.addView(action("Áudio / CC",onTracks))
        actions.addView(action("Qualidade",onQuality))
        actions.addView(action("Episódios",onEpisodes))
        actions.addView(action("Opções",onSettings))
        actions.addView(action("Sair",onExit))
        val horizontal=HorizontalScrollView(context).apply{isHorizontalScrollBarEnabled=false;addView(actions)}
        controls.addView(horizontal)
        addView(controls,LayoutParams(-1,-2,Gravity.BOTTOM))
        timeline.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onStartTrackingTouch(bar:SeekBar){scrubbing=true;keepVisible()}
            override fun onStopTrackingTouch(bar:SeekBar){scrubbing=false;seekBar(bar.progress);keepVisible()}
            override fun onProgressChanged(bar:SeekBar,p:Int,user:Boolean){if(user){if(scrubbing){elapsed.text=PlaybackRules.time(exo.duration*p/10000)+" / "+PlaybackRules.time(exo.duration)}else seekBar(p)}}
        })
        timeline.setOnFocusChangeListener{_,f->if(f){keepVisible();timeline.alpha=1f}else timeline.alpha=0.88f}
        playPause.requestFocus();ui.post(refresh);keepVisible()
    }
    private fun seekBar(p:Int){if(exo.isCurrentMediaItemSeekable&&exo.duration>0)exo.seekTo(exo.duration*p/10000)}
    private fun update(){
        val d=exo.duration;val p=exo.currentPosition
        if(!scrubbing){timeline.isEnabled=d>0&&exo.isCurrentMediaItemSeekable;timeline.progress=if(d>0)(p*10000/d).coerceIn(0,10000).toInt() else 0
            timeline.secondaryProgress=if(d>0)(exo.bufferedPosition*10000/d).coerceIn(0,10000).toInt() else 0
            elapsed.text=PlaybackRules.time(p)+" / "+if(d>0)PlaybackRules.time(d) else "—"}
        val buffering=exo.playbackState==Player.STATE_BUFFERING
        spinner.visibility=if(buffering)View.VISIBLE else View.GONE
        playPause.text=if(exo.playWhenReady&&exo.playbackState!=Player.STATE_ENDED)"Pausar" else "Reproduzir"
        status.text=(when{buffering->"Carregando…";exo.playbackState==Player.STATE_ENDED->"Concluído";!exo.playWhenReady->"Pausado";else->"Reproduzindo"})+"  "+info()
        val f=exo.videoFormat;quality.text=if(f!=null&&f.height>0)(if(f.height>=2160)"4K" else "${f.height}p")+"  •  "+(f.sampleMimeType?.substringAfter("/")?.uppercase().orEmpty()) else ""
        if(!exo.playWhenReady&& !shown)keepVisible()
    }
    private fun toggle(){if(exo.playbackState==Player.STATE_ENDED){exo.seekTo(0);exo.play()}else if(exo.playWhenReady)exo.pause() else exo.play();keepVisible()}
    private fun seek(dir:Int,repeat:Int){if(exo.isCurrentMediaItemSeekable)exo.seekTo(PlaybackRules.seek(exo.currentPosition,exo.duration,dir,repeat));keepVisible()}
    fun keepVisible(){if(released)return;val wasHidden=!shown;controls.visibility=View.VISIBLE;shown=true;if(wasHidden)playPause.requestFocus();ui.removeCallbacks(hide);ui.postDelayed(hide,4800)}
    fun hideOrExit():Boolean {if(shown&&exo.playWhenReady){controls.visibility=View.INVISIBLE;shown=false;requestFocus();return true};return false}
    fun focusPlay(){playPause.requestFocus();keepVisible()}
    fun captions(scale:Float){video.subtitleView?.setFractionalTextSize(0.0533f*scale)}
    fun dispose(){released=true;ui.removeCallbacksAndMessages(null);video.player=null}
    override fun dispatchKeyEvent(e:KeyEvent):Boolean {
        val key=e.keyCode
        if(key in listOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_MEDIA_PLAY,KeyEvent.KEYCODE_MEDIA_PAUSE,KeyEvent.KEYCODE_MEDIA_REWIND,KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)|| !shown&&key in listOf(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN)){
            if(e.action==KeyEvent.ACTION_DOWN)when(key){
                KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_MEDIA_REWIND->seek(-1,e.repeatCount)
                KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_MEDIA_FAST_FORWARD->seek(1,e.repeatCount)
                KeyEvent.KEYCODE_MEDIA_PLAY->{exo.play();keepVisible()}
                KeyEvent.KEYCODE_MEDIA_PAUSE->{exo.pause();keepVisible()}
                KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN->keepVisible()
                else->if(e.repeatCount==0)toggle()
            }
            return true
        }
        if(shown&&findFocus()===timeline&&key in listOf(KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT)){
            if(e.action==KeyEvent.ACTION_DOWN)seek(if(key==KeyEvent.KEYCODE_DPAD_LEFT)-1 else 1,e.repeatCount)
            return true
        }
        if(e.action==KeyEvent.ACTION_DOWN)keepVisible()
        return super.dispatchKeyEvent(e)
    }
}
