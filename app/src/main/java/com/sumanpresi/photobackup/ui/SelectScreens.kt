package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.sumanpresi.photobackup.data.Album
import com.sumanpresi.photobackup.util.formatBytes

private fun Album.state(selected: Set<Long>): ToggleableState {
    val n = photos.count { it.id in selected }
    return when (n) { 0 -> ToggleableState.Off; photos.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
}

@Composable
private fun BackupBar(vm: AppViewModel) {
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val sel = vm.selectedPhotos()
            Text("${sel.size} selected · ${formatBytes(sel.sumOf { it.size })}", Modifier.weight(1f))
            Button(onClick = { vm.confirmBackup() }, enabled = sel.isNotEmpty()) { Text("Back up") }
        }
    }
}

/** Pick individual photos. On the inner screen the album list sits beside the grid. */
@Composable
fun SelectPhotosScreen(vm: AppViewModel) {
    val wide = LocalWide.current
    var albumPath by rememberSaveable { mutableStateOf<String?>(null) }
    val album = vm.albums.firstOrNull { it.relativePath == albumPath }
    val shown = album?.photos ?: vm.photos
    Scaffold(
        topBar = {
            AppBar("Choose photos", album?.name ?: "All photos", onBack = { vm.back() }) {
                TextButton(onClick = { vm.selected = vm.selected + shown.map { it.id } }) { Text("All") }
                TextButton(onClick = { vm.selected = vm.selected - shown.map { it.id }.toSet() }) { Text("None") }
            }
        },
        bottomBar = { BackupBar(vm) },
    ) { pad ->
        Row(Modifier.fillMaxSize().padding(pad)) {
            if (wide) {
                LazyColumn(Modifier.width(300.dp).fillMaxHeight()) {
                    item {
                        AlbumListItem("All photos", vm.photos.size, albumPath == null, null) { albumPath = null }
                    }
                    items(vm.albums, key = { it.relativePath }) { a ->
                        AlbumListItem(a.name, a.photos.size, albumPath == a.relativePath, a.state(vm.selected)) { albumPath = a.relativePath }
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                if (!wide) LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(albumPath == null, { albumPath = null }, { Text("All (${vm.photos.size})") }) }
                    items(vm.albums, key = { it.relativePath }) { a ->
                        FilterChip(albumPath == a.relativePath, { albumPath = a.relativePath }, { Text("${a.name} (${a.photos.size})") })
                    }
                }
                val gridState = remember(albumPath) { androidx.compose.foundation.lazy.grid.LazyGridState() }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (wide) 120.dp else 96.dp),
                    state = gridState,
                    contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (album != null) item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TriStateCheckbox(album.state(vm.selected), onClick = {
                                vm.setAlbumSelected(album, album.state(vm.selected) != ToggleableState.On)
                            })
                            Text("Whole album: ${album.relativePath}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    items(shown, key = { it.id }) { p ->
                        PhotoTile(p.uri, selected = p.id in vm.selected, onClick = { vm.toggle(p.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumListItem(name: String, count: Int, active: Boolean, state: ToggleableState?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text("$count photos") },
        trailingContent = { if (state != null && state != ToggleableState.Off) Text(if (state == ToggleableState.On) "✓ all" else "some") },
        colors = ListItemDefaults.colors(
            containerColor = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        ),
        modifier = Modifier.clickable(onClick = onClick),
    )
    HorizontalDivider()
}

/** Pick whole albums (folders), like the Albums tab of Samsung Gallery. */
@Composable
fun SelectAlbumsScreen(vm: AppViewModel) {
    Scaffold(
        topBar = {
            AppBar("Select albums", "${vm.albums.size} albums on this phone", onBack = { vm.back() }) {
                TextButton(onClick = { vm.selected = vm.photos.map { it.id }.toSet() }) { Text("All") }
                TextButton(onClick = { vm.selected = emptySet() }) { Text("None") }
            }
        },
        bottomBar = { BackupBar(vm) },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            state = rememberLazyGridState(),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
        ) {
            items(vm.albums, key = { it.relativePath }) { a ->
                val st = a.state(vm.selected)
                Card(Modifier.clickable { vm.setAlbumSelected(a, st != ToggleableState.On) }) {
                    Box {
                        AsyncImage(
                            model = Thumb(a.cover.uri, 400), contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                        )
                        TriStateCheckbox(
                            st, onClick = { vm.setAlbumSelected(a, st != ToggleableState.On) },
                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), RoundedCornerShape(50)),
                        )
                    }
                    Column(Modifier.padding(10.dp)) {
                        Text(a.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${a.photos.size} photos · ${formatBytes(a.totalBytes)}", style = MaterialTheme.typography.bodySmall)
                        Text(a.relativePath, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
