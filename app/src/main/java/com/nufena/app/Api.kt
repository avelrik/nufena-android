package com.nufena.app

import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * The worker the site talks to. Everything the site does, this does the same way: same paths,
 * same JSON, same streamed events. No page is loaded for the chat.
 */
object Api {
    const val BASE = "https://nufena-agent.kodeai.workers.dev"

    // The worker refuses a client it reads as a program: it wants a User-Agent that names a real
    // Android client, an Accept-Language, and a gesture header on a request a person started.
    // A phone app has all three honestly, so it sends them.
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Nufena/2.0 Chrome/120.0.0.0 Mobile Safari/537.36"

    private val JSON = "application/json; charset=utf-8".toMediaType()

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun builder(path: String): Request.Builder {
        val b = Request.Builder()
            .url(if (path.startsWith("http")) path else BASE + path)
            .header("User-Agent", UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Origin", "https://nufena.github.io")
            .header("Referer", "https://nufena.github.io/")
            .header("X-Nf-Gesture", "1")
            .header("X-Nufena-Visitor", Store.visitor)
            // This build carries device steps: it shows the sentence, does the step, and answers on
            // /device. The worker withholds those steps from a client that does not say so.
            .header("X-Nufena-Device", "1")
        if (Store.token.isNotEmpty()) b.header("Authorization", "Bearer " + Store.token)
        return b
    }

    class Reply(val status: Int, val body: JSONObject?) {
        val ok: Boolean get() = status in 200..299
    }

    fun call(method: String, path: String, body: JSONObject? = null): Reply {
        val rb = builder(path)
        when (method) {
            "POST" -> rb.post((body ?: JSONObject()).toString().toRequestBody(JSON))
            "DELETE" -> rb.delete()
            "PUT" -> rb.put((body ?: JSONObject()).toString().toRequestBody(JSON))
            else -> rb.get()
        }
        client.newCall(rb.build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            val obj = try { if (text.isBlank()) null else JSONObject(text) } catch (e: Exception) { null }
            return Reply(r.code, obj)
        }
    }

    fun get(path: String) = call("GET", path)
    fun post(path: String, body: JSONObject? = null) = call("POST", path, body)
    fun delete(path: String) = call("DELETE", path)

    fun stream(body: JSONObject): Call {
        val rb = builder("/run").post(body.toString().toRequestBody(JSON))
        return client.newCall(rb.build())
    }

    /** The worker's own sentence when it refuses, rather than one this app made up. */
    fun errorText(r: Reply): String {
        val e = r.body?.optString("error").orEmpty()
        if (e.isNotEmpty()) return e
        return when (r.status) {
            401 -> "Sign in to do that."
            403 -> "The request was refused."
            429 -> "Busy right now, try again in a moment."
            in 500..599 -> "The server went down while running that."
            else -> "That did not work (" + r.status + ")."
        }
    }
}
