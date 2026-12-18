package com.nufena.app

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import org.json.JSONObject
import java.net.URLDecoder

/**
 * The door. Sign-in is the site's own page, loaded live, so the form on the phone is always the form
 * the server expects - there is no second copy of it in this app to fall out of date.
 *
 * The page keeps its session in its own storage under nufena.token. The moment that appears, this
 * activity lifts it into the app's native store and closes; from there the chat is drawn by the app
 * and the session survives a restart without asking again. That is the bug the old build had: the
 * browser it opened kept the session and the app never saw it.
 *
 * If the live page cannot load at all, the copy packaged in the APK is shown instead, generated from
 * the served index.html. It is a fallback for no network, never the source of the form.
 */
class SignInActivity : ComponentActivity() {
    private lateinit var web: WebView
    private val handler = Handler(Looper.getMainLooper())
    private var done = false
    private var pollRun = 0
    private var triedFallback = false
    private var tokenSeen = ""
    private var tokenSeenAt = 0L
    private var exitReason = "unknown"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED, Intent().putExtra("exit_reason", "interrupted"))
        android.util.Log.i("NufenaDoor", "opened restored=" + (savedInstanceState != null))
        web = WebView(this)
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.nufena_mark)
            contentDescription = "Loading Nufena sign-in"
        }
        val markSize = (80 * resources.displayMetrics.density).toInt()
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            addView(web, FrameLayout.LayoutParams(-1, -1))
            addView(logo, FrameLayout.LayoutParams(markSize, markSize, Gravity.CENTER))
        }
        val s: WebSettings = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        // The door must never be a remembered copy: a cached page is how a person ends up typing
        // into a form the server no longer has.
        s.cacheMode = WebSettings.LOAD_NO_CACHE
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (url != null) takeTokenFromUrl(url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                frame.removeView(logo)
                if (isDoorOrigin(url)) {
                    android.util.Log.d("NufenaDoor", if (triedFallback) "door=fallback" else "door=live")
                }
                startPolling()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    android.util.Log.w("NufenaDoor", "main_frame_error code=" + error.errorCode)
                    loadBundled()
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (url.startsWith("http")) return false
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                return true
            }
        }
        setContentView(frame)
        // A stale cache would keep the door on an old form even after the site is fixed.
        web.clearCache(true)
        web.loadUrl(LIVE)
        startPolling()
    }

    /** Google's return puts the token in the fragment, before the page's own storage exists. */
    private fun takeTokenFromUrl(url: String) {
        if (!isDoorOrigin(url)) return
        Regex("[#&]t=([^&]+)").find(url)?.groupValues?.get(1)?.let { raw ->
            finishWith(URLDecoder.decode(raw, "UTF-8"), "oauth_return")
        }
    }

    private fun startPolling() {
        pollRun++
        val run = pollRun
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (done || run != pollRun) return
                web.evaluateJavascript(POLL_JS) { value ->
                    if (done) return@evaluateJavascript
                    val raw = value?.trim()?.removeSurrounding("\"")?.replace("\\\"", "\"")?.replace("\\\\", "\\")
                    val obj = runCatching { JSONObject(raw ?: "") }.getOrNull()
                    val token = obj?.optString("t").orEmpty()
                    if (token.isNotEmpty() && token != "null") {
                        // The page shows a new account its recovery code once, and says it is the only
                        // way back in. Closing on the token alone would throw that away before it could
                        // be read, so the door stays up while the page still holds the code on screen.
                        if (tokenSeen.isEmpty()) {
                            tokenSeen = token
                            tokenSeenAt = SystemClock.elapsedRealtime()
                            if (obj?.optString("n").orEmpty().isNotEmpty()) Store.name = obj!!.optString("n")
                            if (obj?.optString("e").orEmpty().isNotEmpty()) Store.email = obj!!.optString("e")
                            Store.token = token
                        }
                        val gateOpen = obj?.optInt("o") == 1
                        val waited = SystemClock.elapsedRealtime() - tokenSeenAt
                        if (!gateOpen) finishWith(tokenSeen, "session_and_closed_gate")
                        else if (waited > CODE_WAIT_MS) finishWith(tokenSeen, "recovery_timeout_with_session")
                        else handler.postDelayed(this, 600)
                    } else {
                        handler.postDelayed(this, 600)
                    }
                }
            }
        }, 600)
    }

    private fun loadBundled() {
        if (triedFallback || done) return
        triedFallback = true
        val html = runCatching { assets.open("index.html").bufferedReader().readText() }.getOrNull()
        if (html == null) {
            exitReason = "fallback_unavailable"
            setResult(RESULT_CANCELED, Intent().putExtra("exit_reason", exitReason)
                .putExtra("error", "The sign-in page did not load and no copy is packaged."))
            finish()
            return
        }
        android.util.Log.d("NufenaDoor", "door=fallback bundled copy in use")
        web.loadDataWithBaseURL(LIVE, html, "text/html", "utf-8", null)
    }

    private fun finishWith(token: String, reason: String) {
        if (done || token.isBlank() || token == "null" || token == "undefined") return
        done = true
        exitReason = reason
        handler.removeCallbacksAndMessages(null)
        Store.token = token
        setResult(RESULT_OK, Intent().putExtra("token", token))
        finish()
    }

    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else {
            exitReason = "back_requested"
            setResult(RESULT_CANCELED, Intent().putExtra("exit_reason", exitReason))
            finish()
        }
    }

    override fun finish() {
        android.util.Log.i("NufenaDoor", "finish reason=$exitReason verifiedHandoff=$done")
        super.finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        android.util.Log.i("NufenaDoor", "destroy reason=$exitReason changingConfig=$isChangingConfigurations finishing=$isFinishing")
        super.onDestroy()
    }

    companion object {
        const val LIVE = "https://nufena.github.io/"

        private fun isDoorOrigin(value: String?): Boolean {
            val url = value?.let(Uri::parse) ?: return false
            return url.scheme == "https" && url.host == "nufena.github.io" && (url.port == -1 || url.port == 443)
        }

        /** Long enough to read the code and write it down; the page's Done closes it sooner. */
        private const val CODE_WAIT_MS = 180_000L

        /**
         * Reads the session the page keeps, and whether the page still has its gate open. A gate
         * that is open with the code box visible is a person who has not written the code down yet.
         */
        private const val POLL_JS =
            "(function(){try{if(location.origin!=='https://nufena.github.io')return '';var g=document.getElementById('gate');" +
                "return JSON.stringify({t:localStorage.getItem('nufena.token')||''," +
                "n:localStorage.getItem('nufena.name')||'',e:localStorage.getItem('nufena.email')||''," +
                "o:(g&&!g.hidden)?1:0})}catch(e){return ''}})()"
    }
}
