package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.sumanpresi.photobackup.backup.BackupState
import com.sumanpresi.photobackup.data.ActivityLog
import com.sumanpresi.photobackup.data.Album
import com.sumanpresi.photobackup.data.DocEntry
import com.sumanpresi.photobackup.data.DriveVolume
import com.sumanpresi.photobackup.data.LocalPhoto
import com.sumanpresi.photobackup.util.formatBytes
import com.sumanpresi.photobackup.util.formatDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Round = RoundedCornerShape(14.dp)

/** Home: header, status line, three tabs (Phone Gallery / External Storage / Integrity & Logs). */
@Composable
fun MainScreen(vm: AppViewModel, onAllowAll: () -> Unit) {
    val wide = LocalWide.current
    Scaffold(
        containerColor = Palette.Bg,
        bottomBar = { if (vm.tab == Tab.Gallery && vm.selected.isNotEmpty()) SelectionBar(vm) else RunningBar(vm) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())) {
            Header(vm)
            Tabs(vm, wide)
            HorizontalDivider(color = Palette.Border)
            Box(Modifier.weight(1f)) {
                when (vm.tab) {
                    Tab.Gallery -> GalleryTab(vm, wide, onAllowAll)
                    Tab.Storage -> StorageTab(vm, wide)
                    Tab.Integrity -> IntegrityTab(vm, wide)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- header + tabs

@Composable
private fun Header(vm: AppViewModel) {
    Column(Modifier.fillMaxWidth().background(Palette.Surface).statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Palette.CardHi).border(1.dp, Palette.Border, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.SaveAlt, null, tint = Palette.Accent, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("photo-backup", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Palette.Text)
                Text("${deviceName()} • Local Gallery to External USB-C", fontSize = 12.sp, color = Palette.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconOnly(Icons.Filled.Refresh, "Refresh") { vm.refreshDrives(); vm.rescan() }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Text(
                    "Samsung Gallery Only • Google Photos Untouched",
                    color = Palette.Green, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.GreenBg)
                        .border(1.dp, Palette.Green.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.Usb, null, tint = Palette.Accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            val n = vm.drives.size
            Text(if (n == 1) "1 USB Drive" else "$n USB Drives", color = Palette.Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun IconOnly(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(Palette.Card).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = Palette.Text, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun Tabs(vm: AppViewModel, wide: Boolean) {
    Row(
        Modifier.fillMaxWidth().background(Palette.Surface).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { TabPill(Icons.Filled.PhotoLibrary, "Phone Gallery", vm.photos.size, vm.tab == Tab.Gallery) { vm.tab = Tab.Gallery } }
            item { TabPill(Icons.Filled.Storage, "External Storage", vm.drives.size, vm.tab == Tab.Storage) { vm.tab = Tab.Storage; vm.refreshDrives() } }
            item { TabPill(Icons.Filled.VerifiedUser, "Integrity & Logs", null, vm.tab == Tab.Integrity) { vm.tab = Tab.Integrity } }
        }
        Spacer(Modifier.width(8.dp))
        val enabled = vm.photos.isNotEmpty() && !vm.workRunning
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Palette.CardHi)
                .clickable(enabled = enabled) { vm.startBackupFlow() }.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Tune, "Selection options", tint = Palette.Accent, modifier = Modifier.size(18.dp))
            if (wide) {
                Spacer(Modifier.width(6.dp))
                Text("Selection Options", color = Palette.Accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun TabPill(icon: ImageVector, label: String, count: Int?, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (active) Palette.Primary else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (active) Color.White else Palette.TextDim, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (active) Color.White else Palette.TextDim, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                "$count", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                color = if (active) Color.White else Palette.TextDim,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (active) Color.White.copy(alpha = 0.22f) else Palette.CardHi)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- Phone Gallery tab

@Composable
private fun GalleryTab(vm: AppViewModel, wide: Boolean, onAllowAll: () -> Unit) {
    val album = vm.albums.firstOrNull { it.relativePath == vm.albumFilter }
    val shown = album?.photos ?: vm.photos
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${deviceName()} Internal Storage", color = Palette.TextDim, fontSize = 13.sp)
                Text(
                    if (vm.scanning && vm.photos.isEmpty()) "Counting photos…" else "${vm.photos.size} photos detected",
                    color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                )
            }
            val allOn = vm.photos.isNotEmpty() && vm.selected.size == vm.photos.size
            SoftButton(if (allOn) "Clear All" else "Select All") {
                vm.selected = if (allOn) emptySet() else vm.photos.map { it.id }.toSet()
            }
        }
        if (vm.scanning && vm.photos.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (vm.partialAccess) PartialAccessBanner(onAllowAll)
        HorizontalDivider(color = Palette.Border)

        if (wide) {
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.width(260.dp).fillMaxHeight(), contentPadding = PaddingValues(12.dp)) {
                    item { SectionLabel("Gallery Libraries") }
                    item { LibraryRow(null, vm) }
                    items(vm.albums, key = { it.relativePath }) { LibraryRow(it, vm) }
                }
                VerticalDivider(color = Palette.Border)
                PhotoGrid(vm, album, shown, Modifier.weight(1f), minCols = 3) {}
            }
        } else {
            PhotoGrid(vm, album, shown, Modifier.fillMaxSize(), minCols = 2) {
                // Cover screen: libraries stacked above the grid.
                item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Gallery Libraries") }
                item(span = { GridItemSpan(maxLineSpan) }) { LibraryRow(null, vm) }
                items(vm.albums, key = { "lib:" + it.relativePath }, span = { GridItemSpan(maxLineSpan) }) { LibraryRow(it, vm) }
                item(span = { GridItemSpan(maxLineSpan) }) { HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Palette.Border) }
            }
        }
    }
}

@Composable
private fun PartialAccessBanner(onAllowAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(Round).background(Palette.AmberBg).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Warning, null, tint = Palette.Amber)
        Spacer(Modifier.width(8.dp))
        Text("Only some photos are allowed. Allow all photos to back up everything.", Modifier.weight(1f), color = Palette.Text, fontSize = 13.sp)
        TextButton(onClick = onAllowAll) { Text("Allow all", color = Palette.Amber) }
    }
}

@Composable
fun SectionLabel(text: String, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
        trailing()
    }
}

private fun Album.state(selected: Set<Long>): ToggleableState {
    val n = photos.count { it.id in selected }
    return when (n) { 0 -> ToggleableState.Off; photos.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
}

/** One row of the Gallery Libraries list. [album] null = "All Photos". */
@Composable
private fun LibraryRow(album: Album?, vm: AppViewModel) {
    val active = vm.albumFilter == album?.relativePath
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp))
            .background(if (active) Color(0xFF15233F) else Color.Transparent)
            .then(if (active) Modifier.border(1.dp, Palette.Primary.copy(alpha = 0.55f), RoundedCornerShape(12.dp)) else Modifier)
            .clickable { vm.albumFilter = album?.relativePath }
            .padding(horizontal = 12.dp, vertical = if (album == null) 12.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (album == null) {
            Icon(Icons.Filled.Layers, null, tint = Palette.Accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text("All Photos", Modifier.weight(1f), color = if (active) Palette.Accent else Palette.Text, fontWeight = FontWeight.SemiBold)
            Text("${vm.photos.size}", color = Palette.Accent, fontWeight = FontWeight.SemiBold)
        } else {
            Icon(Icons.Filled.Folder, null, tint = Palette.Folder, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(album.relativePath, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                if (album.name != album.relativePath.substringAfterLast('/')) {
                    Text(album.name, color = Palette.TextDim, fontSize = 11.sp, maxLines = 1)
                }
            }
            Text("${album.photos.size}", color = Palette.TextDim, fontSize = 13.sp)
            val st = album.state(vm.selected)
            TriStateCheckbox(
                st, onClick = { vm.setAlbumSelected(album, st != ToggleableState.On) },
                colors = CheckboxDefaults.colors(checkedColor = Palette.Primary, uncheckedColor = Palette.TextDim),
            )
        }
    }
}

@Composable
private fun PhotoGrid(
    vm: AppViewModel,
    album: Album?,
    shown: List<LocalPhoto>,
    modifier: Modifier,
    minCols: Int,
    header: LazyGridScope.() -> Unit,
) = androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    // Like the design: 4 cards per row on the unfolded inner screen, 2 on the cover screen.
    val cols = (maxWidth.value / 145f).toInt().coerceIn(minCols, 6)
    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        contentPadding = PaddingValues(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        header()
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(album?.name ?: "All Internal Photos", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        "/storage/emulated/0/" + (album?.relativePath ?: "DCIM & Pictures"),
                        color = Palette.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("Tap photos to select for backup", color = Palette.TextDim, fontSize = 12.sp)
            }
        }
        items(shown, key = { it.id }) { p -> PhotoCard(p, p.id in vm.selected) { vm.toggle(p.id) } }
    }
}

/** Photo card like the design: picture, file name, album folder and size, round selection mark. */
@Composable
private fun PhotoCard(p: LocalPhoto, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(Round).background(Palette.Card)
            .border(if (selected) 2.dp else 1.dp, if (selected) Palette.Primary else Palette.Border, Round)
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.45f)) {
            AsyncImage(Thumb(p.uri, 400), p.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).clip(CircleShape)
                    .background(if (selected) Palette.Primary else Color(0x66000000))
                    .border(1.5.dp, if (selected) Palette.Primary else Color.White.copy(alpha = 0.75f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (selected) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(17.dp)) }
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(p.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.relativePath, Modifier.weight(1f), color = Palette.Accent.copy(alpha = 0.8f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatBytes(p.size), color = Palette.TextDim, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun SelectionBar(vm: AppViewModel) {
    val sel = vm.selectedPhotos()
    Row(
        Modifier.fillMaxWidth().background(Palette.Surface).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("${sel.size} selected", color = Palette.Text, fontWeight = FontWeight.Bold)
            Text(formatBytes(sel.sumOf { it.size }), color = Palette.TextDim, fontSize = 12.sp)
        }
        Button(onClick = { vm.confirmBackup() }, enabled = !vm.workRunning, colors = ButtonDefaults.buttonColors(containerColor = Palette.Primary)) {
            Icon(Icons.Filled.Backup, null); Spacer(Modifier.width(8.dp)); Text("Back up")
        }
    }
}

@Composable
private fun RunningBar(vm: AppViewModel) {
    val p by vm.progress.collectAsState()
    if (!(vm.workRunning || p.state == BackupState.RUNNING)) return
    Column(Modifier.fillMaxWidth().background(Palette.Surface).navigationBarsPadding().clickable { vm.push(Screen.Progress) }.padding(12.dp)) {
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

@Composable
fun SoftButton(text: String, color: Color = Palette.Text, background: Color = Palette.CardHi, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(background).border(1.dp, Palette.Border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = color, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

// ---------------------------------------------------------------- External Storage tab

@Composable
private fun StorageTab(vm: AppViewModel, wide: Boolean) {
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(310.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp)) { DriveList(vm, inline = true) }
            VerticalDivider(color = Palette.Border)
            Box(Modifier.weight(1f).fillMaxHeight()) { DrivePane(vm) }
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) { DriveList(vm, inline = false) }
    }
}

@Composable
private fun DriveList(vm: AppViewModel, inline: Boolean) {
    SectionLabel("External USB-C storage") {
        Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.refreshDrives() }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Refresh, null, tint = Palette.Accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Scan", color = Palette.Accent, fontSize = 13.sp)
        }
    }
    if (vm.drives.isEmpty()) {
        Column(Modifier.fillMaxWidth().clip(Round).background(Palette.Card).border(1.dp, Palette.Border, Round).padding(16.dp)) {
            Text("No drive connected", color = Palette.Text, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Plug a USB stick or SSD into the USB-C port (use an OTG adapter for USB-A sticks) or insert an SD card. It appears here automatically.",
                color = Palette.TextDim, fontSize = 13.sp,
            )
        }
    }
    vm.drives.forEach { d ->
        DriveCard(
            d, backedUp = d.uuid?.let { vm.backedUpOnDrive[it] }, active = inline && vm.openDriveUuid == d.uuid,
            onBrowse = { vm.openDrive(d, forBackup = false, inline = inline) },
            onEject = { vm.dialog = Dialog.Eject },
            onFormat = { vm.dialog = Dialog.Format(d) },
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
fun DriveCard(d: DriveVolume, backedUp: Int?, active: Boolean, onBrowse: (() -> Unit)?, onEject: (() -> Unit)?, browseLabel: String = "Browse", onFormat: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().clip(Round).background(if (active) Color(0xFF13203A) else Palette.Card)
            .border(1.dp, if (active) Palette.Primary.copy(alpha = 0.6f) else Palette.Border, Round).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C2A44)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Storage, null, tint = Palette.Accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(d.label, color = Palette.Text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (d.label.contains("SD", true)) "SD card" else "USB-C storage") +
                        " • " + (backedUp?.let { "$it backed up" } ?: if (d.treeUri == null) "access not allowed yet" else "no backups yet"),
                    color = Palette.TextDim, fontSize = 12.sp,
                )
            }
            Text(
                "Mounted", color = Palette.Green, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.GreenBg).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        val total = d.totalBytes
        val free = d.freeBytes
        if (total != null && free != null && total > 0) {
            Spacer(Modifier.height(10.dp))
            Row {
                Text("${formatBytes(total - free)} used", Modifier.weight(1f), color = Palette.TextDim, fontSize = 12.sp)
                Text("${formatBytes(free)} free", color = Palette.TextDim, fontSize = 12.sp)
            }
            Spacer(Modifier.height(5.dp))
            LinearProgressIndicator(
                progress = { (1f - free.toFloat() / total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)), color = Palette.Primary, trackColor = Palette.CardHi,
            )
        } else if (free != null) {
            Spacer(Modifier.height(8.dp))
            Text("${formatBytes(free)} free", color = Palette.TextDim, fontSize = 12.sp)
        }
        if (onBrowse != null || onEject != null || onFormat != null) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onBrowse != null) SoftButton(if (d.treeUri == null) "Allow & $browseLabel" else browseLabel, modifier = Modifier.weight(1f), onClick = onBrowse)
                if (onEject != null) SoftButton("Eject", color = Palette.Amber, background = Palette.AmberBg, onClick = onEject)
                if (onFormat != null) SoftButton("Format", color = Palette.Red, background = Color(0xFF2A1416), onClick = onFormat)
            }
        }
    }
}

