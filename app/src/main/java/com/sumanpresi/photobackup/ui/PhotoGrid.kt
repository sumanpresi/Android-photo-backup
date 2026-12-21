package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.sumanpresi.photobackup.backup.BackupState
import com.sumanpresi.photobackup.data.Album
import com.sumanpresi.photobackup.data.LocalPhoto
import com.sumanpresi.photobackup.util.formatBytes

/* The photo grid: month groups, tiles, headers and the selection and running bars. */

internal val monthFmt = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy")

internal fun monthOf(p: LocalPhoto): String =
    if (p.dateTaken <= 0) "Date unknown"
    else java.time.Instant.ofEpochMilli(p.dateTaken).atZone(java.time.ZoneId.systemDefault()).format(monthFmt)

/** Photos grouped by month with a "select month" toggle, like Samsung Gallery's timeline. */
@Composable
internal fun PhotoGrid(
    vm: AppViewModel,
    album: Album?,
    shown: List<LocalPhoto>,
    modifier: Modifier,
    tileMin: Int,
    header: LazyGridScope.() -> Unit,
) = androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    val dense = vm.denseGrid
    val cols = if (dense) (maxWidth.value / tileMin).toInt().coerceIn(3, 8)
    else (maxWidth.value / 170f).toInt().coerceIn(2, 5)
    val groups = androidx.compose.runtime.remember(shown) {
        shown.sortedByDescending { it.dateTaken }.groupBy { monthOf(it) }.toList()
    }
    val ordered = androidx.compose.runtime.remember(groups) { groups.flatMap { it.second } }
    val position = androidx.compose.runtime.remember(ordered) { ordered.withIndex().associate { it.value.id to it.index } }
    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(if (dense) 3.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (dense) 3.dp else 10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        header()
        item(span = { GridItemSpan(maxLineSpan) }) {
            if (vm.selectionMode) SelectionHeader(vm, shown) else GridHeader(vm, album, shown, dense)
        }
        groups.forEach { (month, list) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "m:$month", contentType = "month") {
                val all = list.all { it.id in vm.selected }
                Row(Modifier.padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(month, Modifier.weight(1f), color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(count(list.size), color = Palette.TextDim, fontSize = 12.sp)
                    if (vm.selectionMode) {
                        Spacer(Modifier.width(10.dp))
                        SelectDot(all) { vm.setSelected(list.map { it.id }, !all) }
                    }
                }
            }
            items(list, key = { it.id }, contentType = { if (dense) "tile" else "card" }) { p ->
                val sel = p.id in vm.selected
                val saved = p.key in vm.backedUpKeys
                val act = TileActions(
                    selecting = vm.selectionMode,
                    favorite = p.key in vm.favorites,
                    onClick = { if (vm.selectionMode) vm.toggle(p.id) else vm.openPhoto(ordered, position[p.id] ?: 0) },
                    onLongClick = { if (!vm.selectionMode) vm.startSelecting(p) else vm.toggle(p.id) },
                    onPopup = { vm.openPopup(ordered, position[p.id] ?: 0) },
                    onFavorite = { vm.toggleFavorite(p) },
                )
                if (dense) PhotoTile(p, sel, saved, act) else PhotoCard(p, sel, saved, act)
            }
        }
    }
}

@Composable
internal fun SelectDot(on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(26.dp).clip(CircleShape).background(if (on) Palette.Primary else Color.Transparent)
            .border(1.5.dp, if (on) Palette.Primary else Palette.TextDim, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(Icons.Filled.Check, "Selected", tint = Color.White, modifier = Modifier.size(17.dp)) }
}

class TileActions(
    val selecting: Boolean,
    val favorite: Boolean,
    val onClick: () -> Unit,
    val onLongClick: () -> Unit,
    val onPopup: () -> Unit,
    val onFavorite: () -> Unit,
)

internal val Pink = Color(0xFFF472B6)

/** Small round button drawn over a thumbnail (pop-up, favourite). */
@Composable
internal fun OverlayButton(icon: ImageVector, desc: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(30.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0x80000000)), contentAlignment = Alignment.Center) {
            Icon(icon, desc, tint = tint, modifier = Modifier.size(15.dp))
        }
    }
}

