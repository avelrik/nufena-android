package com.nufena.app

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/**
 * What has to survive a restart: the session token, the account label, and the conversation
 * that is open. The token is the credential, so it lives in the app's private storage and
 * nothing else in the app writes over it.
 */
object Store {
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.applicationContext.getSharedPreferences("nufena", Context.MODE_PRIVATE)
        if (sp.getString("visitor", "").isNullOrEmpty()) {
            sp.edit().putString("visitor", UUID.randomUUID().toString()).apply()
        }
    }

    var token: String
        get() = sp.getString("token", "") ?: ""
        set(value) { sp.edit().putString("token", value).apply() }

    var email: String
        get() = sp.getString("email", "") ?: ""
        set(value) { sp.edit().putString("email", value).apply() }

    var name: String
        get() = sp.getString("name", "") ?: ""
        set(value) { sp.edit().putString("name", value).apply() }

    var conversation: String
        get() = sp.getString("conversation", "") ?: ""
        set(value) { sp.edit().putString("conversation", value).apply() }

    val visitor: String
        get() = sp.getString("visitor", "") ?: ""

    fun signedIn(): Boolean = token.isNotEmpty()

    fun signOut() {
        sp.edit().remove("token").remove("email").remove("name").remove("conversation").apply()
        // The door is the live page, and that page keeps its own session in the WebView's storage.
        // Clearing only this app's copy leaves the page able to hand the same session straight back
        // on the next launch, which looks to a person like signing out did nothing.
        runCatching {
            android.webkit.WebStorage.getInstance().deleteAllData()
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
            android.webkit.CookieManager.getInstance().flush()
        }
    }
}
