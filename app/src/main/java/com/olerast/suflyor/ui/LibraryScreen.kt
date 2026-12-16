package com.olerast.suflyor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.olerast.suflyor.App
import com.olerast.suflyor.R
import com.olerast.suflyor.data.ScriptRepository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    readiness: Readiness,
    query: String,
    onQueryChange: (String) -> Unit,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
    onFixReadiness: () -> Unit,
    onPickFile: () -> Unit,
    onPaste: () -> Unit,
    onWrite: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    scripts: List<ScriptRepository.Meta> = App.instance.scripts.items,
    currentId: String? = App.instance.scripts.currentId,
    wpm: Int = App.instance.settings.autoScrollWpm,
) {
    var showAdd by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val items = scripts.filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) }

    Box(Modifier.fillMaxSize().background(Palette.Bg)) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 120.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onSettings) {
                        Ic(R.drawable.ic_settings, stringResource(R.string.settings_title), tint = Palette.TextSecondary)
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Ic(R.drawable.ic_more, stringResource(R.string.library_cd_menu), tint = Palette.TextSecondary)
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            containerColor = Palette.SurfaceHigh,
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_backup_title)) },
                                leadingIcon = { Ic(R.drawable.ic_file, null, tint = Palette.TextSecondary, size = 20.dp) },
                                onClick = {
                                    showMenu = false
                                    onBackup()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_restore_title)) },
                                leadingIcon = { Ic(R.drawable.ic_replay, null, tint = Palette.TextSecondary, size = 20.dp) },
                                onClick = {
                                    showMenu = false
                                    onRestore()
                                },
                            )
                        }
                    }
                }
            }
            if (scripts.size > 1 || query.isNotEmpty()) item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth().heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp)).background(Palette.Surface).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ic(R.drawable.ic_search, null, tint = Palette.TextMuted, size = 20.dp)
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                stringResource(R.string.library_search_hint),
                                color = Palette.TextMuted,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { onQueryChange(it) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.Text),
                            cursorBrush = SolidColor(Palette.Accent),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp),
                        )
                    }
                }
            }
            items(items, key = { it.id }) { meta ->
                ScriptCard(meta, current = meta.id == currentId, wpm = wpm, onClick = { onOpen(meta.id) })
            }
            if (items.isEmpty() && query.isBlank()) {
                // No scripts at all: "Nothing found" would read like a failed search, so offer the first steps instead.
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Ic(R.drawable.ic_file, null, tint = Palette.Accent, size = 40.dp)
                        Text(stringResource(R.string.library_empty), style = MaterialTheme.typography.titleLarge)
                        Text(
                            stringResource(R.string.library_first_hint),
                            color = Palette.TextSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            } else if (items.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.library_search_empty),
                        color = Palette.TextMuted,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            if (!readiness.overlayVoice && query.isBlank()) {
                item { ReadinessBanner(readiness, onFixReadiness) }
            }
        }

        ActionButton(
            stringResource(R.string.library_cd_add),
            R.drawable.ic_plus,
            modifier = Modifier.align(Alignment.BottomCenter).background(Palette.Bg).navigationBarsPadding().padding(16.dp),
            primary = true,
            onClick = { showAdd = true },
        )
    }

    if (showAdd) {
        ModalBottomSheet(
            onDismissRequest = { showAdd = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Palette.Surface,
            contentColor = Palette.Text,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.library_add_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
                SheetAction(
                    R.drawable.ic_file,
                    stringResource(R.string.library_add_file),
                    stringResource(R.string.library_add_file_formats),
                ) {
                    showAdd = false
                    onPickFile()
                }
                SheetAction(
                    R.drawable.ic_paste,
                    stringResource(R.string.library_add_paste),
                    stringResource(R.string.library_add_paste_hint),
                ) {
                    showAdd = false
                    onPaste()
                }
                SheetAction(
                    R.drawable.ic_edit,
                    stringResource(R.string.library_add_write),
                    stringResource(R.string.library_add_write_hint),
                ) {
                    showAdd = false
                    onWrite()
                }
                SheetAction(
                    R.drawable.ic_replay,
                    stringResource(R.string.library_add_archive),
                    stringResource(R.string.library_add_archive_hint),
                ) {
                    showAdd = false
                    onRestore()
                }
            }
        }
    }
}

@Composable
private fun ScriptCard(meta: ScriptRepository.Meta, current: Boolean, wpm: Int, onClick: () -> Unit) {
    val secs = if (wpm > 0) (meta.words * 60 + wpm - 1) / wpm else 0
    Card(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (current) {
                StatusDot(Palette.Accent)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(meta.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${speechLangDisplayName(meta.language)} · ${wordsLabel(meta.words)} · \u2066≈${formatDuration(secs)}\u2069 · ${formatLabel(meta.format)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.TextSecondary,
                )
            }
            Ic(R.drawable.ic_chevron, null, tint = Palette.TextMuted, size = 20.dp)
        }
    }
}

@Composable
private fun SheetAction(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.SurfaceHigh).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ic(icon, null, tint = Palette.Accent)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary)
        }
    }
}

@Composable
private fun ReadinessBanner(readiness: Readiness, onSetup: () -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onSetup)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Palette.AccentSoft), contentAlignment = Alignment.Center) {
                Ic(R.drawable.ic_layers, null, tint = Palette.Accent, size = 22.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.library_setup_optional), style = MaterialTheme.typography.labelMedium)
                Text(
                    stringResource(R.string.intro_step_setup, readiness.doneCount, readiness.total),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.TextSecondary,
                )
            }
        }
    }
}
