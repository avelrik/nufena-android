package com.nufena.app

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import org.json.JSONObject
import org.json.JSONTokener

/** Loads the site's live sign-in. A URL or recovery-code timer is never a sign-in result. */
class SignInActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var logo: ImageView
    private lateinit var errorPane: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var done = false
    private var generation = 0
    private var failed = false
    private var exitReason = "unknown"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED, Intent().putExtra("exit_reason", "interrupted"))
        android.util.Log.i(TAG, "opened restored=" + (savedInstanceState != null))
        web = WebView(this)
        logo = ImageView(this).apply {
            setImageResource(R.drawable.nufena_mark)
            contentDescription = "Loading Nufena sign-in"
        }
        errorPane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            visibility = View.GONE
            addView(TextView(context).apply { text = "The live sign-in page could not load." })
            addView(Button(context).apply { text = "Try again"; setOnClickListener { loadLive() } })
            addView(Button(context).apply { text = "Close"; setOnClickListener { cancel("close_requested") } })
        }
        val markSize = (80 * resources.displayMetrics.density).toInt()
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            addView(web, FrameLayout.LayoutParams(-1, -1))
            addView(logo, FrameLayout.LayoutParams(markSize, markSize, Gravity.CENTER))
            addView(errorPane, FrameLayout.LayoutParams(-1, -1))
        }
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            loadWithOverviewMode = true
            useWideViewPort = true
            allowFileAccess = false
            allowContentAccess = false
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                generation++ // Ignore any JS callback left over from the previous page.
            }

            override fun onPageFinished(view: WebView, url: String?) {
                logo.visibility = View.GONE
                if (!failed && isDoorOrigin(url)) {
                    android.util.Log.d(TAG, "door=live")
                    watchSiteSignal(++generation)
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showLoadError("network_${error.errorCode}")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame && response.statusCode >= 400) showLoadError("http_${response.statusCode}")
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return request.isForMainFrame && request.url.scheme != "https"
            }
        }
        setContentView(frame)
        loadLive()
    }

    private fun loadLive() {
        generation++
        failed = false
        errorPane.visibility = View.GONE
        logo.visibility = View.VISIBLE
        web.visibility = View.VISIBLE
        web.loadUrl(LIVE)
    }

    private fun showLoadError(reason: String) {
        if (done) return
        failed = true
        generation++
        android.util.Log.w(TAG, "live_page_error reason=$reason")
        logo.visibility = View.GONE
        web.visibility = View.INVISIBLE
        errorPane.visibility = View.VISIBLE
    }

    // The site's established nufena: signed-in message has a same-origin boolean mirror.
    // Reading it from the top frame avoids exposing a Java interface to all iframes.
    // The recovery gate check also protects a user while older page JS is still cached at the edge.
    private fun watchSiteSignal(run: Int) {
        fun again() = handler.postDelayed({ watchSiteSignal(run) }, 400)
        if (done || failed || run != generation || !isDoorOrigin(web.url)) return
        web.evaluateJavascript(SIGNAL_JS) { value ->
            if (done || failed || run != generation || !isDoorOrigin(web.url)) return@evaluateJavascript
            if (value != "true") { again(); return@evaluateJavascript }
            // The signal is boolean only. The authenticated native API needs the credential,
            // so read it separately inside the verified origin, never in a bridge event or log.
            web.evaluateJavascript(CREDENTIAL_JS) session@{ raw ->
                if (done || failed || run != generation || !isDoorOrigin(web.url)) return@session
                val doc = runCatching {
                    val payload = JSONTokener(raw ?: "null").nextValue() as String
                    JSONObject(payload)
                }.getOrNull()
                val token = doc?.optString("t", "").orEmpty()
                if (token.isBlank() || token == "null" || token == "undefined") {
                    android.util.Log.w(TAG, "site_complete_without_credential")
                    again()
                    return@session
                }
                done = true
                exitReason = "site_session_complete"
                Store.name = doc?.optString("n").orEmpty()
                Store.email = doc?.optString("e").orEmpty()
                Store.token = token
                setResult(RESULT_OK, Intent().putExtra("signed_in", true))
                finish()
            }
        }
    }

    private fun cancel(reason: String) {
        exitReason = reason
        setResult(RESULT_CANCELED, Intent().putExtra("exit_reason", reason))
        finish()
    }

    override fun onBackPressed() {
        if (failed || !isDoorOrigin(web.url)) { cancel("back_requested"); return }
        web.evaluateJavascript(RECOVERY_JS) { showing ->
            if (done || isFinishing) return@evaluateJavascript
            if (showing == "true") Toast.makeText(this, "Save your recovery code, then tap Done.", Toast.LENGTH_SHORT).show()
            else cancel("back_requested")
        }
    }

    override fun finish() {
        android.util.Log.i(TAG, "finish reason=$exitReason completed=$done")
        super.finish()
    }

    override fun onDestroy() {
        generation++
        handler.removeCallbacksAndMessages(null)
        android.util.Log.i(TAG, "destroy reason=$exitReason changingConfig=$isChangingConfigurations finishing=$isFinishing")
        if (::web.isInitialized) {
            (web.parent as? FrameLayout)?.removeView(web)
            web.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val LIVE = "https://nufena.github.io/"
        private const val TAG = "NufenaDoor"
        private fun isDoorOrigin(value: String?): Boolean {
            val url = value?.let(Uri::parse) ?: return false
            return url.scheme == "https" && url.host == "nufena.github.io" && (url.port == -1 || url.port == 443)
        }
        private const val READY = "location.origin==='https://nufena.github.io'&&window.__nfSignedIn===true&&(document.getElementById('gate')||{}).hidden===true"
        private const val SIGNAL_JS = "(function(){return !!($READY)})()"
        private const val CREDENTIAL_JS = "(function(){try{if(!($READY))return '';return JSON.stringify({t:localStorage.getItem('nufena.token')||'',n:localStorage.getItem('nufena.name')||'',e:localStorage.getItem('nufena.email')||''})}catch(e){return ''}})()"
        private const val RECOVERY_JS = "(function(){if(location.origin!=='https://nufena.github.io')return false;var g=document.getElementById('gate'),c=document.getElementById('codeShown');return !!(g&&!g.hidden&&c&&!c.hidden)})()"
    }
}
