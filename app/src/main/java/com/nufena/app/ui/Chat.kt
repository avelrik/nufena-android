package com.nufena.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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

private data class PendingFile(val uri: Uri, val name: String)

@Composable
fun ChatScreen(
    vm: ChatViewModel,
    signedIn: Boolean,
    signInNotice: String,
    who: String,
    onSignIn: () -> Unit,
    onOpenPanel: (Panel) -> Unit,
    onOpenMachine: (String) -> Unit,
    onOpenWeb: (String) -> Unit,
    onOpenFile: (String, String) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<PendingFile?>(null) }
    var attachmentMessage by remember { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val name = runCatching {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }.getOrNull().orEmpty().ifBlank { "Attachment" }
            selected = PendingFile(uri, name)
            attachmentMessage = ""
        }
    }
    val newChat: () -> Unit = {
        if (!uploading) {
            vm.stop()
            vm.newChat()
            draft = ""
            selected = null
            attachmentMessage = ""
        }
    }
    LaunchedEffect(signedIn) { if (!signedIn) selected = null }
    LaunchedEffect(vm.turns.size) {
        if (vm.turns.isNotEmpty()) listState.scrollToItem(vm.turns.lastIndex)
    }
    LaunchedEffect(vm.needsSignIn) {
        if (vm.needsSignIn) {
            vm.needsSignIn = false
            onSignIn()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Paper)) {
        val compact = maxWidth <= 720.dp
        val heroTop = maxHeight * if (compact) .18f else .22f
        Row(Modifier.fillMaxSize()) {
            if (!compact) {
                Column(Modifier.width(72.dp).fillMaxHeight().background(Rail).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                        SiteNavigation.forEach { entry -> IconAction(entry.label, entry.icon) { entry.panel?.let(onOpenPanel) ?: newChat() } }
                    }
                    IconButton(onClick = { onOpenPanel(Panel.ACCOUNT) }, Modifier.semantics { contentDescription = "Account" }) { AccountBadge(who, signedIn) }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().imePadding()) {
                ChatHeader(who, signedIn, compact, newChat) { onOpenPanel(Panel.MENU) }
                if (!signedIn && signInNotice.isNotBlank()) {
                    Text(signInNotice, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.bodyMedium)
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).widthIn(max = 800.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
                    contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    if (vm.turns.isEmpty()) item {
                        EmptyState(heroTop, signedIn, onSignIn) { q -> draft = q }
                    }
                    items(vm.turns) { turn -> TurnView(turn, onOpenMachine, onOpenWeb, onOpenFile) }
                }
                Composer(
                    draft, vm.busy || uploading, selected?.name, attachmentMessage,
                    Modifier.widthIn(max = 800.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
                    onChange = { draft = it },
                    onAttach = { if (signedIn) picker.launch("*/*") else onSignIn() },
                    onRemove = { selected = null; attachmentMessage = "" },
                    onHelp = { onOpenPanel(Panel.SETTINGS) },
                    onSend = {
                        val text = draft.trim()
                        val file = selected
                        if (text.isNotEmpty() && !vm.busy && !uploading) {
                            keyboard?.hide()
                            if (file == null) {
                                draft = ""
                                vm.send(text)
                            } else {
                                val tokenAtSelection = Store.token
                                uploading = true
                                attachmentMessage = "Sending the attachment…"
                                scope.launch {
                                    try {
                                        val id = withContext(Dispatchers.IO) { uploadSelected(ctx, file, tokenAtSelection) }
                                        if (tokenAtSelection == Store.token) {
                                            draft = ""
                                            selected = null
                                            attachmentMessage = ""
                                            vm.send(text, id)
                                        } else attachmentMessage = "The account changed. Your question was not sent."
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        attachmentMessage = "The attachment could not be sent. Your question was not sent."
                                    } finally { uploading = false }
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

private val sitePrompts = listOf(
    "Draw a picture" to "Draw a sailboat on the Nile at sunset, then tell me what you drew.",
    "Run a program" to "Write a Python script that prints the first 10 primes after 1000, then check the list with a second script.",
    "Work out a date" to "What weekday was 2031-03-14? Prove it with code, then tell me in one line.",
    "Make me a file" to "Write the first 20 Fibonacci numbers to a file, then read the file back and print only the even ones.",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyState(top: androidx.compose.ui.unit.Dp, signedIn: Boolean, onSignIn: () -> Unit, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = top, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Hello", color = Ink, fontSize = 28.sp, lineHeight = 36.sp, modifier = Modifier.padding(bottom = 24.dp))
        Text("Ask anything: work out numbers, draw a picture, or put a file together. Free.", color = Muted, fontSize = 15.sp,
            lineHeight = 21.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            sitePrompts.forEach { (label, q) ->
                OutlinedButton(onClick = { onPick(q) }, contentPadding = PaddingValues(horizontal = 13.dp, vertical = 4.dp), border = BorderStroke(1.dp, ChipLine)) {
                    Text(label, color = SecondaryInk, fontSize = 13.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp)
                }
            }
        }
        if (!signedIn) {
            OutlinedButton(onClick = onSignIn, modifier = Modifier.padding(top = 12.dp), border = BorderStroke(1.dp, ChipLine)) {
                Text("Sign in to keep this chat", color = Ink, fontWeight = FontWeight.SemiBold)
            }
            Text("Sign in and your chats and files stay with you. Without an account you get one message, and it is not saved.",
                color = FootInk, fontSize = 12.sp, textAlign = TextAlign.Center)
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
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(color = Rail, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(.88f)) {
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
            Column(Modifier.padding(top = 10.dp)) {
                SelectionContainer { AnswerText(turn.answer) }
                TextButton(onClick = {
                    val clipboard = ctx.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText("Nufena answer", turn.answer))
                    if (Build.VERSION.SDK_INT < 33) Toast.makeText(ctx, "Answer copied", Toast.LENGTH_SHORT).show()
                }) { Text("Copy", color = FootInk) }
            }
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
private fun Composer(
    draft: String,
    busy: Boolean,
    selectedName: String?,
    attachmentMessage: String,
    modifier: Modifier,
    onChange: (String) -> Unit,
    onAttach: () -> Unit,
    onRemove: () -> Unit,
    onHelp: () -> Unit,
    onSend: () -> Unit,
) {
    val canSend = draft.isNotBlank() && !busy
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        selectedName?.let {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(it, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = SecondaryInk)
                TextButton(onClick = onRemove, enabled = !busy) { Text("Remove") }
            }
        }
        if (attachmentMessage.isNotEmpty()) Text(attachmentMessage, fontSize = 12.sp, color = FootInk)
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), color = colors.surface,
            shadowElevation = if (focused) 3.dp else 1.dp,
            border = BorderStroke(1.dp, if (focused) colors.outline else colors.outlineVariant)) {
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onAttach, enabled = !busy, modifier = Modifier.semantics { contentDescription = "Send a file" }) { SiteGlyph(SiteIcon.ATTACH, FootInk) }
                BasicTextField(
                    draft, onChange,
                    modifier = Modifier.weight(1f).padding(vertical = 10.dp).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Message box" },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink, fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
                    cursorBrush = SolidColor(colors.primary), enabled = !busy, maxLines = 6,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                    decorationBox = { input ->
                        Box {
                            if (draft.isEmpty()) Text("Draw a fox in the snow, or work out what weekday 14 March 2031 is", color = FootInk,
                                fontSize = 15.sp, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            input()
                        }
                    },
                )
                IconButton(onClick = onSend, enabled = canSend, modifier = Modifier.semantics { contentDescription = "Send" }) {
                    Box(Modifier.size(36.dp).background(if (busy) colors.primary.copy(alpha = .4f) else colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                        SiteGlyph(SiteIcon.SEND, colors.onPrimary)
                    }
                }
            }
        }
        Text("Ask in any language. The answer comes in the language you ask in.", color = FootInk, fontSize = 13.sp, lineHeight = 16.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 3.dp))
        Text("Programs run in a sandbox on our own machine, so do not paste passwords or private files into one.", color = FootInk, fontSize = 11.sp, lineHeight = 14.sp, textAlign = TextAlign.Center)
        Text("Answers come from partner models while Cebalrai is being built", color = FootInk, fontSize = 11.sp, lineHeight = 14.sp, textAlign = TextAlign.Center)
        val ctx = LocalContext.current
        val version = remember(ctx) { appVersionLabel(ctx) }
        if (version.isNotEmpty()) Text(version, color = FootInk, fontSize = 10.sp, lineHeight = 14.sp)
        Box(Modifier.size(48.dp, 36.dp).clickable(onClick = onHelp).semantics { contentDescription = "What it costs" }, contentAlignment = Alignment.Center) {
            Surface(Modifier.size(20.dp), shape = CircleShape, color = Paper, border = BorderStroke(1.dp, ChipLine)) {
                Box(contentAlignment = Alignment.Center) { Text("?", fontSize = 12.sp, color = FootInk) }
            }
        }
    }
}

private fun uploadSelected(ctx: Context, file: PendingFile, expectedToken: String): String {
    val max = 4 * 1024 * 1024
    val bytes = ctx.contentResolver.openInputStream(file.uri)?.use { stream ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = stream.read(buf)
            if (n == -1) break
            require(out.size() + n <= max)
            out.write(buf, 0, n)
        }
        out.toByteArray()
    } ?: error("File is not readable")
    val mime = ctx.contentResolver.getType(file.uri).orEmpty()
    check(expectedToken.isNotEmpty() && expectedToken == Store.token)
    val reply = Api.post("/attach", JSONObject().put("name", file.name).put("mime", mime)
        .put("b64", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)))
    val id = reply.body?.optString("id").orEmpty()
    check(reply.ok && id.isNotEmpty())
    return id
}

@Suppress("DEPRECATION")
internal fun appVersionLabel(context: Context): String = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    "Nufena ${info.versionName} ($code)"
}.getOrDefault("")
