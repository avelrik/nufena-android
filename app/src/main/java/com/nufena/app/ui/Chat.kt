package com.nufena.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nufena.app.Api
import com.nufena.app.ChatViewModel
import com.nufena.app.FileItem
import com.nufena.app.Step
import com.nufena.app.Store
import com.nufena.app.Turn
import com.nufena.app.VaultAsk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    vm: ChatViewModel,
    signedIn: Boolean,
    who: String,
    onSignIn: () -> Unit,
    onOpenPanel: (Panel) -> Unit,
    onOpenMachine: (String) -> Unit,
    onOpenWeb: (String) -> Unit,
    onOpenFile: (String, String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(vm.turns.size, vm.turns.lastOrNull()?.answer, vm.turns.lastOrNull()?.files) {
        if (vm.turns.isNotEmpty()) listState.animateScrollToItem(vm.turns.size - 1)
    }
    LaunchedEffect(vm.needsSignIn) { if (vm.needsSignIn) onSignIn() }

    Scaffold(
        containerColor = Paper,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                navigationIcon = {
                    IconButton(onClick = { onOpenPanel(Panel.ACCOUNT) }) {
                        Icon(Icons.Filled.Menu, contentDescription = "Menu", tint = Ink)
                    }
                },
                title = {
                    Column {
                        Text("Nufena", fontWeight = FontWeight.SemiBold, color = Ink)
                        Text(
                            if (signedIn && who.isNotEmpty()) who else if (signedIn) "Signed in" else "Not signed in",
                            style = MaterialTheme.typography.labelSmall,
                            color = Muted,
                        )
                    }
                },
                actions = {
                    if (!signedIn) {
                        TextButton(onClick = onSignIn) { Text("Sign in", color = Accent) }
                    }
                    IconButton(onClick = { vm.newChat(); draft = "" }) {
                        Icon(Icons.Filled.Add, contentDescription = "New chat", tint = Ink)
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (vm.turns.isEmpty()) {
                    item { EmptyState(onPick = { q -> vm.send(q) }) }
                }
                items(vm.turns) { turn ->
                    TurnView(turn, onOpenMachine = onOpenMachine, onOpenWeb = onOpenWeb, onOpenFile = onOpenFile)
                }
            }
            InputBar(
                draft = draft,
                busy = vm.busy,
                onChange = { draft = it },
                onSend = {
                    val text = draft
                    draft = ""
                    keyboard?.hide()
                    vm.send(text)
                },
            )
        }
    }
}

@Composable
private fun EmptyState(onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp)) {
        Text("Hello", style = MaterialTheme.typography.headlineMedium, color = Ink, fontWeight = FontWeight.SemiBold)
        Text(
            "Ask for an answer, a program, or a file. It runs what it writes and the file comes back here.",
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        listOf(
            "Write a Python script that draws a triangle and saves it as triangle.png",
            "What is 17 * 23? Show the working in code.",
            "Summarise what you can do in five short lines.",
        ).forEach { q ->
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { onPick(q) },
            ) {
                Text(q, style = MaterialTheme.typography.bodyMedium, color = Ink, modifier = Modifier.padding(14.dp))
            }
        }
    }
}

@Composable
private fun TurnView(
    turn: Turn,
    onOpenMachine: (String) -> Unit,
    onOpenWeb: (String) -> Unit,
    onOpenFile: (String, String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(color = AccentSoft, shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)) {
                Text(turn.question, style = MaterialTheme.typography.bodyLarge, color = Ink, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }

        if (turn.running && turn.steps.isNotEmpty()) {
            Column(Modifier.padding(top = 10.dp)) {
                turn.goal?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.padding(bottom = 4.dp)) }
                turn.steps.forEach { s -> StepRow(s) }
            }
        }

        if (turn.answer.isNotEmpty()) {
            Column(Modifier.padding(top = 10.dp)) { AnswerText(turn.answer) }
        }

        turn.code?.let { code ->
            if (turn.answer.isEmpty() || code.isNotEmpty()) {
                CodeBlock(code, "Script" + (turn.lang?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""))
            }
        }
        turn.output?.let { out ->
            if (out.isNotBlank()) CodeBlock(out, "What it printed" + (turn.exit?.let { " · exit $it" } ?: ""))
        }

        if (turn.files.isNotEmpty()) {
            Column(Modifier.padding(top = 10.dp)) {
                turn.files.forEach { f: FileItem ->
                    if (f.image) {
                        RemoteImage(f.url)
                    } else {
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clickable { onOpenFile(f.name, f.url) },
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(f.name, style = MaterialTheme.typography.bodyMedium, color = Ink, modifier = Modifier.weight(1f))
                                Text("Open", style = MaterialTheme.typography.labelMedium, color = Accent)
                            }
                        }
                    }
                }
            }
        }

        turn.vault?.let { v: VaultAsk ->
            Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Sign in to " + v.label.ifEmpty { v.site }, style = MaterialTheme.typography.bodyMedium, color = Ink, fontWeight = FontWeight.Medium)
                    Text(
                        "The page takes it, never this chat. The link it opens stops working in ten minutes.",
                        style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                    )
                    TextButton(onClick = {
                        scope.launch {
                            val body = JSONObject().put("site", v.site).put("label", v.label.ifEmpty { v.site }).put("scope", v.scope)
                            val r = withContext(Dispatchers.IO) { runCatching { Api.post("/safe-ticket", body) }.getOrNull() }
                            val ticket = r?.body?.optString("ticket").orEmpty()
                            if (ticket.isNotEmpty()) onOpenWeb(Api.BASE + "/safe.html?t=" + ticket)
                        }
                    }) { Text("Open the vault page", color = Accent) }
                }
            }
        }

        turn.liveUrl?.let { url ->
            Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Machine screen", style = MaterialTheme.typography.bodyMedium, color = Ink, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onOpenMachine(url) }) { Text("Open", color = Accent) }
                }
            }
        }

        turn.notice?.let { Notice(it) }
        turn.error?.let { Failure(it) }

        if (turn.running) {
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Accent)
                Text(" Working", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }
}

@Composable
private fun StepRow(s: Step) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(6.dp)
                .background(
                    when (s.status) {
                        "done" -> Color(0xFF2E7D32)
                        "failed" -> ErrorRed
                        "running" -> Accent
                        else -> Line
                    },
                    CircleShape,
                ),
        )
        Text(
            s.title,
            style = MaterialTheme.typography.bodySmall,
            color = if (s.status == "queued") Muted else Ink,
            modifier = Modifier.padding(start = 8.dp).weight(1f),
        )
        Text(s.status, style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

@Composable
private fun InputBar(draft: String, busy: Boolean, onChange: (String) -> Unit, onSend: () -> Unit) {
    Surface(color = Color.White, shadowElevation = 8.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = onChange,
                placeholder = { Text("Ask Nufena anything") },
                modifier = Modifier.weight(1f).semantics { contentDescription = "message box" },
                maxLines = 6,
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                enabled = !busy,
            )
            IconButton(
                onClick = onSend,
                enabled = draft.isNotBlank() && !busy,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
            ) {
                Icon(Icons.Filled.Send, contentDescription = "Send", tint = if (draft.isNotBlank() && !busy) Accent else Line)
            }
        }
    }
}
