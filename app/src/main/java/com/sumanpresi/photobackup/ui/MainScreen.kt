package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.foundation.layout.widthIn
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

/**
 * Home. Navigation follows the Fold: a bottom bar on the cover screen (thumb reach) and a side
 * rail on the unfolded inner screen. The gallery opens with a status card that answers
 * "is everything safe?" and offers one big button for the usual job: back up what's new.
 */
@Composable
fun MainScreen(vm: AppViewModel, onAllowAll: () -> Unit) {
    val wide = LocalWide.current
    val content: @Composable () -> Unit = {
        when (vm.tab) {
            Tab.Gallery -> GalleryTab(vm, wide, onAllowAll)
            Tab.Storage -> StorageTab(vm, wide)
            Tab.Integrity -> IntegrityTab(vm, wide)
        }
    }
    val bottomBars: @Composable () -> Unit = {
        if (vm.tab == Tab.Gallery && vm.selected.isNotEmpty()) SelectionBar(vm) else RunningBar(vm)
    }
    BackHandler(enabled = vm.selectionMode && vm.popupIndex < 0) { vm.doneSelecting() }
    BackHandler(enabled = vm.popupIndex >= 0) { vm.closePopup() }
    Box(Modifier.fillMaxSize()) {
    if (wide) {
        Row(Modifier.fillMaxSize().background(Palette.Bg)) {
            NavRail(vm)
            VerticalDivider(color = Palette.Border)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                TopBar(vm)
                Box(Modifier.weight(1f)) { content() }
                bottomBars()
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    } else {
        Column(Modifier.fillMaxSize().background(Palette.Bg)) {
            TopBar(vm)
            Box(Modifier.weight(1f)) { content() }
            bottomBars()
            BottomNav(vm)
        }
    }
    FloatingViewer(vm)
    }
}

private data class NavItem(val tab: Tab, val label: String, val icon: ImageVector)

private val navItems = listOf(
    NavItem(Tab.Gallery, "Gallery", Icons.Filled.PhotoLibrary),
    NavItem(Tab.Storage, "Drives", Icons.Filled.Usb),
    NavItem(Tab.Integrity, "Integrity", Icons.Filled.VerifiedUser),
)

private fun AppViewModel.badgeFor(t: Tab): Int? = when (t) {
    Tab.Gallery -> photos.size.takeIf { it > 0 }
    Tab.Storage -> drives.size.takeIf { it > 0 }
    Tab.Integrity -> null
}

private fun AppViewModel.select(t: Tab) {
    tab = t
    if (t == Tab.Storage) refreshDrives()
}

@Composable
private fun BottomNav(vm: AppViewModel) {
    androidx.compose.material3.NavigationBar(containerColor = Palette.Surface, tonalElevation = 0.dp) {
        navItems.forEach { item ->
            NavigationBarItem(
                selected = vm.tab == item.tab,
                onClick = { vm.select(item.tab) },
                icon = { NavIcon(item.icon, vm.badgeFor(item.tab)) },
                label = { Text(item.label, maxLines = 1) },
                colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                    selectedIconColor = Color.White, selectedTextColor = Palette.Text,
                    indicatorColor = Palette.Primary, unselectedIconColor = Palette.TextDim, unselectedTextColor = Palette.TextDim,
                ),
            )
        }
    }
}

@Composable
private fun NavRail(vm: AppViewModel) {
    androidx.compose.material3.NavigationRail(
        containerColor = Palette.Surface,
        modifier = Modifier.fillMaxHeight().statusBarsPadding(),
        header = {
            Box(
                Modifier.padding(top = 12.dp, bottom = 20.dp).size(48.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.SaveAlt, "Photo Backup", tint = Color.White, modifier = Modifier.size(26.dp)) }
        },
    ) {
        navItems.forEach { item ->
            androidx.compose.material3.NavigationRailItem(
                selected = vm.tab == item.tab,
                onClick = { vm.select(item.tab) },
                icon = { NavIcon(item.icon, vm.badgeFor(item.tab)) },
                label = { Text(item.label, maxLines = 1) },
                modifier = Modifier.padding(vertical = 4.dp),
                colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                    selectedIconColor = Color.White, selectedTextColor = Palette.Text,
                    indicatorColor = Palette.Primary, unselectedIconColor = Palette.TextDim, unselectedTextColor = Palette.TextDim,
                ),
            )
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.padding(bottom = 16.dp).size(44.dp).clip(CircleShape).background(Palette.Card)
                .clickable { vm.refreshDrives(); vm.rescan() },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Refresh, "Refresh", tint = Palette.TextDim) }
    }
}

