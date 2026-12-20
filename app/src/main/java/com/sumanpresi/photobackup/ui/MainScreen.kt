package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.NavigationBarItem
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Round = RoundedCornerShape(14.dp)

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

internal data class NavItem(val tab: Tab, val label: String, val icon: ImageVector)

internal val navItems = listOf(
    NavItem(Tab.Gallery, "Gallery", Icons.Filled.PhotoLibrary),
    NavItem(Tab.Storage, "Drives", Icons.Filled.Usb),
    NavItem(Tab.Integrity, "Integrity", Icons.Filled.VerifiedUser),
)

internal fun AppViewModel.badgeFor(t: Tab): Int? = when (t) {
    Tab.Gallery -> photos.size.takeIf { it > 0 }
    Tab.Storage -> drives.size.takeIf { it > 0 }
    Tab.Integrity -> null
}

internal fun AppViewModel.select(t: Tab) {
    tab = t
    if (t == Tab.Storage) refreshDrives()
}

@Composable
internal fun BottomNav(vm: AppViewModel) {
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
internal fun NavRail(vm: AppViewModel) {
    androidx.compose.material3.NavigationRail(
        containerColor = Palette.Surface,
        modifier = Modifier.fillMaxHeight().statusBarsPadding(),
        header = {
            Box(
                Modifier.padding(top = 12.dp, bottom = 20.dp).size(48.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.SaveAlt, "Files & Images Backup", tint = Color.White, modifier = Modifier.size(26.dp)) }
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
internal fun NavIcon(icon: ImageVector, badge: Int?) {
    if (badge == null) Icon(icon, null)
    else androidx.compose.material3.BadgedBox(badge = {
        androidx.compose.material3.Badge(containerColor = Palette.CardHi, contentColor = Palette.Text) { Text(compact(badge)) }
    }) { Icon(icon, null) }
}

/** 6657 -> "6.6k" so badges stay small. */
internal fun compact(n: Int): String = if (n < 1000) "$n" else "%.1fk".format(n / 1000f).replace(".0k", "k")

internal fun count(n: Int): String = "%,d".format(n)

@Composable
internal fun TopBar(vm: AppViewModel) {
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
                "Files & Images Backup • ${deviceName()}",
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
internal fun StatusStrip(vm: AppViewModel) {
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
internal fun StripPill(icon: ImageVector, text: String, color: Color, bg: Color) {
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
internal fun DriveChip(vm: AppViewModel) {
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
internal fun IconOnly(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = Palette.TextDim, modifier = Modifier.size(22.dp)) }
}

// ---------------------------------------------------------------- Gallery tab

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
