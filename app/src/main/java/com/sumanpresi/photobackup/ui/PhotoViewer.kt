package com.sumanpresi.photobackup.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.sumanpresi.photobackup.data.GalleryRepository
import com.sumanpresi.photobackup.data.LocalPhoto
import com.sumanpresi.photobackup.data.Verification
import com.sumanpresi.photobackup.util.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private val dayFmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")

private fun takenText(p: LocalPhoto): String =
    if (p.dateTaken <= 0) "Unknown date"
    else java.time.Instant.ofEpochMilli(p.dateTaken).atZone(java.time.ZoneId.systemDefault()).format(dayFmt)

/**
 * Photo as large as useful on screen, decoded at a sensible size to keep scrolling smooth.
 * A video shows Android's large preview frame instead (tap the play button to watch it).
 */
@Composable
private fun bigImage(p: LocalPhoto, px: Int): Any =
    if (p.isVideo) Thumb(p.uri, px)
    // Same robust loader as the grid (several fallbacks), decoding the real photo first.
    else Thumb(p.uri, px, full = true)

/** Big play button over a video's preview; opens the video in the phone's own player. */
@Composable
private fun PlayVideoButton(p: LocalPhoto, modifier: Modifier) {
    val ctx = LocalContext.current
    Box(
        modifier.size(72.dp).clip(CircleShape).background(Color(0x99000000)).clickable {
            runCatching {
                ctx.startActivity(
                    Intent(Intent.ACTION_VIEW).setDataAndType(p.uri, p.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                )
            }
        },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.PlayArrow, "Play video", tint = Color.White, modifier = Modifier.size(48.dp)) }
}

/**
 * Full-screen viewer for photos on the phone: swipe or arrows, pinch / double-tap / +- zoom,
 * slideshow, favourite, details panel, filmstrip, and Edit / Select for Backup / Delete.
 */
