package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.NamedBackups
import com.pokedaisy.app.companion.i18n.tr

/** One row of RESTORE BACKUP: the host's own [source] (a file), its [date] line, and the [name] the player gave it (null =
 *  one of the dated copies the app takes by itself). */
class LibraryBackup<T>(val source: T, val date: String, val name: String? = null)

/** What the player can do with a game's backups. [keep]'s null source: the save as it is now. */
class LibraryBackupActions<T>(
    val restore: (LibraryBackup<T>) -> Unit,
    val keep: (LibraryBackup<T>?, String) -> Unit,
    val rename: (LibraryBackup<T>, String) -> Unit,
    val delete: (LibraryBackup<T>) -> Unit,
)

private enum class BackupStep { LIST, BACKUP, NAME, DELETE }

/**
 * RESTORE BACKUP: a game's backups, the named ones first, and under the one picked what to do with it. The host reads the
 * list again after [LibraryBackupActions.keep] / rename / delete and hands it back in [backups]. [hasSave]: there's a save to
 * name a copy of now.
 */
@Composable
fun <T> LibraryBackupsDialog(
    backups: List<LibraryBackup<T>>, hasSave: Boolean, m: GbaTextMetrics, small: GbaTextMetrics,
    actions: LibraryBackupActions<T>, onDismiss: () -> Unit, startAt: LibraryBackup<T>? = null, naming: Boolean = false,
) {
    var picked by remember(backups) { mutableStateOf(startAt) }
    var step by remember(backups) {
        mutableStateOf(if (naming) BackupStep.NAME else if (startAt != null) BackupStep.BACKUP else BackupStep.LIST)
    }
    val b = picked
    when (step) {
        BackupStep.LIST -> {
            // Row -1: a copy of the save as it is now.
            val rows = (if (hasSave) listOf(-1) else emptyList()) + backups.indices
            OptionSelector(
                tr("RESTORE BACKUP"), rows, -2, { if (it < 0) tr("NAME A NEW BACKUP") else backups[it].name ?: backups[it].date }, m,
                onPick = { i ->
                    picked = backups.getOrNull(i)
                    step = if (i < 0) BackupStep.NAME else BackupStep.BACKUP
                },
                onDismiss = onDismiss,
                subtitle = { i ->
                    if (i < 0) tr("Your save as it is now, kept for good")
                    else backups[i].date.takeIf { backups[i].name != null }
                },
            )
        }
        BackupStep.BACKUP -> if (b != null) {
            val named = b.name != null
            OptionSelector(
                b.name ?: b.date, if (named) listOf(0, 1, 2) else listOf(0, 1), -1,
                { when (it) { 0 -> tr("RESTORE"); 1 -> if (named) tr("RENAME") else tr("KEEP WITH A NAME"); else -> tr("DELETE") } }, m,
                onPick = { when (it) { 0 -> actions.restore(b); 1 -> step = BackupStep.NAME; else -> step = BackupStep.DELETE } },
                onDismiss = { step = BackupStep.LIST },
                note = if (named) b.date else null,
                subtitle = {
                    when {
                        it == 0 -> tr("Make it the game's save again")
                        it == 1 && !named -> tr("Then it's never replaced by newer backups")
                        else -> null
                    }
                },
            )
        }
        BackupStep.NAME -> BackupNameDialog(
            if (b?.name != null) tr("RENAME") else tr("NAME THIS BACKUP"), b?.name.orEmpty(), b?.date, m, small,
            onDismiss = { step = if (b != null) BackupStep.BACKUP else BackupStep.LIST },
            onConfirm = { if (b?.name != null) actions.rename(b, it) else actions.keep(b, it) },
        )
        BackupStep.DELETE -> if (b != null) OptionConfirm(
            tr("DELETE BACKUP?"), tr("{0} ({1}) is deleted for good. The game's save stays as it is.", b.name.orEmpty(), b.date),
            tr("DELETE"), m, onConfirm = { actions.delete(b) }, onDismiss = { step = BackupStep.BACKUP },
        )
    }
}

/** A backup's name typed: only what a file name can hold gets in, since the file carries it. */
@Composable
private fun BackupNameDialog(
    title: String, current: String, date: String?, m: GbaTextMetrics, small: GbaTextMetrics,
    onDismiss: () -> Unit, onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(current) }
    val name = NamedBackups.cleaned(text)
    OptionOverlay(onDismiss, Modifier.widthIn(max = 520.dp)) {
        Column {
            OptionTitleWindow(title, m)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column {
                    GbaText(
                        date ?: tr("Your save as it is now, kept for good"),
                        OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
                        modifier = Modifier.padding(horizontal = m.u * 8, vertical = m.u * 2),
                    )
                    OptionTextField(text, { text = NamedBackups.typed(it) }, small, Modifier.padding(horizontal = m.u * 8, vertical = m.u * 2),
                        placeholder = tr("Before the last gym"), typeAtOnce = true)
                    OptionLine(tr("SAVE"), null, selected = false, m, enabled = name.isNotEmpty(),
                        subtitle = if (name.isEmpty()) tr("Type a name first") else null) { onConfirm(name) }
                    OptionLine(tr("CANCEL"), null, selected = true, m, height = m.rowHeight * 1.3f, onClick = onDismiss)
                }
            }
        }
    }
}
