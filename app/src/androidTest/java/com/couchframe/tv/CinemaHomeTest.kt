package com.couchframe.tv

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CinemaHomeTest {
    private fun descendants(v:View):List<View> =
        listOf(v) + if(v is ViewGroup) (0 until v.childCount).flatMap{descendants(v.getChildAt(it))} else emptyList()

    @Test fun compactNavigationAndDpadActivatePlay() {
        val movie=JSONObject().put("title","Vídeo autorizado").put("position",1000).put("duration",10000)
        var played=0
        lateinit var home:CinemaHome
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            scenario.onActivity{activity->
                home=CinemaHome(activity,movie,listOf(CinemaHome.Shelf("Continuar assistindo",listOf(movie),true)),
                    "Todos",listOf("Início" to {}, "Buscar" to {}, "Adicionar" to {}),{played++},{})
                activity.setContentView(home)
                home.focusInitial()
            }
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity{activity->
                val nav=home.getChildAt(0)
                val density=activity.resources.displayMetrics.density
                assertEquals((52*density).toInt(),nav.height)
                assertTrue(nav.hasFocus())
                val play=descendants(home).filterIsInstance<TextView>().first{it.text.toString()=="▶  Continuar"}
                assertTrue(play.requestFocus())
                assertTrue(activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER)))
                assertTrue(activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER)))
                assertEquals(1,played)
            }
        }
    }
}
