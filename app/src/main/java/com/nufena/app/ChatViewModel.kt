package com.nufena.app

import android.os.Handler
import android.util.Log
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.net.URLEncoder

/**
 * One conversation, streamed the way the page streams it: POST /run answers with server-sent
 * events, and each event is a piece of the turn (the plan, each step, the answer, the files it
 * left, the machine screen, a vault question).
 */
class ChatViewModel : ViewModel() {
    val turns = mutableStateListOf<Turn>()
    var busy by mutableStateOf(false); private set
    var needsSignIn by mutableStateOf(false)
    var conversation by mutableStateOf(Store.conversation)
    var status by mutableStateOf("")
    private var call: Call? = null
    private val main = Handler(Looper.getMainLooper())

    companion object {
        const val WIRE = "NufenaWire"
    }

    fun newChat() {
        conversation = ""
        Store.conversation = ""
        turns.clear()
        status = ""
    }

    fun stop() {
        call?.cancel()
        call = null
        busy = false
        turns.lastOrNull()?.running = false
    }

    fun send(question: String, attachmentId: String = "") {
        val text = question.trim()
        if (text.isEmpty() || busy) return
        val turn = Turn(text)
        turns.add(turn)
        busy = true
        status = "Working"
        val body = JSONObject().put("request", text).put("conversation", conversation).put("attach", attachmentId)
        val c = Api.stream(body)
        call = c
        Thread {
            try {
                c.execute().use { res ->
                    if (res.code == 401) {
                        Store.signOut()
                        main.post {
                            turn.error = "You need to sign in to run this."
                            turn.running = false
                            needsSignIn = true
                            busy = false
                            status = ""
                        }
                        return@use
                    }
                    if (!res.isSuccessful || res.body == null) {
                        val raw = res.body?.string().orEmpty()
                        var msg = ""
                        runCatching { msg = JSONObject(raw).optString("error") }.also {
                            if (msg.isEmpty()) msg = raw.take(200)
                        }
                        main.post {
                            turn.error = if (msg.isNotEmpty()) msg else "Refused (" + res.code + ")."
                            turn.running = false
                            busy = false
                            status = ""
                        }
                        return@use
                    }
                    val src = res.body!!.source()
                    var event = ""
                    val data = StringBuilder()
                    while (true) {
                        val line = src.readUtf8Line() ?: break
                        if (line.isEmpty()) {
                            if (data.isNotEmpty()) handle(turn, event, data.toString())
                            event = ""
                            data.setLength(0)
                        } else if (line.startsWith("event:")) {
                            event = line.substring(6).trim()
                        } else if (line.startsWith("data:")) {
                            data.append(line.substring(5).trim())
                        }
                    }
                    if (data.isNotEmpty()) handle(turn, event, data.toString())
                }
            } catch (e: Exception) {
                val m = e.message ?: ""
                main.post {
                    if (!turn.answer.isNotEmpty()) {
                        turn.error = if (m.contains("Canceled") || m.contains("cancel")) "Stopped." else "Stopped: the connection to the server dropped."
                    }
                }
            } finally {
                main.post {
                    turn.running = false
                    busy = false
                    status = ""
                }
            }
        }.start()
    }

