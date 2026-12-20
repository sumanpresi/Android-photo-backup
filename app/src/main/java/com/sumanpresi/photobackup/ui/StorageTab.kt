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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumanpresi.photobackup.data.DocEntry
import com.sumanpresi.photobackup.data.DriveVolume
import com.sumanpresi.photobackup.util.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/* The External Storage tab: drive list, drive card and the drive pane on the inner screen. */

@Composable
internal fun StorageTab(vm: AppViewModel, wide: Boolean) {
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
internal fun DriveList(vm: AppViewModel, inline: Boolean) {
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
internal fun DrivePane(vm: AppViewModel) {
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
internal fun FolderTile(vm: AppViewModel, f: DocEntry) {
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
