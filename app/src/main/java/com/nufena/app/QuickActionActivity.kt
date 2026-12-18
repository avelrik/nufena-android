package com.nufena.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nufena.app.ui.NufenaTheme
import com.nufena.app.ui.StopwatchPilot

/** Typed text is matched locally against a fixed, single-action vocabulary and never sent out. */
class QuickActionActivity : ComponentActivity() {
    private var request by mutableStateOf(0)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NufenaTheme {
                var input by remember(request) { mutableStateOf("") }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
                        Text("Nufena quick action", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { input = ""; finish() }) { Text("Close") }
                        OutlinedTextField(value=input, onValueChange={ if (it.length <= 100) input=it },
                            singleLine=true, label={ Text("Type an action") }, placeholder={ Text("Start stopwatch") },
                            modifier=Modifier.fillMaxWidth())
                        val match = input.trim().lowercase().replace(Regex("\\s+"), " ") in SUPPORTED
                        when {
                            match -> StopwatchPilot(showOutcome = false)
                            input.isBlank() -> Text("Try: Start stopwatch", Modifier.padding(top=8.dp))
                            else -> Text("The quick bubble only starts the stopwatch. Open Nufena to ask for other phone actions.", Modifier.padding(top=8.dp))
                        }
                    }
                }
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        request++
    }

    override fun onResume() {
        super.onResume()
        QuickBubbleService.quickActionForeground(true)
    }

    override fun onPause() {
        QuickBubbleService.quickActionForeground(false)
        super.onPause()
    }

    companion object {
        private val SUPPORTED = setOf("start stopwatch", "start the stopwatch", "open clock and start the stopwatch", "شغل الستوب واتش", "ابدأ ساعة الإيقاف")
    }
}