    private fun handle(turn: Turn, event: String, raw: String) {
        // What came off the wire, kept in logcat so a screen that looks wrong can be traced to the
        // bytes the worker sent instead of guessed at from a screenshot. Step events carry the code
        // a run wrote, so the head of that field is logged with the raw event.
        if (event == "step") {
            Log.d(WIRE, "event=step raw=" + raw.take(2000))
            runCatching {
                val code = JSONObject(raw).optString("code")
                if (code.isNotEmpty()) Log.d(WIRE, "event=step code.head=" + code.take(200))
            }
        } else if (event == "answer" || event == "files" || event == "failed") {
            Log.d(WIRE, "event=" + event + " raw=" + raw.take(2000))
        }
        val d = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (event) {
            "conversation" -> {
                val id = d.optString("id")
                if (id.isNotEmpty()) {
                    conversation = id
                    Store.conversation = id
                }
            }
            "status" -> {
                val m = d.optString("message")
                main.post { status = if (m.isEmpty()) "Working" else m.replaceFirstChar { it.uppercase() } }
            }
            "plan" -> main.post {
                val goal = d.optString("goal")
                if (goal.isNotEmpty()) turn.goal = goal
                turn.steps.clear()
                val arr = d.optJSONArray("steps")
                if (arr != null) for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    turn.steps.add(Step(s.optString("kind"), s.optString("title"), s.optString("detail")))
                }
            }
            "step" -> main.post {
                val idx = d.optInt("index", -1)
                val statusText = d.optString("status")
                if (idx in turn.steps.indices) {
                    val s = turn.steps[idx]
                    if (statusText.isNotEmpty()) s.status = statusText
                    if (d.has("code") && d.optString("code").isNotEmpty()) s.code = d.optString("code")
                    if (d.has("output")) s.output = d.optString("output")
                    if (d.has("exit") && !d.isNull("exit")) s.exit = d.optInt("exit")
                    if (d.has("error") && d.optString("error").isNotEmpty()) s.error = d.optString("error")
                }
                // The step that carried a script is the run whose code and output belong under the
                // answer. The answer step reports prose in the same field and must not overwrite it.
                if (d.optString("code").isNotEmpty()) {
                    turn.code = d.optString("code")
                    turn.lang = d.optString("lang")
                    if (d.has("output")) turn.output = d.optString("output")
                    if (d.has("exit") && !d.isNull("exit")) turn.exit = d.optInt("exit")
                }
            }
            "answer" -> {
                val t = d.optString("text")
                if (t.isNotBlank()) main.post { turn.answer = t }
            }
            "files" -> main.post {
                val list = decodeFileCards(d.optJSONArray("files"))
                if (list.isNotEmpty()) {
                    turn.files = mergeFileCards(turn.files, list)
                    Store.rememberTurnFiles(conversation, turn.question, encodeFileCards(list))
                }
            }
            "notice" -> {
                val t = d.optString("text")
                if (t.isNotEmpty()) main.post { turn.notice = t }
            }
            "failed" -> {
                val r = d.optString("reason")
                main.post { turn.error = if (r.isEmpty()) "That did not finish. Try again." else r }
            }
            "vault" -> main.post {
                val site = d.optString("site")
                if (site.isNotEmpty()) turn.vault = VaultAsk(site, d.optString("label"), d.optString("scope"))
            }
            "live" -> {
                val url = d.optString("url")
                if (url.isNotEmpty()) main.post { turn.liveUrl = url }
            }
            "device" -> deviceStep(turn, d)
            "model" -> relay(d)
            else -> Unit
        }
    }

    /**
     * A phone step from the worker: say the sentence, do the one thing, answer with what actually
     * happened. A step with no sentence is refused, and so is one asked for while the phone-actions
     * switch is off - the person sees why instead of a silence.
     */
    private fun deviceStep(turn: Turn, d: JSONObject) {
        val id = d.optString("id")
        val op = d.optString("op")
        val say = d.optString("say").trim()
        val args = d.optJSONObject("args") ?: JSONObject()
        if (say.isNotEmpty()) main.post { turn.deviceSay = say }
        if (say.isEmpty()) {
            answerDevice(id, op, false, null, "nothing said what this step was about to do, so it was not done")
            return
        }
        val service = DeviceActionService.connected
        if (service == null) {
            main.post { turn.deviceAsk = true }
            answerDevice(id, op, false, null, "the phone-actions switch is off, so nothing on the phone was touched")
            return
        }
        main.post { turn.deviceAsk = false }
        service.submit(op, args, say) { out ->
            val ok = out.optBoolean("ok")
            answerDevice(id, op, ok, out, out.optString("error"))
        }
    }

    private fun answerDevice(id: String, op: String, ok: Boolean, result: JSONObject?, error: String) {
        if (id.isEmpty()) return
        Thread {
            val body = JSONObject().put("id", id).put("conversation", conversation).put("ok", ok).put("op", op)
            if (ok && result != null) body.put("result", result) else body.put("error", error)
            runCatching { Api.post("/device", body) }
        }.start()
    }

    /**
     * A run can ask this client to make one model call on its behalf: fetch the lane, post the
     * body, hand the answer back on /relay. Skipping it stalls the run, so it is answered.
     */
    private fun relay(d: JSONObject) {
        val rid = d.optString("rid")
        val url = d.optString("url")
        val body = d.optString("body")
        if (rid.isEmpty() || url.isEmpty()) return
        Thread {
            try {
                val rb = Api.builder(url).post(body.toRequestBody("application/json".toMediaType()))
                Api.client.newCall(rb.build()).execute().use { r ->
                    val text = r.body?.string().orEmpty()
                    Api.post("/relay", JSONObject().put("rid", rid).put("status", r.code).put("text", text.take(200000)))
                }
            } catch (e: Exception) {
                runCatching {
                    Api.post("/relay", JSONObject().put("rid", rid).put("status", 0).put("text", e.message ?: "relay failed"))
                }
            }
        }.start()
    }

    /** Open a saved conversation and draw it the way the live one was drawn. */
    fun open(convId: String, done: (Boolean) -> Unit = {}) {
        Thread {
            val r = runCatching { Api.get("/conversation?id=" + URLEncoder.encode(convId, "UTF-8")) }.getOrNull()
            val doc = r?.body?.optJSONObject("conversation")
            if (doc == null) { main.post { done(false) }; return@Thread }
            val built = ArrayList<Turn>()
            val msgs = doc.optJSONArray("msgs")
            var current: Turn? = null
            if (msgs != null) for (i in 0 until msgs.length()) {
                val m = msgs.optJSONObject(i) ?: continue
                val role = m.optString("role")
                if (role == "user") {
                    current = Turn(m.optString("text"))
                    current.running = false
                    built.add(current)
                } else if (current != null) {
                    val text = m.optString("text")
                    if (text.isNotEmpty()) current.answer = text
                    val attached = decodeFileCards(m.optJSONArray("files"))
                    if (attached.isNotEmpty()) current.files = mergeFileCards(current.files, attached)
                    val steps = m.optJSONArray("steps")
                    if (steps != null) for (j in 0 until steps.length()) {
                        val s = steps.optJSONObject(j) ?: continue
                        if (s.optString("code").isNotEmpty()) {
                            current.code = s.optString("code")
                            current.lang = s.optString("lang")
                            current.output = s.optString("output")
                            if (s.has("exit") && !s.isNull("exit")) current.exit = s.optInt("exit")
                        }
                    }
                }
            }
            // A file card the server saved per message wins; otherwise the cards this device showed
            // for that question come back, so the reopened turn still offers its files.
            val docId = doc.optString("id", convId)
            built.forEach { t ->
                val kept = runCatching { JSONArray(Store.turnFiles(docId, t.question)) }.getOrNull()
                val cards = decodeFileCards(kept)
                if (cards.isNotEmpty()) t.files = mergeFileCards(t.files, cards)
            }
            main.post {
                conversation = convId
                Store.conversation = convId
                turns.clear()
                turns.addAll(built)
                done(true)
            }
        }.start()
    }
}

