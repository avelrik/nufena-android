package com.nufena.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nufena.app.Api
import com.nufena.app.ChatViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

enum class Panel { MENU, CHATS, FILES, VAULT, ACCOUNT }

data class ConvRow(val id: String, val title: String, val updated: String)
data class FileRow(val name: String, val bytes: Long)
data class SecretRow(val name: String, val label: String, val scopes: List<String>, val uses: Int, val lastUsed: Boolean)
data class LogRow(val what: String, val at: String, val ok: Boolean)
data class Who(val name: String, val email: String, val owner: Boolean, val founder: Int, val founderLimit: Int, val via: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(title: String, onClose: () -> Unit, content: @Composable (Modifier) -> Unit) {
    Scaffold(
        containerColor = Paper,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                title = { Text(title, color = Ink, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = Ink) }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(20.dp),
        ) { content(Modifier.fillMaxWidth()) }
    }
}

@Composable
fun PanelHost(
    panel: Panel,
    vm: ChatViewModel,
    signedIn: Boolean,
    who: Who?,
    onClose: () -> Unit,
    onGo: (Panel) -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onOpenMachine: (String) -> Unit,
    onOpenWeb: (String) -> Unit,
) {
    when (panel) {
        Panel.MENU -> MenuPanel(signedIn, who, onClose, onGo, onSignIn, onSignOut, onOpenMachine)
        Panel.CHATS -> ChatsPanel(vm, onClose, onGo)
        Panel.FILES -> FilesPanel(onClose)
        Panel.VAULT -> VaultPanel(onClose)
        Panel.ACCOUNT -> AccountPanel(who, signedIn, onClose, onGo, onSignIn, onSignOut, onOpenMachine, onOpenWeb)
    }
}

@Composable
private fun MenuRow(title: String, sub: String, onClick: () -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Ink)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun MenuPanel(
    signedIn: Boolean,
    who: Who?,
    onClose: () -> Unit,
    onGo: (Panel) -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onOpenMachine: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    Sheet("Nufena", onClose) {
        MenuRow("Chats", "Every saved conversation, with the files its runs left behind") { onGo(Panel.CHATS) }
        MenuRow("Files", "What your runs wrote, kept for next time") { onGo(Panel.FILES) }
        MenuRow("Vault", "Keys stored on the server, never shown back") { onGo(Panel.VAULT) }
        MenuRow("Account", if (signedIn) (who?.email ?: "Signed in") else "Not signed in") { onGo(Panel.ACCOUNT) }
        if (!signedIn) {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onSignIn,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
            ) { Text("Sign in") }
        }
        if (who?.owner == true) {
            Spacer(Modifier.height(8.dp))
            MenuRow("Machine screen", "The owner's live view of the computer") {
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { Api.post("/api/machine/viewlink", JSONObject()) }.getOrNull() }
                    val url = r?.body?.optString("url").orEmpty()
                    if (url.isEmpty()) msg = "The link was refused, so nothing opened."
                    else onOpenMachine(if (url.startsWith("http")) url else Api.BASE + url)
                }
            }
            if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        if (signedIn) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { onSignOut(); onClose() }) { Text("Sign out", color = Muted) }
        }
    }
}