@Composable
private fun NavIcon(icon: ImageVector, badge: Int?) {
    if (badge == null) Icon(icon, null)
    else androidx.compose.material3.BadgedBox(badge = {
        androidx.compose.material3.Badge(containerColor = Palette.CardHi, contentColor = Palette.Text) { Text(compact(badge)) }
    }) { Icon(icon, null) }
}

/** 6657 -> "6.6k" so badges stay small. */
private fun compact(n: Int): String = if (n < 1000) "$n" else "%.1fk".format(n / 1000f).replace(".0k", "k")

private fun count(n: Int): String = "%,d".format(n)

@Composable
private fun TopBar(vm: AppViewModel) {
    val wide = LocalWide.current
    Column(Modifier.fillMaxWidth().background(Palette.Bg).statusBarsPadding()) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                when (vm.tab) { Tab.Gallery -> "Gallery"; Tab.Storage -> "Drives"; Tab.Integrity -> "Integrity & Logs" },
                color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 1,
            )
            Text(
                "photo-backup • ${deviceName()}",
                color = Palette.TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        DriveChip(vm)
        if (!wide) {
            Spacer(Modifier.width(4.dp))
            IconOnly(Icons.Filled.Refresh, "Refresh") { vm.refreshDrives(); vm.rescan() }
        }
    }
    StatusStrip(vm)
    }
}

/** Always-visible promises and status: Samsung Gallery only, Google Photos untouched, drives, battery. */
@Composable
private fun StatusStrip(vm: AppViewModel) {
    val ctx = LocalContext.current
    val battery by produceState(-1) {
        val bm = ctx.getSystemService(android.content.Context.BATTERY_SERVICE) as android.os.BatteryManager
        while (true) {
            value = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            kotlinx.coroutines.delay(60_000)
        }
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StripPill(Icons.Filled.Shield, "Samsung Gallery Only • Google Photos Untouched", Palette.Green, Palette.GreenBg)
        val n = vm.drives.size
        StripPill(Icons.Filled.Usb, if (n == 1) "1 USB Drive" else "$n USB Drives", if (n > 0) Palette.Accent else Palette.TextDim, Palette.Card)
        if (battery in 0..100) {
            StripPill(Icons.Filled.BatteryStd, "$battery%", if (battery <= 15) Palette.Red else Palette.Text, Palette.Card)
        }
    }
}

@Composable
private fun StripPill(icon: ImageVector, text: String, color: Color, bg: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(bg).border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Shows at a glance whether a drive is plugged in; tapping opens Drives. */
@Composable
private fun DriveChip(vm: AppViewModel) {
    val n = vm.drives.size
    val on = n > 0
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (on) Palette.GreenBg else Palette.Card)
            .border(1.dp, if (on) Palette.Green.copy(alpha = 0.4f) else Palette.Border, RoundedCornerShape(50))
            .clickable { vm.select(Tab.Storage) }.padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Usb, null, tint = if (on) Palette.Green else Palette.TextDim, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            when { n == 0 -> "No drive"; n == 1 -> vm.drives[0].label; else -> "$n drives" },
            color = if (on) Palette.Green else Palette.TextDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp),
        )
    }
}

@Composable
private fun IconOnly(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = Palette.TextDim, modifier = Modifier.size(22.dp)) }
}

// ---------------------------------------------------------------- Gallery tab

