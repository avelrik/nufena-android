package com.nufena.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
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

    // The files a turn showed, kept beside the chat: reopening a conversation has to offer the same
    // cards, or the answer points at a control that is not there any more. Keyed by the question that
    // produced them, so a turn keeps its own files when the saved conversation is drawn again.
    private fun fileKey(conv: String, question: String) =
        conv + "\u0000" + question.trim().take(200)

    fun rememberTurnFiles(conv: String, question: String, cardsJson: String) {
        if (conv.isEmpty() || question.isBlank() || cardsJson.isEmpty()) return
        val key = "files:" + conv
        val box = runCatching { JSONObject(sp.getString(key, "") ?: "") }.getOrNull() ?: JSONObject()
        box.put(fileKey(conv, question), cardsJson)
        val order = (sp.getString("files.order", "") ?: "").split('\u0000')
            .filter { it.isNotEmpty() }.toMutableList()
        order.remove(conv); order.add(conv)
        var e = sp.edit()
        while (order.size > 30) e = e.remove("files:" + order.removeAt(0))
        e.putString(key, box.toString()).putString("files.order", order.joinToString("\u0000")).apply()
    }

    fun turnFiles(conv: String, question: String): String {
        if (conv.isEmpty() || question.isBlank()) return ""
        return runCatching {
            JSONObject(sp.getString("files:" + conv, "") ?: "").optString(fileKey(conv, question))
        }.getOrNull().orEmpty()
    }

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