/** Only validated, actual links are file cards; prose that mentions a file is not an attachment. */
internal fun decodeFileCards(files: JSONArray?): List<FileItem> = buildList {
    if (files == null) return@buildList
    for (i in 0 until files.length()) {
        val f = files.optJSONObject(i) ?: continue
        val name = f.optString("name", "").trim()
        val raw = f.optString("url", "").trim()
        if (name.isEmpty() || raw.isEmpty()) continue
        // The worker's own files come back as a path; anything else has to be a real link. A name
        // with no usable link is not a card, because a card that opens nothing is the lie.
        val url = if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) raw
                  else Api.BASE + (if (raw.startsWith("/")) raw else "/" + raw)
        if (runCatching { java.net.URI(url) }.getOrNull()?.host.isNullOrBlank()) continue
        add(FileItem(name, url, f.optBoolean("image"), f.optLong("bytes").coerceAtLeast(0)))
    }
}

internal fun encodeFileCards(cards: List<FileItem>): String {
    val arr = JSONArray()
    cards.forEach { f ->
        arr.put(JSONObject().put("name", f.name).put("url", f.url).put("image", f.image).put("bytes", f.bytes))
    }
    return arr.toString()
}

private fun mergeFileCards(old: List<FileItem>, new: List<FileItem>) =
    (old + new).distinctBy { it.name to it.url }
