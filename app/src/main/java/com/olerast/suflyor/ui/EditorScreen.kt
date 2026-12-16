package com.olerast.suflyor.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.olerast.suflyor.EditorDraft
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import com.olerast.suflyor.App
import com.olerast.suflyor.R
import com.olerast.suflyor.doc.MarkdownImporter
import com.olerast.suflyor.doc.Paragraph
import com.olerast.suflyor.doc.ScriptDocument
import com.olerast.suflyor.script.ScriptLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Plain-text editor. Formatting is Markdown-light: **bold**, # heading, [note that is not read]. */
@Composable
internal fun EditorScreen(
    draft: EditorDraft?,
    onDraft: (EditorDraft?) -> Unit,
    onKeepDraft: () -> Unit,
    isNew: Boolean,
    initialTitle: String,
    initialText: String,
    /** The script's own speech language, so the count follows the same word rules as the saved script. */
    speechLang: String? = null,
    saving: Boolean = false,
    wpm: Int = App.instance.settings.autoScrollWpm,
    onCancel: () -> Unit,
    onSave: (title: String, text: String) -> Unit,
) {
    // Saveable: typed text survives the app being killed in the background.
    var title by remember { mutableStateOf(draft?.title ?: initialTitle) }
    var text by remember { mutableStateOf(draft?.text ?: initialText) }
    fun changed() {
        onDraft(if (title == initialTitle && text == initialText) null else EditorDraft(title, text))
    }
    var confirmDiscard by remember { mutableStateOf(false) }
    val requestCancel = {
        if (!saving) {
            if (title != initialTitle || text != initialText) confirmDiscard = true else onCancel()
        }
    }
    BackHandler { requestCancel() }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(stringResource(R.string.editor_discard_message)) },
            confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.editor_discard_action)) } },
            dismissButton = {
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    TextButton(onClick = onKeepDraft) { Text(stringResource(R.string.editor_keep_draft)) }
                    TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.common_cancel)) }
                }
            },
        )
    }
    val canSave = !saving && text.isNotBlank()
    val untitled = stringResource(R.string.common_untitled)
    // Live length of the take: counted like the saved script, off the main thread, after typing pauses.
    var words by remember { mutableIntStateOf(-1) }
    if (!androidx.compose.ui.platform.LocalInspectionMode.current) LaunchedEffect(text) {
        delay(300)
        words = withContext(Dispatchers.Default) { countSpokenWords(text, speechLang) }
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        TopBar(stringResource(if (isNew) R.string.editor_title_new else R.string.editor_title_edit), onBack = requestCancel) {
            TextButton(enabled = canSave, onClick = { onSave(title.ifBlank { untitled }, text) }) {
                Text(
                    stringResource(R.string.editor_action_done),
                    color = if (canSave) Palette.Accent else Palette.TextMuted,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Box(contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                if (title.isEmpty()) {
                    Text(
                        stringResource(R.string.editor_hint_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = Palette.TextMuted,
                    )
                }
                BasicTextField(
                    value = title,
                    readOnly = saving,
                    onValueChange = { title = it.replace('\n', ' ').replace('\r', ' '); changed() },
                    textStyle = MaterialTheme.typography.headlineSmall.copy(color = Palette.Text),
                    cursorBrush = SolidColor(Palette.Accent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp),
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp), color = Palette.Outline)
            Box {
                if (text.isEmpty()) {
                    Text(
                        stringResource(R.string.editor_hint_text),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 32.sp),
                        color = Palette.TextMuted,
                    )
                }
                BasicTextField(
                    value = text,
                    readOnly = saving,
                    onValueChange = { text = it; changed() },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.Text, fontSize = 18.sp, lineHeight = 32.sp),
                    cursorBrush = SolidColor(Palette.Accent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp),
                )
            }
            Text(
                stringResource(R.string.editor_syntax_help),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextMuted,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        if (words >= 0) {
            Text(
                stringResource(
                    R.string.editor_stats,
                    pluralStringResource(R.plurals.words_count, words, words),
                    formatDuration(if (wpm > 0) (words * 60 + wpm - 1) / wpm else 0),
                    wpm,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = Palette.TextSecondary,
                modifier = Modifier.fillMaxWidth().background(Palette.Surface).padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
}

/** Words that will be read aloud, with the rules of the script's speech language (headings and [notes] don't count). */
private fun countSpokenWords(text: String, speechLang: String?): Int {
    if (text.isBlank()) return 0
    val doc = MarkdownImporter.parse(text, "").copy(speechLang = speechLang)
    val lang = App.instance.settings.speechLangFor(doc)
    return ScriptLayout.build(doc, phraseMode = false, lang = lang).spokenWords
}

/** Turns a document back into the editor's Markdown-light text. */
fun ScriptDocument.toEditableText(): String = paragraphs.joinToString("\n\n") { p ->
    when (p.kind) {
        Paragraph.Kind.HEADING -> "# ${p.text}"
        Paragraph.Kind.BODY -> buildString {
            var last = 0
            for (r in p.emphasis.sortedBy { it.first }) {
                if (r.first < last || r.last >= p.text.length) continue
                append(p.text, last, r.first)
                append("**").append(p.text, r.first, r.last + 1).append("**")
                last = r.last + 1
            }
            append(p.text, last, p.text.length)
        }
    }
}