@Composable
fun PhotoViewerScreen(vm: AppViewModel, startIndex: Int) {
    val list = vm.viewerList
    if (list.isEmpty()) { LaunchedEffect(Unit) { vm.back() }; return }
    val wide = LocalWide.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, list.lastIndex)) { list.size }
    val page = pager.currentPage.coerceIn(0, list.lastIndex)
    val p = list[page]
    var playing by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var askDelete by remember { mutableStateOf(false) }
    val strip = rememberLazyListState()

    LaunchedEffect(page) {
        scale = 1f; offset = Offset.Zero
        strip.animateScrollToItem((page - 3).coerceAtLeast(0))
    }
    LaunchedEffect(playing, page) {
        if (playing) { delay(3000); pager.animateScrollToPage((page + 1) % list.size) }
    }
    fun go(i: Int) = scope.launch { pager.animateScrollToPage(i.coerceIn(0, list.lastIndex)) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        // ---- top bar
        Row(
            Modifier.fillMaxWidth().background(Palette.Surface).statusBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back") { vm.back() }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(p.name, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${p.relativePath} • ${takenText(p)} • ${page + 1} / ${list.size}",
                    color = Palette.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (wide) {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF15233F)).border(1.dp, Palette.Primary.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .clickable { vm.openPopup(list, page); vm.back() }.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.PictureInPicture, null, tint = Palette.Accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pop-Up View", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                RoundIcon(Icons.Filled.PictureInPicture, "Pop-up view") { vm.openPopup(list, page); vm.back() }
            }
            RoundIcon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause slideshow" else "Play slideshow") { playing = !playing }
            val fav = p.key in vm.favorites
            RoundIcon(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favourite", tint = if (fav) Color(0xFFF472B6) else Palette.Text) { vm.toggleFavorite(p) }
            RoundIcon(Icons.Filled.Info, "Photo details", tint = if (showInfo) Palette.Accent else Palette.Text) { showInfo = !showInfo }
        }

        // ---- photo + details
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                HorizontalPager(
                    state = pager, beyondViewportPageCount = 1, key = { list[it].id },
                    userScrollEnabled = scale <= 1f, modifier = Modifier.fillMaxSize(),
                ) { i ->
                    val here = i == page
                    ZoomImage(
                        list[i],
                        scale = if (here) scale else 1f,
                        offset = if (here) offset else Offset.Zero,
                        onChange = { s, o -> if (here) { scale = s; offset = o } },
                    )
                }
                if (page > 0) SideArrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, Modifier.align(Alignment.CenterStart)) { go(page - 1) }
                if (page < list.lastIndex) SideArrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, Modifier.align(Alignment.CenterEnd)) { go(page + 1) }
                ZoomControls(
                    scale, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                    onMinus = { scale = (scale / 1.5f).coerceAtLeast(1f); if (scale == 1f) offset = Offset.Zero },
                    onPlus = { scale = (scale * 1.5f).coerceAtMost(8f) },
                    onReset = { scale = 1f; offset = Offset.Zero },
                )
                if (showInfo && !wide) {
                    PhotoDetails(
                        vm, p,
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 380.dp).padding(8.dp)
                            .clip(RoundedCornerShape(18.dp)),
                        onClose = { showInfo = false },
                    )
                }
            }
            if (showInfo && wide) PhotoDetails(vm, p, Modifier.width(320.dp).fillMaxHeight(), onClose = { showInfo = false })
        }

        // ---- filmstrip
        LazyRow(
            state = strip,
            modifier = Modifier.fillMaxWidth().background(Palette.Surface),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(list, key = { _, it -> it.id }) { i, item ->
                val cur = i == page
                AsyncImage(Thumb(item.uri, 160), item.name, error = brokenImagePainter(), contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 64.dp, height = 46.dp).clip(RoundedCornerShape(8.dp))
                        .border(if (cur) 2.dp else 0.dp, if (cur) Palette.Primary else Color.Transparent, RoundedCornerShape(8.dp))
                        .alpha(if (cur) 1f else 0.7f)
                        .clickable { go(i) },
                )
            }
        }

        // ---- actions
        Row(
            Modifier.fillMaxWidth().background(Palette.Surface).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            BarAction(Icons.Filled.Tune, "Edit", Palette.Accent) {
                for (intent in vm.editIntents(p)) {
                    try { ctx.startActivity(intent); break } catch (_: Exception) { }
                }
            }
            val sel = p.id in vm.selected
            BarAction(
                if (sel) Icons.Filled.CheckCircle else Icons.Filled.AddCircle,
                if (sel) "Selected for Backup" else "Select for Backup",
                Palette.Green,
            ) { vm.toggle(p.id) }
            BarAction(Icons.Filled.Delete, "Delete", Palette.Red) { askDelete = true }
        }
    }

    if (askDelete) {
        // Re-check on the connected drives right now (size + SHA-256 on drive and phone), instead of
        // trusting what the backup record said earlier. null = still checking, "" = no verified copy.
        var copyOn by remember(p.id) { mutableStateOf<String?>(null) }
        LaunchedEffect(p.id) { copyOn = vm.verifiedCopyOn(p) ?: "" }
        AlertDialog(
            onDismissRequest = { askDelete = false },
            icon = { Icon(Icons.Filled.Delete, null, tint = Palette.Red) },
            title = { Text("Move to Trash?") },
            text = {
                Text(
                    when {
                        copyOn == null -> "Checking the backup drive for an identical copy…\n\n"
                        copyOn!!.isNotEmpty() -> "Checked just now: $copyOn has an identical copy of this photo (same SHA-256 fingerprint).\n\n"
                        else -> "No connected drive has a verified copy of this photo right now. It is NOT backed up.\n\n"
                    } + "It goes to the phone's Trash, where Samsung Gallery keeps it for 30 days. Android will ask you to confirm.",
                )
            },
            confirmButton = {
                Button(
                    onClick = { askDelete = false; vm.trashOne(p) },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Red, contentColor = Color.Black),
                ) { Text("Move to Trash") }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Keep") } },
        )
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, desc: String, tint: Color = Palette.Text, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SideArrow(icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.padding(10.dp).size(44.dp).clip(CircleShape).background(Color(0x99202020)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
}

@Composable
private fun ZoomControls(scale: Float, modifier: Modifier, onMinus: () -> Unit, onPlus: () -> Unit, onReset: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color(0xCC111111)).border(1.dp, Palette.Border, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIcon(Icons.Filled.Remove, "Zoom out", onClick = onMinus)
        Text("${(scale * 100).roundToInt()}%", color = Palette.Text, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.width(52.dp), maxLines = 1)
        RoundIcon(Icons.Filled.Add, "Zoom in", onClick = onPlus)
        Text("Reset", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onReset).padding(horizontal = 10.dp, vertical = 8.dp))
    }
}

