package com.nufena.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nufena.app.Api
import com.nufena.app.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The door. Google opens a page Google hosts; the email door is the worker's own code flow.
 * Either way the token comes back here and is stored, so the next launch does not ask again.
 */
@Composable
fun SignInScreen(onGoogle: () -> Unit, onSignedIn: (String) -> Unit, onSkip: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var stage by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Nufena", style = MaterialTheme.typography.displaySmall, color = Ink, fontWeight = FontWeight.SemiBold)
        Text("Cebalrai", style = MaterialTheme.typography.titleMedium, color = Accent, modifier = Modifier.padding(bottom = 28.dp))
        Text(
            "Sign in and your chats, files and quota follow you to this phone. Nothing here is the site in a frame: this is the app.",
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
            modifier = Modifier.padding(bottom = 20.dp),
        )

        Button(
            onClick = onGoogle,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = androidx.compose.ui.graphics.Color.White),
        ) { Text("Continue with Google") }

        Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.weight(1f).height(1.dp), color = Line) {}
            Text("  or  ", style = MaterialTheme.typography.labelSmall, color = Muted)
            Surface(Modifier.weight(1f).height(1.dp), color = Line) {}
        }

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Your email") },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        if (stage == 1) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                label = { Text("The six digits from the email") },
                singleLine = true,
                enabled = !busy,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    busy = true
                    message = ""
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching { Api.post("/email/start", JSONObject().put("email", email.trim())) }.getOrNull()
                        }
                        busy = false
                        if (res == null) { message = "That did not reach the server."; return@launch }
                        if (res.ok) {
                            stage = 1
                            message = "The code is on its way to " + email.trim() + ". It works once, for ten minutes."
                        } else {
                            message = Api.errorText(res)
                        }
                    }
                },
                enabled = !busy && stage == 0 && email.contains("@"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = androidx.compose.ui.graphics.Color.White),
            ) { Text("Email me a code") }

            if (stage == 1) {
                Button(
                    onClick = {
                        busy = true
                        message = ""
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                runCatching {
                                    Api.post("/email/verify", JSONObject().put("email", email.trim()).put("code", code.trim()))
                                }.getOrNull()
                            }
                            busy = false
                            if (res == null) { message = "That did not reach the server."; return@launch }
                            val token = res.body?.optString("token").orEmpty()
                            if (res.ok && token.isNotEmpty()) {
                                Store.token = token
                                Store.name = res.body?.optString("name").orEmpty()
                                Store.email = res.body?.optString("email").orEmpty()
                                onSignedIn(token)
                            } else {
                                message = Api.errorText(res)
                            }
                        }
                    },
                    enabled = !busy && code.length >= 6,
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Sign in") }
            }
        }

        if (busy) {
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Accent)
                Text(" Working…", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
        if (message.isNotEmpty()) {
            Text(message, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 14.dp))
        }

        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onSkip) { Text("Use it without an account", color = Muted) }
        Text(
            "Without an account the worker allows one message, then asks you to sign in.",
            style = MaterialTheme.typography.labelSmall,
            color = Muted,
        )
    }
}