@Composable
private fun ChatsPanel(vm: ChatViewModel, onClose: () -> Unit, onGo: (Panel) -> Unit) {
    var rows by remember { mutableStateOf<List<ConvRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(reload) {
        loading = true
        val r = withContext(Dispatchers.IO) { runCatching { Api.get("/conversations") }.getOrNull() }
        loading = false
        locked = r?.status == 401
        val arr = r?.body?.optJSONArray("conversations")
        val list = ArrayList<ConvRow>()
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(ConvRow(o.optString("id"), o.optString("title"), o.optString("updated")))
        }
        rows = list
    }

    Sheet("Chats", onClose) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Accent)
        } else if (locked) {
            Text("Sign in and your chats show up here.", color = Muted, style = MaterialTheme.typography.bodyMedium)
        } else if (rows.isEmpty()) {
            Text("Nothing saved yet. The first thing you send is saved here.", color = Muted, style = MaterialTheme.typography.bodyMedium)
        } else {
            rows.forEach { c ->
                Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable {
                            vm.open(c.id) { onClose() }
                        }) {
                            Text(c.title.ifEmpty { "Untitled" }, style = MaterialTheme.typography.bodyLarge, color = Ink)
                            Text(c.updated, style = MaterialTheme.typography.labelSmall, color = Muted)
                        }
                        TextButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching { Api.delete("/conversation?id=" + URLEncoder.encode(c.id, "UTF-8")) }
                                }
                                if (c.id == vm.conversation) vm.newChat()
                                reload++
                            }
                        }) { Text("Delete", color = Muted) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilesPanel(onClose: () -> Unit) {
    var rows by remember { mutableStateOf<List<FileRow>>(emptyList()) }
    var locked by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(reload) {
        val r = withContext(Dispatchers.IO) { runCatching { Api.get("/files") }.getOrNull() }
        locked = r?.status == 401
        val arr = r?.body?.optJSONArray("files")
        val list = ArrayList<FileRow>()
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(FileRow(o.optString("name"), o.optLong("bytes")))
        }
        rows = list
    }

    Sheet("Files", onClose) {
        Text(
            "Your files stay here for next time. The machine does not: every run gets a new one.",
            style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(bottom = 14.dp),
        )
        if (locked) Text("Sign in first, and then your files show up here.", color = Muted)
        else if (rows.isEmpty()) Text("Nothing saved yet.", color = Muted)
        else rows.forEach { f ->
            Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.name, style = MaterialTheme.typography.bodyMedium, color = Ink, modifier = Modifier.weight(1f))
                    Text("${f.bytes} bytes", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(end = 8.dp))
                    TextButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                runCatching { Api.delete("/files?name=" + URLEncoder.encode(f.name, "UTF-8")) }
                            }
                            reload++
                        }
                    }) { Text("Delete", color = Muted) }
                }
            }
        }
    }
}