/**
 * Dense square thumbnail. Normal mode: tap opens the viewer, long-press starts selecting, the
 * corner buttons open the pop-up viewer and mark a favourite. Selection mode: tap ticks.
 * Green badge = already on a connected drive.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PhotoTile(p: LocalPhoto, selected: Boolean, saved: Boolean, a: TileActions) {
    val pad by androidx.compose.animation.core.animateDpAsState(if (selected && a.selecting) 8.dp else 0.dp, label = "sel")
    Box(
        Modifier.aspectRatio(1f).background(if (selected && a.selecting) Color(0xFF15233F) else Color.Transparent)
            .combinedClickable(onClick = a.onClick, onLongClick = a.onLongClick),
    ) {
        AsyncImage(Thumb(p.uri, 256), p.name, error = brokenImagePainter(), contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().padding(pad).clip(RoundedCornerShape(if (selected && a.selecting) 10.dp else 2.dp)),
        )
        if (a.selecting) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape)
                    .background(if (selected) Palette.Primary else Color(0x55000000))
                    .border(1.5.dp, if (selected) Palette.Primary else Color.White.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (selected) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(15.dp)) }
            if (a.favorite) Icon(Icons.Filled.Favorite, "Favourite", tint = Pink, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(16.dp))
        } else {
            OverlayButton(Icons.Filled.PictureInPicture, "Open in pop-up", Color.White, Modifier.align(Alignment.TopEnd), a.onPopup)
            OverlayButton(
                if (a.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favourite",
                if (a.favorite) Pink else Color.White, Modifier.align(Alignment.TopStart), a.onFavorite,
            )
            if (selected) Box(
                Modifier.align(Alignment.BottomEnd).padding(5.dp).size(18.dp).clip(CircleShape).background(Palette.Primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Check, "Selected", tint = Color.White, modifier = Modifier.size(12.dp)) }
        }
        if (p.isVideo) VideoBadge(Modifier.align(Alignment.Center), 28)
        if (saved) SavedBadge(Modifier.align(Alignment.BottomStart).padding(5.dp))
    }
}

/** Round play mark on top of a video's thumbnail, so videos stand out from photos. */
@Composable
fun VideoBadge(modifier: Modifier, sizeDp: Int) {
    Box(modifier.size(sizeDp.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.PlayArrow, "Video", tint = Color.White, modifier = Modifier.size((sizeDp * 0.7f).dp))
    }
}

@Composable
internal fun SavedBadge(modifier: Modifier) {
    Box(modifier.size(20.dp).clip(CircleShape).background(Palette.Green), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.CloudDone, "On drive", tint = Color(0xFF06281C), modifier = Modifier.size(13.dp))
    }
}

/** Details view: picture, file name, album folder and size. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PhotoCard(p: LocalPhoto, selected: Boolean, saved: Boolean, a: TileActions) {
    val hi = selected && a.selecting
    Column(
        Modifier.clip(Round).background(Palette.Card)
            .border(if (hi) 2.dp else 1.dp, if (hi) Palette.Primary else Palette.Border, Round)
            .combinedClickable(onClick = a.onClick, onLongClick = a.onLongClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.35f)) {
            AsyncImage(Thumb(p.uri, 400), p.name, error = brokenImagePainter(), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (p.isVideo) VideoBadge(Modifier.align(Alignment.Center), 40)
            if (a.selecting) {
                Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { SelectDot(selected, a.onClick) }
            } else {
                OverlayButton(Icons.Filled.PictureInPicture, "Open in pop-up", Color.White, Modifier.align(Alignment.TopEnd).padding(4.dp), a.onPopup)
            }
            OverlayButton(
                if (a.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favourite",
                if (a.favorite) Pink else Color.White, Modifier.align(Alignment.TopStart).padding(4.dp), a.onFavorite,
            )
            if (saved) SavedBadge(Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(p.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.relativePath, Modifier.weight(1f), color = Palette.Accent.copy(alpha = 0.8f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatBytes(p.size), color = Palette.TextDim, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

/**
 * Normal mode header: what is shown on the left, three quiet icon actions on the right
 * (favourites filter, select, view switch). Help text only appears when the list is empty.
 */
