package com.nufena.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The way in. The form itself is the live page, opened in its own screen, so this only has to say
 * what is about to happen and offer the way past it.
 */
@Composable
fun DoorScreen(onOpen: () -> Unit, onSkip: () -> Unit, message: String = "") {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        Text("Nufena", style = MaterialTheme.typography.displaySmall, color = Ink, fontWeight = FontWeight.SemiBold)
        Text("Cebalrai", style = MaterialTheme.typography.titleMedium, color = Accent, modifier = Modifier.padding(bottom = 24.dp))
        Text(
            "Sign in and your chats, files and quota follow you to this phone. The sign-in page is the live one from nufena.github.io, so it is always the same form the site has today.",
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
            modifier = Modifier.padding(bottom = 20.dp),
        )
        Button(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
        ) { Text("Open the sign-in page") }
        if (message.isNotEmpty()) {
            Text(message, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 12.dp))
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
