package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.net.Uri
import coil.compose.AsyncImage

/** True on the Z Fold's big inner screen (or landscape), false on the narrow cover screen. */
val LocalWide = compositionLocalOf { false }

/** The app's dark look (deep navy background, blue accent), used on every screen. */
object Palette {
    val Bg = Color(0xFF0B0E14)
    val Surface = Color(0xFF11151D)
    val Card = Color(0xFF181D28)
    val CardHi = Color(0xFF212838)
    val Border = Color(0x1AFFFFFF)
    val Primary = Color(0xFF2563EB)
    val Accent = Color(0xFF60A5FA)
    val Green = Color(0xFF34D399)
    val GreenBg = Color(0xFF0E2A21)
    val Amber = Color(0xFFF5B547)
    val AmberBg = Color(0xFF2B2213)
    val Folder = Color(0xFFFBBF24)
    val Text = Color(0xFFF3F4F6)
    val TextDim = Color(0xFF9CA3AF)
    val Red = Color(0xFFF87171)
}

@Composable
fun PhotoBackupTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Palette.Primary, onPrimary = Color.White,
        primaryContainer = Color(0xFF1E3A8A), onPrimaryContainer = Color.White,
        secondary = Palette.Accent, onSecondary = Color.Black,
        secondaryContainer = Palette.CardHi, onSecondaryContainer = Palette.Text,
        tertiary = Palette.Green,
        background = Palette.Bg, onBackground = Palette.Text,
        surface = Palette.Surface, onSurface = Palette.Text,
        surfaceVariant = Palette.Card, onSurfaceVariant = Palette.TextDim,
        surfaceContainerLowest = Palette.Bg, surfaceContainerLow = Palette.Surface,
        surfaceContainer = Palette.Card, surfaceContainerHigh = Palette.Card, surfaceContainerHighest = Palette.CardHi,
        outline = Palette.Border, outlineVariant = Palette.Border,
        error = Palette.Red,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            Column {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(
                    subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        },
        actions = actions,
    )
}

/** Square photo tile used in every grid. Loads a small thumbnail only. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoTile(
    uri: Uri,
    selected: Boolean? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (selected == true) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        AsyncImage(
            model = Thumb(uri),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().then(if (selected == true) Modifier.padding(6.dp).clip(RoundedCornerShape(6.dp)) else Modifier),
        )
        if (selected != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color(0x66000000))
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** The phone's own name as set in Settings (e.g. "Galaxy Z Fold7"), for headings like the design. */
@androidx.compose.runtime.Composable
fun deviceName(): String {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember {
        runCatching { android.provider.Settings.Global.getString(ctx.contentResolver, android.provider.Settings.Global.DEVICE_NAME) }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: "Samsung Galaxy"
    }
}
