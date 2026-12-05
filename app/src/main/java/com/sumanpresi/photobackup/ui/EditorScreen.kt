package com.sumanpresi.photobackup.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.sumanpresi.photobackup.data.DocEntry
import com.sumanpresi.photobackup.data.PhotoEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

/** Crop rectangle as fractions (0..1) of the displayed (rotated) photo. */
private data class Crop(val l: Float = 0f, val t: Float = 0f, val r: Float = 1f, val b: Float = 1f)

private enum class Handle { TL, TR, BL, BR, MOVE }

/** Basic editing: rotate in 90° steps and crop. Saves a new copy; the backed-up original stays as it is. */
@Composable
fun EditorScreen(vm: AppViewModel, entry: DocEntry) {
    val ctx = LocalContext.current
    val preview by produceState<Bitmap?>(null, entry.docId) {
        value = withContext(Dispatchers.IO) { runCatching { PhotoEditor(ctx, vm.drive).decode(entry.uri, 2048) }.getOrNull() }
    }
    var rotation by remember { mutableIntStateOf(0) }
    var crop by remember { mutableStateOf(Crop()) }
    val shown = remember(preview, rotation) {
        preview?.let { if (rotation == 0) it else Bitmap.createBitmap(it, 0, 0, it.width, it.height, Matrix().apply { postRotate(rotation.toFloat()) }, true) }
    }

    Scaffold(
        topBar = { AppBar("Edit copy", entry.name, onBack = { vm.back() }) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(onClick = { rotation = (rotation + 270) % 360; crop = Crop() }) { Icon(Icons.Filled.RotateLeft, "Rotate left") }
                        FilledTonalIconButton(onClick = { rotation = (rotation + 90) % 360; crop = Crop() }) { Icon(Icons.Filled.RotateRight, "Rotate right") }
                        TextButton(onClick = { rotation = 0; crop = Crop() }) { Text("Reset") }
                        Spacer(Modifier.weight(1f))
                        Button(
                            enabled = preview != null && (rotation != 0 || crop != Crop()),
                            onClick = {
                                vm.saveEdit(entry, rotation, RectF(crop.l, crop.t, crop.r, crop.b)) { ok, msg ->
                                    vm.dialog = Dialog.Message(if (ok) "Saved" else "Not saved", msg)
                                    if (ok) vm.back()
                                }
                            },
                        ) { Text("Save copy") }
                    }
                    Text("Drag the corners to crop. The original photo is never changed.", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).background(Color.Black).padding(16.dp), contentAlignment = Alignment.Center) {
            val bmp = shown
            if (bmp == null) CenteredLoading() else CropArea(bmp, crop) { crop = it }
        }
    }
}

@Composable
private fun CropArea(bmp: Bitmap, crop: Crop, onCrop: (Crop) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val cw = with(density) { maxWidth.toPx() }
        val ch = with(density) { maxHeight.toPx() }
        val scale = min(cw / bmp.width, ch / bmp.height)
        val w = bmp.width * scale
        val h = bmp.height * scale
        val image = remember(bmp) { bmp.asImageBitmap() }
        val touch = with(density) { 36.dp.toPx() }
        var handle by remember { mutableStateOf<Handle?>(null) }
        var current by remember(bmp) { mutableStateOf(crop) }
        current = crop

        Box(Modifier.size(with(density) { w.toDp() }, with(density) { h.toDp() })) {
            Image(image, null, Modifier.fillMaxSize())
            Canvas(
                Modifier.fillMaxSize().pointerInput(w, h) {
                    detectDragGestures(
                        onDragStart = { p ->
                            val c = current
                            val corners = mapOf(
                                Handle.TL to Offset(c.l * w, c.t * h), Handle.TR to Offset(c.r * w, c.t * h),
                                Handle.BL to Offset(c.l * w, c.b * h), Handle.BR to Offset(c.r * w, c.b * h),
                            )
                            handle = corners.entries.firstOrNull { abs(it.value.x - p.x) < touch && abs(it.value.y - p.y) < touch }?.key
                                ?: if (p.x in c.l * w..c.r * w && p.y in c.t * h..c.b * h) Handle.MOVE else null
                        },
                        onDragEnd = { handle = null },
                        onDrag = { change, d ->
                            change.consume()
                            val dx = d.x / w
                            val dy = d.y / h
                            val c = current
                            val minS = 0.05f
                            val n = when (handle) {
                                Handle.TL -> c.copy(l = (c.l + dx).coerceIn(0f, c.r - minS), t = (c.t + dy).coerceIn(0f, c.b - minS))
                                Handle.TR -> c.copy(r = (c.r + dx).coerceIn(c.l + minS, 1f), t = (c.t + dy).coerceIn(0f, c.b - minS))
                                Handle.BL -> c.copy(l = (c.l + dx).coerceIn(0f, c.r - minS), b = (c.b + dy).coerceIn(c.t + minS, 1f))
                                Handle.BR -> c.copy(r = (c.r + dx).coerceIn(c.l + minS, 1f), b = (c.b + dy).coerceIn(c.t + minS, 1f))
                                Handle.MOVE -> {
                                    val mx = dx.coerceIn(-c.l, 1f - c.r)
                                    val my = dy.coerceIn(-c.t, 1f - c.b)
                                    Crop(c.l + mx, c.t + my, c.r + mx, c.b + my)
                                }
                                null -> c
                            }
                            current = n
                            onCrop(n)
                        },
                    )
                },
            ) {
                val l = crop.l * size.width; val t = crop.t * size.height
                val r = crop.r * size.width; val b = crop.b * size.height
                val shade = Color(0x99000000)
                drawRect(shade, Offset.Zero, Size(size.width, t))
                drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
                drawRect(shade, Offset(0f, t), Size(l, b - t))
                drawRect(shade, Offset(r, t), Size(size.width - r, b - t))
                drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(2.dp.toPx()))
                // rule-of-thirds guides
                for (i in 1..2) {
                    val x = l + (r - l) * i / 3f; val y = t + (b - t) * i / 3f
                    drawLine(Color(0x88FFFFFF), Offset(x, t), Offset(x, b), 1f)
                    drawLine(Color(0x88FFFFFF), Offset(l, y), Offset(r, y), 1f)
                }
                val hs = 10.dp.toPx()
                listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach {
                    drawCircle(Color.White, hs, it)
                }
            }
        }
    }
}
