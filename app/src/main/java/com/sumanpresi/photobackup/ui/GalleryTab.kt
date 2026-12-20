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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.sumanpresi.photobackup.data.Album

/* The Phone Gallery tab: status card, album list and album strip. */

@Composable
internal fun GalleryTab(vm: AppViewModel, wide: Boolean, onAllowAll: () -> Unit) {
    val album = vm.albums.firstOrNull { it.relativePath == vm.albumFilter }
    val base = album?.photos ?: vm.photos
    val shown = if (vm.showFavorites) base.filter { it.key in vm.favorites } else base
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.width(320.dp).fillMaxHeight(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
                item { SectionLabel("Albums") }
                item { LibraryRow(null, vm) }
                items(vm.albums, key = { it.relativePath }) { LibraryRow(it, vm) }
            }
            VerticalDivider(color = Palette.Border)
            PhotoGrid(vm, album, shown, Modifier.weight(1f), tileMin = 118) {
                item(span = { GridItemSpan(maxLineSpan) }) { StatusCard(vm, onAllowAll) }
            }
        }
    } else {
        PhotoGrid(vm, album, shown, Modifier.fillMaxSize(), tileMin = 100) {
            item(span = { GridItemSpan(maxLineSpan) }) { StatusCard(vm, onAllowAll) }
            item(span = { GridItemSpan(maxLineSpan) }) { AlbumStrip(vm) }
            if (vm.albumsFirst) {
                items(vm.albums, key = { "lib:" + it.relativePath }, span = { GridItemSpan(maxLineSpan) }) { LibraryRow(it, vm) }
            }
        }
    }
}

/**
 * The first thing on screen: how many photos there are, how many are already on a drive, and
 * one clear next step.
 */
@Composable
internal fun StatusCard(vm: AppViewModel, onAllowAll: () -> Unit) {
    val total = vm.photos.size
    val hasIndex = vm.backedUpOnDrive.isNotEmpty()
    val newCount = if (hasIndex) vm.photos.count { it.key !in vm.backedUpKeys } else total
    val onDrive = total - newCount
    val driveIn = vm.drives.isNotEmpty()
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(shape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF16233F), Color(0xFF121826))))
            .border(1.dp, Palette.Primary.copy(alpha = 0.35f), shape).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (vm.scanning && total == 0) {
            Text("Looking for photos…", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            LinearProgressIndicator(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)))
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigStat(count(total), "on phone", Palette.Text, Modifier.weight(1f))
            BigStat(if (hasIndex) count(onDrive) else "–", "on drive", Palette.Green, Modifier.weight(1f))
            BigStat(if (hasIndex) count(newCount) else "–", "not backed up", if (newCount > 0) Palette.Amber else Palette.Green, Modifier.weight(1f))
        }
        if (hasIndex && total > 0) {
            LinearProgressIndicator(
                progress = { onDrive.toFloat() / total },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                color = Palette.Green, trackColor = Palette.CardHi,
            )
        }
        when {
            vm.workRunning -> Text("A backup is running. You can keep using your phone.", color = Palette.Accent, fontSize = 14.sp)
            !driveIn -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Usb, null, tint = Palette.Accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Plug in a USB drive or SSD to back up. Until then you can pick photos below.", color = Palette.TextDim, fontSize = 14.sp)
            }
            hasIndex && newCount == 0 -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Check, null, tint = Palette.Green, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Everything is backed up on the connected drive.", color = Palette.Green, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            else -> Button(
                onClick = { vm.backUpNew() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Primary),
            ) {
                Icon(Icons.Filled.Backup, null)
                Spacer(Modifier.width(10.dp))
                Text(
                    if (hasIndex) "Back up ${count(newCount)} new photos" else "Back up all ${count(total)} photos",
                    fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Or tap photos, days or albums below to choose.",
                Modifier.weight(1f), color = Palette.TextDim, fontSize = 13.sp,
            )
            TextButton(onClick = { vm.startBackupFlow() }) { Text("Options", color = Palette.Accent) }
        }
        if (vm.partialAccess) PartialAccessBanner(onAllowAll)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.VerifiedUser, null, tint = Palette.Green.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("Samsung Gallery only • Google Photos never touched", color = Palette.TextDim, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun BigStat(value: String, label: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x33000000)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1)
        Text(label, color = Palette.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun PartialAccessBanner(onAllowAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Round).background(Palette.AmberBg).padding(12.dp),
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
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Cover screen: albums as a swipeable strip of chips instead of a long list. */
@Composable
internal fun AlbumStrip(vm: AppViewModel) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
        item {
            AlbumChip(null, "All", vm.photos.size, vm.albumFilter == null && !vm.albumsFirst) { vm.albumFilter = null; vm.albumsFirst = false }
        }
        item {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (vm.albumsFirst) Palette.Primary else Palette.Card)
                    .border(1.dp, Palette.Border, RoundedCornerShape(50)).clickable { vm.albumsFirst = !vm.albumsFirst }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Layers, null, tint = if (vm.albumsFirst) Color.White else Palette.Accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pick albums", color = if (vm.albumsFirst) Color.White else Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        items(vm.albums, key = { "chip:" + it.relativePath }) { a ->
            AlbumChip(a, a.relativePath.substringAfterLast('/'), a.photos.size, vm.albumFilter == a.relativePath) {
                vm.albumFilter = a.relativePath; vm.albumsFirst = false
            }
        }
    }
}

@Composable
internal fun AlbumChip(album: Album?, label: String, n: Int, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (active) Palette.Primary else Palette.Card)
            .border(1.dp, if (active) Palette.Primary else Palette.Border, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (album != null) {
            AsyncImage(Thumb(album.cover.uri, 96), null, contentScale = ContentScale.Crop, modifier = Modifier.size(30.dp).clip(CircleShape))
        } else {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Palette.CardHi), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PhotoLibrary, null, tint = Palette.Accent, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (active) Color.White else Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text(count(n), color = if (active) Color.White.copy(alpha = 0.8f) else Palette.TextDim, fontSize = 12.sp)
    }
}

internal fun Album.state(selected: Set<Long>): ToggleableState {
    val n = photos.count { it.id in selected }
    return when (n) { 0 -> ToggleableState.Off; photos.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
}

/** One album row: cover picture, folder name, its path, count, tick box. [album] null = "All photos". */
@Composable
internal fun LibraryRow(album: Album?, vm: AppViewModel) {
    val active = vm.albumFilter == album?.relativePath
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
            .background(if (active) Color(0xFF15233F) else Color.Transparent)
            .then(if (active) Modifier.border(1.dp, Palette.Primary.copy(alpha = 0.55f), RoundedCornerShape(14.dp)) else Modifier)
            .clickable { vm.albumFilter = album?.relativePath }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (album == null) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Palette.CardHi), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Layers, null, tint = Palette.Accent)
            }
        } else {
            AsyncImage(Thumb(album.cover.uri, 128), null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                album?.relativePath?.substringAfterLast('/') ?: "All photos",
                color = if (active) Palette.Accent else Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (album == null) "${count(vm.photos.size)} photos" else "${count(album.photos.size)} • ${album.relativePath}",
                color = Palette.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (album != null && vm.selectionMode) {
            val st = album.state(vm.selected)
            TriStateCheckbox(
                st, onClick = { vm.setAlbumSelected(album, st != ToggleableState.On) },
                colors = CheckboxDefaults.colors(checkedColor = Palette.Primary, uncheckedColor = Palette.TextDim),
            )
        }
    }
}
