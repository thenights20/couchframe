package com.couchframe.tv

import android.graphics.Color
import android.view.KeyEvent
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ProviderRemoteTest {
    @Test fun remoteOkClicksRealWebViewButtonExactlyOnce() {
        val loaded = CountDownLatch(1)
        val clicked = CountDownLatch(1)
        var clickCount = ""
        lateinit var web: WebView
        lateinit var remote: ProviderRemote
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val host = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
                web = WebView(activity)
                web.settings.javaScriptEnabled = true
                host.addView(web, FrameLayout.LayoutParams(-1, -1))
                activity.setContentView(host)
                remote = ProviderRemote(host, web)
                web.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        loaded.countDown()
                    }
                }
                web.loadDataWithBaseURL(null, """
                    <html><head><meta name="viewport" content="width=device-width, initial-scale=1"></head>
                    <body style="margin:0;height:100vh;display:grid;place-items:center">
                    <button style="width:160px;height:100px" onclick="window.clicks++">Play</button>
                    <script>window.clicks=0;</script></body></html>
                """.trimIndent(), "text/html", "UTF-8", null)
            }
            assertTrue("WebView fixture did not load", loaded.await(30, TimeUnit.SECONDS))
            // Allow the WebView compositor to present the loaded page.
            Thread.sleep(1000)
            scenario.onActivity {
                assertTrue(web.width > 0 && web.height > 0)
                assertTrue(remote.key(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)))
                assertTrue(remote.key(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)))
                // A duplicate release must not dispatch a second click.
                assertTrue(remote.key(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)))
            }
            Thread.sleep(1000)
            scenario.onActivity {
                web.evaluateJavascript("String(window.clicks)") { value -> clickCount = value; clicked.countDown() }
            }
            assertTrue(clicked.await(10, TimeUnit.SECONDS))
            assertEquals("\"1\"", clickCount)
            scenario.onActivity { remote.close(); web.destroy() }
        }
    }
}
