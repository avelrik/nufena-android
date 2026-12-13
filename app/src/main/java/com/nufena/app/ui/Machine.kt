package com.nufena.app.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nufena.app.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The machine's screen, drawn from the frames the worker hands back, with taps mapped through the
 * frame's own device size rather than a guessed ratio.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MachineScreen(url: String, onClose: () -> Unit) {
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var state by remember { mutableStateOf("Connecting to the computer…") }
    var devW by remember { mutableStateOf(0) }
    var devH by remember { mutableStateOf(0) }
    var shown by remember { mutableStateOf(IntSize(0, 0)) }
    var control by remember { mutableStateOf("") }
    var seq by remember { mutableStateOf(-1) }
    var typed by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun post(body: JSONObject) {
        scope.launch { withContext(Dispatchers.IO) { runCatching { Api.post(url, body) } } }
    }

    LaunchedEffect(url) {
        while (true) {
            val r = withContext(Dispatchers.IO) { runCatching { Api.get(url) }.getOrNull() }
            val b = r?.body
            if (b == null) {
                state = "The live picture has dropped: nothing is arriving from the machine."
                frame = null
            } else {
                when (b.optString("state")) {
                    "asleep" -> { state = "The machine is not available right now, so there is no picture to show."; frame = null }
                    "dropped" -> { state = "The live picture has dropped: nothing is arriving from the machine."; frame = null }
                    else -> {
                        val s = b.optInt("seq", -1)
                        if (s != seq) {
                            val b64 = b.optString("jpeg")
                            if (b64.isNotEmpty()) {
                                val raw = Base64.decode(b64.substringAfter("base64,"), Base64.DEFAULT)
                                frame = BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap()
                                seq = s
                            }
                        }
                        b.optJSONObject("meta")?.let { m ->
                            val w = m.optInt("deviceWidth")
                            val h = m.optInt("deviceHeight")
                            if (w > 0 && h > 0) { devW = w; devH = h }
                        }
                        control = b.optString("control")
                        state = if (b.optBoolean("fresh")) "Live. Tap the screen to click where you point." else "Live, and nothing has changed on the page."
                    }
                }
            }
            delay(700)
        }
    }

    Scaffold(
        containerColor = Color(0xFF141312),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF141312), titleContentColor = Color.White),
                title = { Text("Machine screen") },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White) }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(12.dp)) {
            Text(state, style = MaterialTheme.typography.bodySmall, color = Color(0xFFBFBAB0), modifier = Modifier.padding(bottom = 8.dp))
            frame?.let { img ->
                Image(
                    img,
                    contentDescription = "Machine screen",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { shown = it }
                        .pointerInput(devW, devH, shown) {
                            detectTapGestures { off ->
                                if (devW <= 0 || devH <= 0 || shown.width == 0) return@detectTapGestures
                                if (control != "person") post(JSONObject().put("takeover", true))
                                val x = (off.x / shown.width * devW).toInt()
                                val y = (off.y / shown.height * devH).toInt()
                                post(JSONObject().put("type", "click").put("x", x).put("y", y))
                            }
                        },
                )
            }
            if (control == "person") {
                Surface(color = Color(0xFF231F1B), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("You have control. The assistant has stopped and will do nothing until you hand it back.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFEFE7D8))
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = typed,
                                onValueChange = { typed = it },
                                placeholder = { Text("Type here") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    val v = typed
                                    typed = ""
                                    post(JSONObject().put("type", "text").put("text", v))
                                    post(JSONObject().put("type", "key").put("key", "Enter").put("code", "Enter").put("vk", 13))
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                            ) { Text("Send") }
                        }
                        Row(Modifier.padding(top = 8.dp)) {
                            Button(
                                onClick = { post(JSONObject().put("release", true)) },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A342C), contentColor = Color.White),
                            ) { Text("Hand it back") }
                        }
                    }
                }
            }
        }
    }
}