@Composable
internal fun GridHeader(vm: AppViewModel, album: Album?, shown: List<LocalPhoto>, dense: Boolean) {
    Column(Modifier.padding(top = 12.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    (if (vm.showFavorites) "Favourites • " else "") + (album?.relativePath?.substringAfterLast('/') ?: "All photos"),
                    color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${count(shown.size)} photos • ${formatBytes(shown.sumOf { it.size })}",
                    color = Palette.TextDim, fontSize = 12.sp, maxLines = 1,
                )
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (vm.showFavorites) Pink.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { vm.showFavorites = !vm.showFavorites },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (vm.showFavorites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    if (vm.showFavorites) "Show all photos" else "Show favourites",
                    tint = if (vm.showFavorites) Pink else Palette.TextDim, modifier = Modifier.size(22.dp),
                )
            }
            IconOnly(Icons.Filled.Checklist, "Select photos") { vm.startSelecting() }
            IconOnly(if (dense) Icons.Filled.ViewAgenda else Icons.Filled.GridView, if (dense) "Show details" else "Show grid") {
                vm.denseGrid = !vm.denseGrid
            }
        }
        if (shown.isEmpty()) {
            Text(
                if (vm.showFavorites) "No favourites here yet. Tap the heart on any photo to add it." else "No photos here.",
                color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

/**
 * Selection mode header: count, Select all, Done. Clear and Back up live in the bar at the
 * bottom, so they are not repeated here.
 */
@Composable
internal fun SelectionHeader(vm: AppViewModel, shown: List<LocalPhoto>) {
    val n = vm.selected.size
    val all = shown.isNotEmpty() && shown.all { it.id in vm.selected }
    Row(
        Modifier.padding(top = 12.dp, bottom = 2.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (n == 0) "Select photos" else "${count(n)} selected",
                color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1,
            )
            Text("Tap photos, months or albums", color = Palette.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = { vm.setSelected(shown.map { it.id }, !all) }) {
            Text(if (all) "Unselect all" else "Select all", color = Palette.Accent, fontWeight = FontWeight.SemiBold)
        }
        TextButton(onClick = { vm.doneSelecting() }) { Text("Done", color = Palette.Text, fontWeight = FontWeight.SemiBold) }
    }
}

/** Floating bar while photos are selected: count, size, clear, and the main action. */
@Composable
internal fun SelectionBar(vm: AppViewModel) {
    val sel = vm.selectedPhotos()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp))
            .background(Palette.CardHi).border(1.dp, Palette.Primary.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("${count(sel.size)} selected", color = Palette.Text, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(formatBytes(sel.sumOf { it.size }), color = Palette.TextDim, fontSize = 12.sp, maxLines = 1)
        }
        TextButton(onClick = { vm.selected = emptySet() }) { Text("Clear", color = Palette.TextDim) }
        TextButton(onClick = { vm.trashSelected() }, enabled = !vm.workRunning) {
            Icon(Icons.Filled.Delete, null, tint = Color(0xFFF87171)); Spacer(Modifier.width(6.dp))
            Text("Delete", color = Color(0xFFF87171), fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(4.dp))
        Button(
            onClick = { vm.confirmBackup() }, enabled = !vm.workRunning,
            shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Palette.Primary),
        ) {
            Icon(Icons.Filled.Backup, null); Spacer(Modifier.width(8.dp)); Text("Back Up Selected", fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
internal fun RunningBar(vm: AppViewModel) {
    val p by vm.progress.collectAsState()
    if (!(vm.workRunning || p.state == BackupState.RUNNING)) return
    Column(Modifier.fillMaxWidth().background(Palette.Surface).clickable { vm.push(Screen.Progress) }.padding(12.dp)) {
        Row {
            Text("Backing up ${p.processed} of ${p.total}", Modifier.weight(1f), color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text("Details ›", color = Palette.Accent, fontSize = 13.sp)
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { if (p.bytesTotal > 0) p.bytesDone.toFloat() / p.bytesTotal else 0f },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)), color = Palette.Primary, trackColor = Palette.CardHi,
        )
    }
}
