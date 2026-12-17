package com.nufena.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nufena.app.ui.ChatScreen
import com.nufena.app.ui.MachineScreen
import com.nufena.app.ui.NufenaTheme
import com.nufena.app.ui.Panel
import com.nufena.app.ui.PanelHost
import com.nufena.app.ui.DoorScreen
import com.nufena.app.ui.Who
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        setContent { NufenaTheme { Root() } }
    }
}

@Composable
private fun Root() {
    val vm: ChatViewModel = viewModel()
    val ctx = LocalContext.current
    // A stored token is the whole point of this build: if one is there, the app opens on the chat
    // and never asks again. Only a missing or refused token shows the door.
    var signedIn by remember { mutableStateOf(Store.signedIn()) }
    var gate by remember { mutableStateOf(!Store.signedIn()) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var machine by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<String?>(null) }
    var who by remember { mutableStateOf<Who?>(null) }
    var whoTick by remember { mutableStateOf(0) }
    var doorMessage by remember { mutableStateOf("") }

    val door = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val token = res.data?.getStringExtra("token").orEmpty()
        val err = res.data?.getStringExtra("error").orEmpty()
        if (token.isNotEmpty()) {
            // SignInActivity already stored it; this is the same fact arriving here.
            Store.token = token
            signedIn = true
            gate = false
            doorMessage = ""
            whoTick++
        } else if (err.isNotEmpty()) {
            doorMessage = err
        }
    }
    val openDoor: () -> Unit = { door.launch(Intent(ctx, SignInActivity::class.java)) }

    // A phone with no session opens the door once, on its own, the way the old build opened the
    // browser: the person should not have to hunt for it.
    LaunchedEffect(Unit) { if (!Store.signedIn()) openDoor() }

    LaunchedEffect(signedIn, whoTick) {
        if (!Store.signedIn()) { who = null; return@LaunchedEffect }
        val r = withContext(Dispatchers.IO) { runCatching { Api.get("/whoami") }.getOrNull() }
        if (r != null && r.status == 401) {
            // The server refused the stored token, so it is dead: drop it and ask again.
            Store.signOut()
            signedIn = false
            gate = true
            who = null
            return@LaunchedEffect
        }
        val b = r?.body ?: return@LaunchedEffect
        val acc = b.optJSONObject("account")
        val name = acc?.optString("name").orEmpty()
        val mail = acc?.optString("email").orEmpty()
        if (name.isNotEmpty()) Store.name = name
        if (mail.isNotEmpty()) Store.email = mail
        who = Who(
            name = name.ifEmpty { Store.name },
            email = mail.ifEmpty { Store.email },
            owner = b.optBoolean("owner"),
            founder = b.optInt("founder"),
            founderLimit = b.optInt("founder_limit", 25),
            via = b.optString("header_used"),
        )
    }

    when {
        machine != null -> MachineScreen(machine!!) { machine = null }
        web != null -> {
            val url = web!!
            LaunchedEffect(url) { web = null; ctx.startActivity(Intent(ctx, WebActivity::class.java).putExtra("url", url)) }
        }
        gate && !signedIn -> DoorScreen(
            onOpen = openDoor,
            onSkip = { gate = false },
            message = doorMessage,
        )
        else -> {
            ChatScreen(
                vm = vm,
                signedIn = signedIn,
                who = who?.name?.ifEmpty { null } ?: who?.email.orEmpty(),
                onSignIn = openDoor,
                onOpenPanel = { panel = it },
                onOpenMachine = { machine = it },
                onOpenWeb = { web = it },
                onOpenFile = { name, url ->
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { Toast.makeText(ctx, "No app to open " + name, Toast.LENGTH_SHORT).show() }
                },
            )
            panel?.let { p ->
                PanelHost(
                    panel = p,
                    vm = vm,
                    signedIn = signedIn,
                    who = who,
                    onClose = { panel = null },
                    onGo = { panel = it },
                    onSignIn = { panel = null; openDoor() },
                    onSignOut = {
                        Store.signOut()
                        signedIn = false
                        who = null
                        vm.newChat()
                        gate = true
                        panel = null
                    },
                    onOpenMachine = { panel = null; machine = it },
                    onOpenWeb = { panel = null; web = it },
                )
            }
        }
    }
}