@Composable
private fun BarAction(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Pinch, drag when zoomed, double-tap to zoom; the scale is also driven by the +/- buttons. */
@Composable
private fun ZoomImage(p: LocalPhoto, scale: Float, offset: Offset, onChange: (Float, Offset) -> Unit) {
    val s by rememberUpdatedState(scale)
    val o by rememberUpdatedState(offset)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        var failed by remember(p.id) { mutableStateOf<String?>(null) }
        if (failed != null) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.BrokenImage, null, tint = Palette.TextDim, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(8.dp))
                Text("This picture could not be shown.", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                Text(failed ?: "", color = Palette.TextDim, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        AsyncImage(
            model = bigImage(p, 2560),
            contentDescription = p.name,
            onError = { failed = ImageLoadErrors.last ?: it.result.throwable.message ?: "Unknown error" },
            onSuccess = { failed = null },
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(p.id) {
                    detectTapGestures(onDoubleTap = { if (s > 1f) onChange(1f, Offset.Zero) else onChange(2.5f, Offset.Zero) })
                }
                .pointerInput(p.id) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size > 1 || s > 1f) {
                                val ns = (s * event.calculateZoom()).coerceIn(1f, 8f)
                                val no = if (ns > 1f) {
                                    val maxX = size.width * (ns - 1) / 2
                                    val maxY = size.height * (ns - 1) / 2
                                    val t = o + event.calculatePan()
                                    Offset(t.x.coerceIn(-maxX, maxX), t.y.coerceIn(-maxY, maxY))
                                } else Offset.Zero
                                onChange(ns, no)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
        )
        if (p.isVideo) PlayVideoButton(p, Modifier)
    }
}

private data class Exif(
    val pixels: String?,
    val camera: String?,
    val lens: String?,
    val latLong: DoubleArray?,
    val altitude: Double?,
)

/** Details: path, date, size and resolution, camera, GPS, SHA-256 and backup status. */
@Composable
private fun PhotoDetails(vm: AppViewModel, p: LocalPhoto, modifier: Modifier, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val exif by produceState<Exif?>(null, p.id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ctx.contentResolver.openInputStream(GalleryRepository.originalUri(ctx, p.id, p.mime))?.use { st ->
                    val e = ExifInterface(st)
                    var w = e.getAttributeInt(ExifInterface.TAG_PIXEL_X_DIMENSION, e.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0))
                    var h = e.getAttributeInt(ExifInterface.TAG_PIXEL_Y_DIMENSION, e.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0))
                    if (w <= 0 || h <= 0) {
                        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        ctx.contentResolver.openInputStream(p.uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
                        w = o.outWidth; h = o.outHeight
                    }
                    val f = e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
                    val fl = e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                    val iso = e.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0)
                    Exif(
                        pixels = if (w > 0 && h > 0) "$w × $h" + String.format(Locale.US, " (%.1f MP)", w * h / 1e6) else null,
                        camera = listOfNotNull(e.getAttribute(ExifInterface.TAG_MAKE), e.getAttribute(ExifInterface.TAG_MODEL)).joinToString(" ").ifBlank { null },
                        lens = listOfNotNull(
                            if (f > 0) String.format(Locale.US, "f/%.1f", f) else null,
                            if (fl > 0) String.format(Locale.US, "%.1f mm", fl) else null,
                            if (iso > 0) "ISO $iso" else null,
                        ).joinToString(" • ").ifBlank { null },
                        latLong = e.latLong,
                        altitude = e.getAltitude(Double.NaN).takeIf { !it.isNaN() },
                    )
                }
            }.getOrNull()
        }
    }
    var sha by remember(p.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(p.id) {
        sha = withContext(Dispatchers.IO) {
            runCatching {
                ctx.contentResolver.openInputStream(GalleryRepository.originalUri(ctx, p.id, p.mime))?.use { Verification.sha256(it) {} }
            }.getOrNull() ?: "Could not read"
        }
    }

    Column(modifier.background(Palette.Card).border(1.dp, Palette.Border).verticalScroll(rememberScrollState()).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Photo Details", Modifier.weight(1f), color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            RoundIcon(Icons.Filled.Close, "Close", tint = Palette.TextDim, onClick = onClose)
        }
        Detail("File name", p.name)
        Detail("Gallery library", "/storage/emulated/0/${p.relativePath}", mono = true, color = Palette.Accent)
        Detail("Date taken", takenText(p))
        Detail("File size", formatBytes(p.size) + (exif?.pixels?.let { " • $it" } ?: ""))
        exif?.camera?.let { Detail("Device camera", it + (exif?.lens?.let { l -> " • $l" } ?: "")) }
        exif?.latLong?.let { ll ->
            val text = String.format(Locale.US, "%.6f, %.6f", ll[0], ll[1]) + (exif?.altitude?.let { a -> String.format(Locale.US, " • %.0f m", a) } ?: "")
            Detail("GPS location", text, mono = true)
            Text(
                "Open in Maps", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f", ll[0], ll[1], ll[0], ll[1]))))
                    }
                }.padding(vertical = 4.dp),
            )
        }
        Detail("SHA-256 fingerprint", sha ?: "Calculating…", mono = true, small = true)
        val (status, color) = when {
            p.key in vm.backedUpKeys -> "Backed up on the connected drive" to Palette.Green
            vm.drives.isEmpty() -> "Connect a drive to check" to Palette.TextDim
            else -> "Not backed up yet" to Palette.Amber
        }
        Detail("External backup status", status, color = color, bold = true)
        Detail("Favourite", if (p.key in vm.favorites) "Yes" else "No")
    }
}