@Composable
private fun VaultPanel(onClose: () -> Unit) {
    var secrets by remember { mutableStateOf<List<SecretRow>>(emptyList()) }
    var log by remember { mutableStateOf<List<LogRow>>(emptyList()) }
    var label by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var reload by remember { mutableStateOf(0) }
    val scopeCtx = rememberCoroutineScope()

    LaunchedEffect(reload) {
        val r = withContext(Dispatchers.IO) { runCatching { Api.get("/safe") }.getOrNull() }
        val sarr = r?.body?.optJSONArray("secrets")
        val list = ArrayList<SecretRow>()
        if (sarr != null) for (i in 0 until sarr.length()) {
            val o = sarr.optJSONObject(i) ?: continue
            val sc = ArrayList<String>()
            o.optJSONArray("scopes")?.let { a -> for (j in 0 until a.length()) sc.add(a.optString(j)) }
            list.add(SecretRow(o.optString("name"), o.optString("label"), sc, o.optInt("uses"), o.has("lastUsed") && !o.isNull("lastUsed")))
        }
        secrets = list
        val larr = r?.body?.optJSONArray("log")
        val logs = ArrayList<LogRow>()
        if (larr != null) for (i in 0 until larr.length()) {
            val o = larr.optJSONObject(i) ?: continue
            logs.add(LogRow(o.optString("what"), o.optString("at"), o.optBoolean("ok")))
        }
        log = logs
    }

    Sheet("Vault", onClose) {
        Text(
            "Anything you add here is stored on the server, is never shown to you again, and is used only for what you allow.",
            style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(bottom = 14.dp),
        )
        OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("The account, e.g. Gmail") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = value, onValueChange = { value = it }, label = { Text("The key or password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Text("Allow it to:", style = MaterialTheme.typography.labelMedium, color = Muted)
        val scopes = listOf("" to "Not yet", "gmail:send" to "send mail", "gmail:read" to "read mail", "github:read" to "read repos", "github:write" to "write repos", "api:call" to "call a service")
        scopes.forEach { (k, v) ->
            val on = scope == k
            Surface(
                color = if (on) AccentSoft else Color.White,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.padding(top = 6.dp, end = 6.dp).clickable { scope = k },
            ) { Text(v, style = MaterialTheme.typography.labelMedium, color = if (on) Accent else Muted, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                scopeCtx.launch {
                    note = "Saving…"
                    val slug = label.lowercase().replace(Regex("[^a-z0-9._-]"), "").take(40).ifEmpty { "key" }
                    val body = JSONObject().put("name", slug).put("label", label).put("value", value)
                    val r = withContext(Dispatchers.IO) { runCatching { Api.post("/safe", body) }.getOrNull() }
                    val name = r?.body?.optJSONObject("secret")?.optString("name").orEmpty()
                    if (r != null && r.ok && name.isNotEmpty()) {
                        if (scope.isNotEmpty()) {
                            withContext(Dispatchers.IO) {
                                runCatching { Api.post("/safe-approve", JSONObject().put("name", name).put("scope", scope)) }
                            }
                        }
                        label = ""; value = ""; scope = ""; note = "Saved."; reload++
                    } else {
                        note = if (r != null) Api.errorText(r) else "That did not reach the server."
                    }
                }
            },
            enabled = label.isNotBlank() && value.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
        ) { Text("Save it") }
        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 8.dp))

        Spacer(Modifier.height(20.dp))
        HorizontalDivider(color = Line)
        Spacer(Modifier.height(12.dp))
        if (secrets.isEmpty()) Text("Nothing saved yet.", color = Muted, style = MaterialTheme.typography.bodySmall)
        secrets.forEach { s ->
            Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.label.ifEmpty { "Saved key" }, style = MaterialTheme.typography.bodyMedium, color = Ink)
                        Text(
                            if (s.scopes.isEmpty()) "Allowed nothing yet" else s.scopes.joinToString(", ") + " · " + s.uses + " uses",
                            style = MaterialTheme.typography.labelSmall, color = Muted,
                        )
                    }
                    TextButton(onClick = {
                        scopeCtx.launch {
                            withContext(Dispatchers.IO) { runCatching { Api.delete("/safe?name=" + URLEncoder.encode(s.name, "UTF-8")) } }
                            reload++
                        }
                    }) { Text("Delete", color = Muted) }
                }
            }
        }
        if (log.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Every use", style = MaterialTheme.typography.labelMedium, color = Muted)
            log.forEach { l ->
                Text(
                    (l.what.take(40)) + " · " + l.at.take(19) + " · " + (if (l.ok) "worked" else "failed"),
                    style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun AccountPanel(
    who: Who?,
    signedIn: Boolean,
    onClose: () -> Unit,
    onGo: (Panel) -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onOpenMachine: (String) -> Unit,
    onOpenWeb: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    Sheet("Account", onClose) {
        if (!signedIn) {
            Text("You are using Nufena without an account. One message is allowed, then it asks you to sign in.", color = Muted)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onSignIn, shape = RoundedCornerShape(12.dp)) { Text("Sign in") }
        } else {
            Text(who?.name?.ifEmpty { null } ?: "Signed in", style = MaterialTheme.typography.titleMedium, color = Ink)
            if (!who?.email.isNullOrEmpty()) Text(who?.email ?: "", style = MaterialTheme.typography.bodyMedium, color = Muted)
            if (who?.via == "google") Text("Signed in with Google.", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(top = 6.dp))
            if ((who?.founder ?: 0) > 0) {
                Text(
                    "Founder number " + who?.founder + " of " + who?.founderLimit + ".",
                    style = MaterialTheme.typography.bodySmall, color = Accent, modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            MenuRow("Chats", "") { onGo(Panel.CHATS) }
            MenuRow("Files", "") { onGo(Panel.FILES) }
            MenuRow("Vault", "") { onGo(Panel.VAULT) }
            if (who?.owner == true) {
                MenuRow("Open the machine screen", "Owner only. The link lives ten minutes.") {
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { Api.post("/api/machine/viewlink", JSONObject()) }.getOrNull() }
                        val url = r?.body?.optString("url").orEmpty()
                        if (url.isEmpty()) msg = "The link was refused, so nothing opened."
                        else onOpenMachine(if (url.startsWith("http")) url else Api.BASE + url)
                    }
                }
                if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = { onSignOut(); onClose() }) { Text("Sign out", color = Muted) }
        }
    }
}