@Composable
private fun GalleryTab(vm: AppViewModel, wide: Boolean, onAllowAll: () -> Unit) {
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
private fun StatusCard(vm: AppViewModel, onAllowAll: () -> Unit) {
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
private fun BigStat(value: String, label: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x33000000)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1)
        Text(label, color = Palette.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PartialAccessBanner(onAllowAll: () -> Unit) {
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
private fun AlbumStrip(vm: AppViewModel) {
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
private fun AlbumChip(album: Album?, label: String, n: Int, active: Boolean, onClick: () -> Unit) {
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

private fun Album.state(selected: Set<Long>): ToggleableState {
    val n = photos.count { it.id in selected }
    return when (n) { 0 -> ToggleableState.Off; photos.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
}

/** One album row: cover picture, folder name, its path, count, tick box. [album] null = "All photos". */
@Composable
private fun LibraryRow(album: Album?, vm: AppViewModel) {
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

private val monthFmt = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy")

private fun monthOf(p: LocalPhoto): String =
    if (p.dateTaken <= 0) "Date unknown"
    else java.time.Instant.ofEpochMilli(p.dateTaken).atZone(java.time.ZoneId.systemDefault()).format(monthFmt)

/** Photos grouped by month with a "select month" toggle, like Samsung Gallery's timeline. */
@Composable
private fun PhotoGrid(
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
private fun SelectDot(on: Boolean, onClick: () -> Unit) {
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

private val Pink = Color(0xFFF472B6)

/** Small round button drawn over a thumbnail (pop-up, favourite). */
@Composable
private fun OverlayButton(icon: ImageVector, desc: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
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
private fun PhotoTile(p: LocalPhoto, selected: Boolean, saved: Boolean, a: TileActions) {
    val pad by androidx.compose.animation.core.animateDpAsState(if (selected && a.selecting) 8.dp else 0.dp, label = "sel")
    Box(
        Modifier.aspectRatio(1f).background(if (selected && a.selecting) Color(0xFF15233F) else Color.Transparent)
            .combinedClickable(onClick = a.onClick, onLongClick = a.onLongClick),
    ) {
        AsyncImage(
            Thumb(p.uri, 256), p.name, contentScale = ContentScale.Crop,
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
private fun SavedBadge(modifier: Modifier) {
    Box(modifier.size(20.dp).clip(CircleShape).background(Palette.Green), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.CloudDone, "On drive", tint = Color(0xFF06281C), modifier = Modifier.size(13.dp))
    }
}

/** Details view: picture, file name, album folder and size. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCard(p: LocalPhoto, selected: Boolean, saved: Boolean, a: TileActions) {
    val hi = selected && a.selecting
    Column(
        Modifier.clip(Round).background(Palette.Card)
            .border(if (hi) 2.dp else 1.dp, if (hi) Palette.Primary else Palette.Border, Round)
            .combinedClickable(onClick = a.onClick, onLongClick = a.onLongClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.35f)) {
            AsyncImage(Thumb(p.uri, 400), p.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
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

/** Normal mode header: what is shown, how to use it, Select, Favourites and the view switch. */
@Composable
private fun GridHeader(vm: AppViewModel, album: Album?, shown: List<LocalPhoto>, dense: Boolean) {
    Column(Modifier.padding(top = 10.dp, bottom = 4.dp)) {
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
            IconOnly(if (dense) Icons.Filled.ViewAgenda else Icons.Filled.GridView, if (dense) "Show details" else "Show grid") {
                vm.denseGrid = !vm.denseGrid
            }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderChip(Icons.Filled.Checklist, "Selection Options", Palette.Accent, false) { vm.startSelecting() }
            val favN = vm.favorites.size
            HeaderChip(
                if (vm.showFavorites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                "Favourites" + if (favN > 0) " ($favN)" else "", Pink, vm.showFavorites,
            ) { vm.showFavorites = !vm.showFavorites }
        }
        Text(
            if (vm.showFavorites && shown.isEmpty()) "No favourites here yet. Tap the heart on any photo to add it."
            else "Tap any photo to view it, or tap Selection Options to choose photos to back up.",
            color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Selection mode header: count chip, Select All, Clear, Done Selecting, Back Up Selected. */
@Composable
private fun SelectionHeader(vm: AppViewModel, shown: List<LocalPhoto>) {
    val n = vm.selected.size
    Column(
        Modifier.padding(top = 10.dp, bottom = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF15233F)).border(1.dp, Palette.Primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${count(n)} selected", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.Primary).padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "Tap photos or tick albums to choose", Modifier.weight(1f), color = Palette.TextDim, fontSize = 12.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val all = shown.isNotEmpty() && shown.all { it.id in vm.selected }
            HeaderChip(Icons.Filled.SelectAll, if (all) "Unselect All" else "Select All", Palette.Accent, false) {
                vm.setSelected(shown.map { it.id }, !all)
            }
            HeaderChip(Icons.Filled.Check, "Done Selecting", Palette.Text, false) { vm.doneSelecting() }
            if (n > 0) HeaderChip(Icons.Filled.Refresh, "Clear", Palette.TextDim, false) { vm.selected = emptySet() }
            if (n > 0) HeaderChip(Icons.Filled.Backup, "Back Up Selected", Palette.Green, true) { vm.confirmBackup() }
        }
    }
}

@Composable
private fun HeaderChip(icon: ImageVector, text: String, color: Color, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (active) color.copy(alpha = 0.18f) else Palette.Card)
            .border(1.dp, if (active) color else Palette.Border, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = if (active) color else Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Floating bar while photos are selected: count, size, clear, and the main action. */
@Composable
private fun SelectionBar(vm: AppViewModel) {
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
        Button(
            onClick = { vm.confirmBackup() }, enabled = !vm.workRunning,
            shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Palette.Primary),
        ) {
            Icon(Icons.Filled.Backup, null); Spacer(Modifier.width(8.dp)); Text("Back Up Selected", fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun RunningBar(vm: AppViewModel) {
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
