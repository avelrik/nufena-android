package com.nufena.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nufena.app.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A prose answer, with fenced code drawn as its own block instead of pasted into the sentence. */
@Composable
fun AnswerText(text: String, modifier: Modifier = Modifier) {
    val parts = text.split("```")
    Column(modifier) {
        parts.forEachIndexed { i, part ->
            if (i % 2 == 1) {
                val body = part.substringAfter('\n', part)
                CodeBlock(body.trim('\n'), "")
            } else if (part.isNotBlank()) {
                Text(
                    part.trim('\n'),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Ink,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
fun CodeBlock(code: String, label: String) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        if (label.isNotEmpty()) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(bottom = 4.dp))
        }
        Surface(color = androidx.compose.ui.graphics.Color(0xFF1D1C1A), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
                code,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = androidx.compose.ui.graphics.Color(0xFFF2EFE8),
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .heightIn(max = 320.dp)
                    .padding(12.dp),
            )
        }
    }
}

@Composable
fun Notice(text: String) {
    Surface(
        color = AccentSoft,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = Accent, modifier = Modifier.padding(10.dp))
    }
}

@Composable
fun Failure(text: String) {
    Surface(
        color = androidx.compose.ui.graphics.Color(0xFFFBE9E7),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = ErrorRed, modifier = Modifier.padding(10.dp))
    }
}

@Composable
fun Row12(content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) { content() }
}

/** An image a run made, fetched from the worker with the same session as the chat. */
@Composable
fun RemoteImage(url: String, modifier: Modifier = Modifier) {
    var bitmap by remember(url) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        val got = withContext(Dispatchers.IO) {
            runCatching {
                Api.client.newCall(Api.builder(url).get().build()).execute().use { r ->
                    val bytes = r.body?.bytes()
                    if (!r.isSuccessful || bytes == null) null
                    else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            }.getOrNull()
        }
        bitmap = got
        failed = got == null
    }
    when {
        bitmap != null -> Image(
            bitmap!!,
            contentDescription = "Image from this answer",
            contentScale = ContentScale.Fit,
            modifier = modifier.fillMaxWidth().padding(top = 8.dp).background(androidx.compose.ui.graphics.Color.White),
        )
        failed -> Notice("The image could not be loaded.")
        else -> Text("Loading the image…", style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 8.dp))
    }
}
