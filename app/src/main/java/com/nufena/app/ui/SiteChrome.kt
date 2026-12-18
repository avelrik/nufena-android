package com.nufena.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nufena.app.R

internal val Rail = Color(0xFFF0F4F9)
internal val SecondaryInk = Color(0xFF444746)
internal val ChipLine = Color(0xFFDADCE0)
internal val FootInk = Color(0xFF5F6368)

@Composable
internal fun Wordmark() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Image(painterResource(R.drawable.nufena_mark), null, Modifier.size(30.dp))
        Text("Nufena", color = SecondaryInk, fontSize = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = .1.sp, maxLines = 1)
    }
}

// Native drawing of the site's own 24-unit, rounded-stroke line icons.
internal enum class SiteIcon(val data: String) {
    PLUS("M12 5v14M5 12h14"),
    CHATS("M4 5h16v11H9l-5 4z"),
    FILES("M4 7h6l2 2h8v10H4z"),
    VAULT("M7 10h10a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z M8.5 10V7.5a3.5 3.5 0 0 1 7 0V10"),
    DOWNLOAD("M12 4v11M7.5 11l4.5 4.5 4.5-4.5M5 20h14"),
    SETTINGS("M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0 M12 3v3M12 18v3M3 12h3M18 12h3"),
    KEYS("M12.2 12a4.2 4.2 0 1 1-8.4 0a4.2 4.2 0 1 1 8.4 0 M12.2 12H21m-3 0v3.4M15.6 12v2.4"),
    UNLIMITED("M8.4 15.6C6 15.6 4 12 4 12s2-3.6 4.4-3.6c3.4 0 6.8 7.2 10.2 7.2C20 15.6 22 14 22 12s-2-3.6-3.4-3.6c-3.4 0-6.8 7.2-10.2 7.2z"),
    PENCIL("M4 20h4l10-10a2.8 2.8 0 0 0-4-4L4 16v4z"),
    ATTACH("M21 12.5l-8.5 8.5a5 5 0 0 1-7-7l8-8a3.3 3.3 0 0 1 4.7 4.7l-8 8a1.7 1.7 0 0 1-2.4-2.4l7.4-7.4"),
    SEND("M12 19V5M6 11l6-6 6 6"),
}

@Composable
internal fun SiteGlyph(icon: SiteIcon, tint: Color = SecondaryInk) {
    val path = remember(icon) { PathParser().parsePathString(icon.data).toPath() }
    Canvas(Modifier.size(20.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, tint, style = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun IconAction(label: String, icon: SiteIcon, onClick: () -> Unit) {
    IconButton(onClick, modifier = Modifier.semantics { contentDescription = label }) { SiteGlyph(icon) }
}

@Composable
internal fun AccountBadge(who: String, signedIn: Boolean) {
    Box(Modifier.size(30.dp).background(AccentSoft, CircleShape), contentAlignment = Alignment.Center) {
        Text(if (signedIn) who.take(1).uppercase().ifEmpty { "N" } else "?", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

internal data class NavItem(val label: String, val icon: SiteIcon, val panel: Panel?)
internal val SiteNavigation = listOf(
    NavItem("New chat", SiteIcon.PLUS, null),
    NavItem("Chats", SiteIcon.CHATS, Panel.CHATS),
    NavItem("Files", SiteIcon.FILES, Panel.FILES),
    NavItem("Vault", SiteIcon.VAULT, Panel.VAULT),
    NavItem("Download the app", SiteIcon.DOWNLOAD, Panel.DOWNLOAD),
    NavItem("Settings", SiteIcon.SETTINGS, Panel.SETTINGS),
    NavItem("API keys", SiteIcon.KEYS, Panel.KEYS),
    NavItem("Unlimited Use", SiteIcon.UNLIMITED, Panel.UNLIMITED),
)

@Composable
internal fun ChatHeader(who: String, signedIn: Boolean, compact: Boolean, onNew: () -> Unit, onMenu: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Wordmark()
        Spacer(Modifier.weight(1f))
        IconAction("New chat", SiteIcon.PENCIL, onNew)
        if (compact) TextButton(onClick = onMenu, modifier = Modifier.semantics { contentDescription = "Chats, files and settings" }, contentPadding = PaddingValues(horizontal = 6.dp)) {
            AccountBadge(who, signedIn)
            Spacer(Modifier.width(8.dp))
            Text(if (signedIn) who.ifBlank { "Account" } else "Sign in", color = SecondaryInk, fontSize = 13.sp,
                modifier = Modifier.widthIn(max = 100.dp), overflow = TextOverflow.Ellipsis, maxLines = 1)
        }
    }
}