@Composable
private fun Detail(label: String, value: String, mono: Boolean = false, small: Boolean = false, color: Color = Palette.Text, bold: Boolean = false) {
    Column(Modifier.padding(top = 12.dp)) {
        Text(label, color = Palette.TextDim, fontSize = 12.sp)
        Text(
            value, color = color, fontSize = if (small) 11.sp else 14.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

/**
 * Floating pop-up viewer that stays above the gallery: drag it by its title bar, step through
 * photos, zoom 1x/2x/3x, favourite, see-through slider, enlarge, open full screen, close.
 */
@Composable
fun FloatingViewer(vm: AppViewModel) {
    val list = vm.popupList
    val i = vm.popupIndex
    if (i !in list.indices) return
    val p = list[i]
    val density = LocalDensity.current
    var pos by remember { mutableStateOf<IntOffset?>(null) }
    var big by remember { mutableStateOf(false) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(i) { zoom = 1f }
    val shape = RoundedCornerShape(16.dp)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = (if (big) 520.dp else 330.dp).coerceAtMost(maxWidth - 16.dp)
        val wPx = with(density) { w.toPx() }
        val maxX = with(density) { maxWidth.toPx() } - wPx
        val maxY = with(density) { maxHeight.toPx() } - with(density) { 120.dp.toPx() }
        val at = pos ?: IntOffset(with(density) { 16.dp.roundToPx() }, (maxY * 0.45f).roundToInt())
        Column(
            Modifier.offset { at }.width(w).alpha(opacity).shadow(18.dp, shape).clip(shape)
                .background(Palette.Card).border(1.dp, Palette.Primary.copy(alpha = 0.4f), shape),
        ) {
            // title bar: drag handle
            Row(
                Modifier.fillMaxWidth().background(Palette.Surface)
                    .pointerInput(maxX, maxY) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            val cur = pos ?: at
                            pos = IntOffset(
                                (cur.x + drag.x).roundToInt().coerceIn(0, maxX.roundToInt().coerceAtLeast(0)),
                                (cur.y + drag.y).roundToInt().coerceIn(0, maxY.roundToInt().coerceAtLeast(0)),
                            )
                        }
                    }
                    .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.DragIndicator, "Drag", tint = Palette.TextDim, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    "${p.name} (${i + 1}/${list.size})", Modifier.weight(1f), color = Palette.Text,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                RoundIcon(Icons.Filled.OpenInFull, if (big) "Smaller" else "Larger") { big = !big }
                RoundIcon(Icons.Filled.Fullscreen, "Full screen") { vm.closePopup(); vm.openPhoto(list, i) }
                RoundIcon(Icons.Filled.Close, "Close") { vm.closePopup() }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(Color.Black).clip(RoundedCornerShape(0.dp))) {
                AsyncImage(
                    bigImage(p, 1280), p.name, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom },
                )
                if (p.isVideo) PlayVideoButton(p, Modifier.align(Alignment.Center))
                if (i > 0) SmallArrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, Modifier.align(Alignment.CenterStart)) { vm.popupIndex = i - 1 }
                if (i < list.lastIndex) SmallArrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, Modifier.align(Alignment.CenterEnd)) { vm.popupIndex = i + 1 }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${zoom.roundToInt()}x", color = Palette.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.CardHi)
                        .clickable { zoom = if (zoom >= 3f) 1f else zoom + 1f }.padding(horizontal = 10.dp, vertical = 6.dp),
                )
                val fav = p.key in vm.favorites
                RoundIcon(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favourite", tint = if (fav) Color(0xFFF472B6) else Palette.Text) { vm.toggleFavorite(p) }
                Spacer(Modifier.weight(1f))
                Text("Opacity", color = Palette.TextDim, fontSize = 12.sp)
                Slider(
                    value = opacity, onValueChange = { opacity = it }, valueRange = 0.3f..1f,
                    modifier = Modifier.width(110.dp).height(32.dp),
                    colors = SliderDefaults.colors(thumbColor = Palette.Accent, activeTrackColor = Palette.Primary),
                )
            }
        }
    }
}

@Composable
private fun SmallArrow(icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.padding(6.dp).size(34.dp).clip(CircleShape).background(Color(0x99202020)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
}
