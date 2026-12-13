package com.nufena.app

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import java.net.URLDecoder

/**
 * Google's own page, hosted by Google. The app cannot draw that, so it is the one place a WebView
 * is right. The token comes back in the URL fragment on the site's address; it is taken here and
 * stored, which is what stops the app asking again after the browser has signed in.
 */
class GoogleActivity : ComponentActivity() {
    private var finished = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wv = WebView(this)
        val s: WebSettings = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.userAgentString =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                take(request.url.toString())

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (url != null) take(url)
            }
        }
        setContentView(wv)
        wv.loadUrl(Api.BASE + "/auth/google/start")
    }

    /** True when this URL is the way back, so the WebView must not load it. */
    private fun take(url: String): Boolean {
        if (!url.startsWith("https://nufena.github.io")) return false
        Regex("[#&]t=([^&]+)").find(url)?.groupValues?.get(1)?.let { raw ->
            finishWith(URLDecoder.decode(raw, "UTF-8"), "")
            return true
        }
        Regex("[?&]signin=([^&]+)").find(url)?.groupValues?.get(1)?.let { raw ->
            finishWith("", "Google sign-in did not finish (" + URLDecoder.decode(raw, "UTF-8") + "). Try again.")
            return true
        }
        return false
    }

    private fun finishWith(token: String, error: String) {
        if (finished) return
        finished = true
        setResult(
            RESULT_OK,
            android.content.Intent().putExtra("token", token).putExtra("error", error),
        )
        finish()
    }
}
