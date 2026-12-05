package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.sumanpresi.photobackup.data.DocEntry
import com.sumanpresi.photobackup.util.formatBytes
import com.sumanpresi.photobackup.util.formatDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Full-screen photo viewer for the drive: swipe between photos, pinch or double-tap to zoom. */
@Composable
fun ViewerScreen(vm: AppViewModel, startIndex: Int) {
    val images = vm.images
    if (images.isEmpty()) { LaunchedEffect(Unit) { vm.back() }; return }
    val wide = LocalWide.current
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, images.lastIndex)) { images.size }
    var showInfo by remember { mutableStateOf(wide) }
    LaunchedEffect(wide) { showInfo = wide }
    val current = images[pager.currentPage.coerceIn(0, images.lastIndex)]

    Scaffold(
        topBar = {
            AppBar(current.name, "${pager.currentPage + 1} of ${images.size}", onBack = { vm.back() }) {
                IconButton(onClick = { showInfo = !showInfo }) { Icon(Icons.Filled.Info, "Details") }
                IconButton(onClick = { vm.push(Screen.Editor(current)) }) { Icon(Icons.Filled.Edit, "Edit (rotate / crop)") }
            }
        },
    ) { pad ->
        Row(Modifier.fillMaxSize().padding(pad)) {
            Box(Modifier.weight(1f).fillMaxHeight().background(Color.Black)) {
                HorizontalPager(state = pager, beyondViewportPageCount = 1, key = { images[it].docId }) { page ->
                    ZoomableImage(images[page])
                }
                if (showInfo && !wide) InfoPanel(current, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp))
            }
            if (showInfo && wide) InfoPanel(current, Modifier.width(320.dp).fillMaxHeight().padding(8.dp))
        }
    }
}

@Composable
private fun ZoomableImage(entry: DocEntry) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val ctx = LocalContext.current
    AsyncImage(
        model = ImageRequest.Builder(ctx).data(entry.uri).build(),
        contentDescription = entry.name,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(entry.docId) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                })
            }
            .pointerInput(entry.docId) {
                // Pinch to zoom; when zoomed, drag to pan. A one-finger swipe at normal size is
                // left alone so the pager can move to the next photo.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 8f)
                            offset = if (scale > 1f) {
                                val maxX = size.width * (scale - 1) / 2
                                val maxY = size.height * (scale - 1) / 2
                                val o = offset + event.calculatePan()
                                Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
                            } else Offset.Zero
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
    )
}

private data class PhotoInfo(val taken: String?, val camera: String?, val latLong: DoubleArray?, val altitude: Double?, val pixels: String?)

@Composable
private fun InfoPanel(entry: DocEntry, modifier: Modifier) {
    val ctx = LocalContext.current
    val info by produceState<PhotoInfo?>(null, entry.docId) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ctx.contentResolver.openInputStream(entry.uri)?.use { s ->
                    val e = ExifInterface(s)
                    val w = e.getAttributeInt(ExifInterface.TAG_PIXEL_X_DIMENSION, e.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0))
                    val h = e.getAttributeInt(ExifInterface.TAG_PIXEL_Y_DIMENSION, e.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0))
                    PhotoInfo(
                        taken = e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_DATETIME),
                        camera = listOfNotNull(e.getAttribute(ExifInterface.TAG_MAKE), e.getAttribute(ExifInterface.TAG_MODEL)).joinToString(" ").ifBlank { null },
                        latLong = e.latLong,
                        altitude = e.getAltitude(Double.NaN).takeIf { !it.isNaN() },
                        pixels = if (w > 0 && h > 0) "$w × $h" else null,
                    )
                }
            }.getOrNull()
        }
    }
    Card(modifier) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
            Text(entry.name, style = MaterialTheme.typography.titleSmall)
            Text("${formatBytes(entry.size)} · saved ${formatDate(entry.modified)}", style = MaterialTheme.typography.bodySmall)
            info?.let { i ->
                i.taken?.let { Text("Taken: $it", style = MaterialTheme.typography.bodySmall) }
                i.camera?.let { Text("Camera: $it", style = MaterialTheme.typography.bodySmall) }
                i.pixels?.let { Text("Size: $it px", style = MaterialTheme.typography.bodySmall) }
                i.latLong?.let {
                    Text(
                        String.format(Locale.US, "GPS: %.6f, %.6f", it[0], it[1]) +
                            (i.altitude?.let { a -> String.format(Locale.US, " · %.0f m", a) } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
