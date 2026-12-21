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
    private val controls=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(30),dp(20),dp(30),dp(16))
        background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.TRANSPARENT,0xc910131a.toInt(),0xf50b0d12.toInt()))}
    private val video=PlayerView(context).apply { player=exo;useController=false;setShutterBackgroundColor(Color.BLACK);setKeepContentOnPlayerReset(false);isFocusable=false;descendantFocusability=FOCUS_BLOCK_DESCENDANTS }
    private val spinner=ProgressBar(context)
    private val status=txt("",12f).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END}
    private val quality=txt("",12f).apply{maxLines=1}
    private val elapsed=txt("",15f)
    private val timeline=SeekBar(context).apply{max=10000;isFocusable=true;progressTintList=android.content.res.ColorStateList.valueOf(0xffbb91ee.toInt());thumbTintList=android.content.res.ColorStateList.valueOf(Color.WHITE)}
    private var scrubbing=false
    private val playPause=action("Ⅱ  Pausar"){toggle()}
    private val actions=LinearLayout(context).apply{gravity=Gravity.START or Gravity.CENTER_VERTICAL;orientation=LinearLayout.HORIZONTAL}
    private val options=LinearLayout(context).apply{gravity=Gravity.START or Gravity.CENTER_VERTICAL;orientation=LinearLayout.HORIZONTAL}
    private var interceptedKey=-1
    private var shown=true
    private var released=false
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun txt(t:String,s:Float)=TextView(context).apply{text=t;textSize=s;setTextColor(Color.WHITE)}
    private fun action(t:String,f:()->Unit)=Button(context).apply{
        id=View.generateViewId();text=t;isAllCaps=false;setTextColor(Color.WHITE);textSize=13f;minWidth=0;minimumWidth=0;minimumHeight=dp(44);isFocusable=true;maxLines=1
        setPadding(dp(10),dp(3),dp(10),dp(3))
        fun style(focused:Boolean)=GradientDrawable().apply{cornerRadius=dp(9).toFloat();setColor(if(focused)Color.WHITE else 0x34292f3b);if(focused)setStroke(dp(2),0xffbb91ee.toInt())}
        background=style(false)
        setOnFocusChangeListener{_,focus->background=style(focus);setTextColor(if(focus)0xff0b0d12.toInt() else Color.WHITE);if(focus)keepVisible()}
        setOnClickListener{keepVisible();f()}
        layoutParams=LinearLayout.LayoutParams(-2,dp(43)).apply{setMargins(dp(2),0,dp(2),0)}
    }
    private val hide=Runnable{if(exo.isPlaying&&!scrubbing){controls.visibility=View.INVISIBLE;shown=false;requestFocus()}}
    private val refresh=object:Runnable{override fun run(){if(released)return;update();ui.postDelayed(this,1000)}}
    init {
        isFocusableInTouchMode=true;descendantFocusability=FOCUS_AFTER_DESCENDANTS
        addView(video,LayoutParams(-1,-1))
        addView(spinner,LayoutParams(dp(52),dp(52),Gravity.CENTER))
        controls.addView(txt(title,24f).apply{setTypeface(null,Typeface.BOLD);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END})
        val stats=LinearLayout(context).apply{gravity=Gravity.CENTER_VERTICAL}
        stats.addView(status,LinearLayout.LayoutParams(0,-2,1f));stats.addView(quality)
        controls.addView(stats)
        timeline.id=View.generateViewId();controls.addView(timeline,LinearLayout.LayoutParams(-1,dp(34)))
        controls.addView(elapsed)
        val back=action("↶  10 s"){seek(-1,0)}
        val ahead=action("10 s  ↷"){seek(1,0)}
        actions.addView(back);actions.addView(playPause);actions.addView(ahead)
        val tools=listOf(action("Áudio / CC",onTracks),action("Qualidade",onQuality),action("Episódios",onEpisodes),action("Opções",onSettings),action("Sair",onExit))
        tools.forEach{options.addView(it)}
        controls.addView(actions);controls.addView(options)
        // Explicit D-pad graph avoids scrolling or losing focus to the video surface.
        val transport=listOf(back,playPause,ahead)
        transport.forEachIndexed{i,v->
            v.nextFocusLeftId=transport[(i+transport.size-1)%transport.size].id
            v.nextFocusRightId=transport[(i+1)%transport.size].id
            v.nextFocusUpId=timeline.id;v.nextFocusDownId=tools[listOf(0,2,4)[i]].id
        }
        tools.forEachIndexed{i,v->
            v.nextFocusLeftId=tools[(i+tools.size-1)%tools.size].id;v.nextFocusRightId=tools[(i+1)%tools.size].id
            v.nextFocusUpId=transport[when(i){0,1->0;2->1;else->2}].id
            v.nextFocusDownId=v.id
        }
        timeline.nextFocusDownId=playPause.id;timeline.nextFocusUpId=timeline.id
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
        playPause.text=if(exo.playWhenReady&&exo.playbackState!=Player.STATE_ENDED)"Ⅱ  Pausar" else "▶  Reproduzir"
        status.text=(when{buffering->"Carregando…";exo.playbackState==Player.STATE_ENDED->"Concluído";!exo.playWhenReady->"Pausado";else->"Reproduzindo"})+"  "+info()
        val f=exo.videoFormat;quality.text=if(f!=null&&f.height>0)"Agora: "+QualityInfo.label(f.width,f.height)+" • "+f.width+"×"+f.height+" "+QualityInfo.hdr(f) else ""
        if((!exo.playWhenReady||exo.playbackState==Player.STATE_ENDED)&& !shown)keepVisible()
    }
    private fun toggle(){if(exo.playbackState==Player.STATE_ENDED){exo.seekTo(0);exo.play()}else if(exo.playWhenReady)exo.pause() else exo.play();keepVisible()}
    private fun seek(dir:Int,repeat:Int){if(exo.isCurrentMediaItemSeekable)exo.seekTo(PlaybackRules.seek(exo.currentPosition,exo.duration,dir,repeat));keepVisible()}
    fun keepVisible(){if(released)return;val wasHidden=!shown;controls.visibility=View.VISIBLE;shown=true;if(wasHidden)playPause.requestFocus();ui.removeCallbacks(hide);ui.postDelayed(hide,5000)}
    fun hideOrExit():Boolean {if(shown&&exo.isPlaying){ui.removeCallbacks(hide);controls.visibility=View.INVISIBLE;shown=false;requestFocus();return true};return false}
    fun focusPlay(){playPause.requestFocus();keepVisible()}
    fun captions(scale:Float){video.subtitleView?.setFractionalTextSize(0.0533f*scale)}
    fun dispose(){released=true;ui.removeCallbacksAndMessages(null);video.player=null}
    override fun dispatchKeyEvent(e:KeyEvent):Boolean {
        val key=e.keyCode
        if(e.action==KeyEvent.ACTION_UP&&key==interceptedKey){interceptedKey=-1;return true}
        val media=key in listOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_MEDIA_PLAY,KeyEvent.KEYCODE_MEDIA_PAUSE,KeyEvent.KEYCODE_MEDIA_REWIND,KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
        val arrows=key in listOf(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN)
        if(e.action==KeyEvent.ACTION_DOWN&&(media||(!shown&&arrows)||key==interceptedKey)){
            interceptedKey=key
            when(key){
                KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_MEDIA_REWIND->seek(-1,e.repeatCount)
                KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_MEDIA_FAST_FORWARD->seek(1,e.repeatCount)
                KeyEvent.KEYCODE_MEDIA_PLAY->{exo.play();keepVisible()}
                KeyEvent.KEYCODE_MEDIA_PAUSE->{exo.pause();keepVisible()}
                KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN->keepVisible()
                else->if(e.repeatCount==0)toggle()
            };return true
        }
        if(shown&&findFocus()===timeline&&key in listOf(KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT)){
            if(e.action==KeyEvent.ACTION_DOWN){interceptedKey=key;seek(if(key==KeyEvent.KEYCODE_DPAD_LEFT)-1 else 1,e.repeatCount)}
            return true
        }
        if(e.action==KeyEvent.ACTION_DOWN)keepVisible()
        return super.dispatchKeyEvent(e)
    }
}