/** Inner screen: the selected drive's folders and photos, right of the drive list. */
@Composable
private fun DrivePane(vm: AppViewModel) {
    val d = vm.drives.firstOrNull { it.uuid == vm.openDriveUuid }
    if (d == null || vm.tree == null) {
        Column(Modifier.padding(20.dp)) {
            Text("No drive selected", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("Choose Browse on a drive at the left to see your backed-up photos.", color = Palette.TextDim, fontSize = 13.sp)
        }
        return
    }
    val folders = vm.entries.filter { it.isDir }
    val images = vm.images
    LazyVerticalGrid(
        columns = GridCells.Adaptive(170.dp),
        contentPadding = PaddingValues(18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d.label, Modifier.weight(1f), color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    SoftButton("Format", color = Palette.Red, background = Color(0xFF2A1416)) { vm.dialog = Dialog.Format(d) }
                    Spacer(Modifier.width(8.dp))
                    SoftButton("Eject Drive", color = Palette.Amber, background = Palette.AmberBg, icon = Icons.Filled.Eject) { vm.dialog = Dialog.Eject }
                }
                LazyRow(verticalAlignment = Alignment.CenterVertically) {
                    itemsIndexed(vm.crumbs) { i, c ->
                        if (i > 0) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.TextDim, modifier = Modifier.size(16.dp))
                        Text(
                            if (i == 0) "Root" else c.name, color = Palette.Accent, fontSize = 13.sp,
                            fontWeight = if (i == vm.crumbs.lastIndex) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { vm.upTo(i) }.padding(4.dp),
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Palette.Border)
                if (vm.loadingFolder) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        if (folders.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Folders (${folders.size})") }
        items(folders, key = { it.docId }) { f -> FolderTile(vm, f) }
        if (images.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Photos (${images.size})") }
        items(images, key = { it.docId }) { img ->
            PhotoTile(img.uri, onClick = { vm.push(Screen.Viewer(images.indexOf(img))) })
        }
        if (folders.isEmpty() && images.isEmpty() && !vm.loadingFolder) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("This folder is empty.", color = Palette.TextDim)
        }
    }
}

@Composable
private fun FolderTile(vm: AppViewModel, f: DocEntry) {
    val tree = vm.tree
    val summary by produceState<String?>(null, f.docId) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val kids = vm.drive.list(tree!!, f.docId)
                "${kids.count { it.isDir }} folders • ${kids.count { it.isImage }} photos"
            }.getOrNull()
        }
    }
    Row(
        Modifier.clip(Round).background(Palette.Card).border(1.dp, Palette.Border, Round).clickable { vm.enter(f) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Folder, null, tint = Palette.Folder, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(f.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(summary ?: " ", color = Palette.TextDim, fontSize = 12.sp)
        }
    }
}

// ---------------------------------------------------------------- Integrity & Logs tab

@Composable
private fun IntegrityTab(vm: AppViewModel, wide: Boolean) {
    val log by ActivityLog.entries.collectAsState()
    if (wide) {
        Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusPanel(vm); DriveIndexPanel(vm); SafetyPanel()
            }
            Column(Modifier.weight(1f)) { LogPanel(log, Modifier.fillMaxSize()) }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { StatusPanel(vm) }
            item { DriveIndexPanel(vm) }
            item { SafetyPanel() }
            item { SectionLabel("Activity log") }
            items(log.asReversed().take(100)) { LogRow(it) }
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(Round).background(Palette.Card).border(1.dp, Palette.Border, Round).padding(16.dp)) {
        Text(title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun StatusPanel(vm: AppViewModel) {
    val p by vm.progress.collectAsState()
    val unfinished = vm.unfinished
    Panel("Backup status") {
        when {
            vm.workRunning || p.state == BackupState.RUNNING -> {
                Text("Running: ${p.processed} of ${p.total} photos", color = Palette.Text)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (p.bytesTotal > 0) p.bytesDone.toFloat() / p.bytesTotal else 0f },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)), color = Palette.Primary, trackColor = Palette.CardHi,
                )
                Spacer(Modifier.height(8.dp))
                SoftButton("Show progress", color = Palette.Accent) { vm.push(Screen.Progress) }
            }
            unfinished != null -> {
                Text(
                    "Unfinished backup: ${unfinished.first} of ${unfinished.second} photos copied. Plug in the same drive and resume; nothing is copied twice.",
                    color = Palette.Text, fontSize = 13.sp,
                )
                p.message?.let { Text(it, color = Palette.Amber, fontSize = 13.sp) }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Resume", color = Color.White, background = Palette.Primary) { vm.resume() }
                    SoftButton("Discard") { vm.discardUnfinished() }
                }
            }
            p.state == BackupState.FINISHED -> {
                Stat("Copied and verified (SHA-256)", p.copied, Palette.Green)
                Stat("Already on the drive (fingerprint-checked)", p.alreadyOnDrive, Palette.Accent)
                if (p.missing > 0) Stat("No longer on the phone", p.missing, Palette.TextDim)
                Stat("Could not be copied (kept on phone)", p.failed, if (p.failed > 0) Palette.Red else Palette.TextDim)
            }
            else -> Text("No backup running. Select photos in Phone Gallery, then tap Back up.", color = Palette.TextDim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f), color = Palette.TextDim, fontSize = 13.sp)
        Text("$value", color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DriveIndexPanel(vm: AppViewModel) {
    Panel("Backup records on drives") {
        if (vm.drives.isEmpty()) Text("No drive connected.", color = Palette.TextDim, fontSize = 13.sp)
        vm.drives.forEach { d ->
            val n = d.uuid?.let { vm.backedUpOnDrive[it] }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Storage, null, tint = Palette.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(d.label, Modifier.weight(1f), color = Palette.Text, fontSize = 13.sp)
                Text(
                    when { d.treeUri == null -> "not opened yet"; n == null -> "unknown"; else -> "$n photos recorded" },
                    color = Palette.TextDim, fontSize = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Kept on each drive in .photo-backup/index.jsonl, so earlier backups are recognised after remounting.", color = Palette.TextDim, fontSize = 11.sp)
    }
}

@Composable
private fun SafetyPanel() {
    Panel("How your photos are protected") {
        listOf(
            "Copied to a temporary file, synced to the drive, then read back",
            "SHA-256 fingerprint must match before the real name is given",
            "Never overwrites: a name clash is saved as name (1).jpg",
            "GPS location and all original bytes are kept",
            "Pauses safely if the drive is unplugged or full; Resume continues",
            "Skips or deletes only after re-checking fingerprints on drive and phone",
            "Deletes only photos you selected, after Android's own confirmation",
            "Google Photos is never opened or changed",
        ).forEach {
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Check, null, tint = Palette.Green, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                Spacer(Modifier.width(8.dp))
                Text(it, color = Palette.Text, fontSize = 13.sp)
            }
        }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val ver = androidx.compose.runtime.remember {
            runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()
                ?.let { "Version ${it.versionName} (build ${it.longVersionCode})" } ?: ""
        }
        Spacer(Modifier.height(6.dp))
        Text(ver, color = Palette.TextDim, fontSize = 12.sp)
    }
}

@Composable
private fun LogPanel(log: List<ActivityLog.Entry>, modifier: Modifier) {
    Column(modifier.clip(Round).background(Palette.Card).border(1.dp, Palette.Border, Round).padding(16.dp)) {
        Text("Activity log", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(8.dp))
        if (log.isEmpty()) Text("Nothing yet.", color = Palette.TextDim, fontSize = 13.sp)
        LazyColumn { items(log.asReversed()) { LogRow(it) } }
    }
}

@Composable
private fun LogRow(e: ActivityLog.Entry) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(
                when (e.level) { ActivityLog.Level.OK -> Palette.Green; ActivityLog.Level.WARN -> Palette.Amber; ActivityLog.Level.INFO -> Palette.Accent },
            ),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(e.text, color = Palette.Text, fontSize = 13.sp)
            Text(formatDate(e.time), color = Palette.TextDim, fontSize = 11.sp)
        }
    }
}
