package dev.waadarsh.pocketfin.ui

import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView

enum class RepairPage { SCANNING, LIST, RUNNING, DONE }

/** A file that needs repair. [key] is its path. */
data class RepairRow(val key: String, val name: String, val detail: String, val checked: Boolean)

/** What the MKV repair screen shows. */
class RepairUi {
    var page by mutableStateOf(RepairPage.SCANNING)
    var message by mutableStateOf("")
    var summary by mutableStateOf("")
    var rows by mutableStateOf(emptyList<RepairRow>())
    var selectedCount by mutableIntStateOf(0)
    /** Files left alone while listing, problems once done. */
    var lines by mutableStateOf(emptyList<String>())
    var percent by mutableIntStateOf(0)
    var progressTitle by mutableStateOf("")
    var progressDetail by mutableStateOf("")
    var cancelling by mutableStateOf(false)
}

interface RepairActions {
    fun close()
    fun scan()
    fun setChecked(path: String, on: Boolean)
    fun repair()
    fun cancel()
    fun done()
}

object RepairViews {
    @JvmStatic
    fun repair(context: Context, ui: RepairUi, actions: RepairActions): View =
        ComposeView(context).apply {
            setContent { PocketfinTheme(systemIsDark()) { RepairScreen(ui, actions) } }
        }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RepairScreen(ui: RepairUi, actions: RepairActions, modifier: Modifier = Modifier) {
    ScrollingScreen(modifier) {
        ScreenHeader("Repair MKV seeking", "Rewrites the file's index. Picture and sound stay as they are.", actions::close)
        if (ui.message.isNotEmpty()) Muted(ui.message)
        when (ui.page) {
            RepairPage.SCANNING -> Muted("Checking your MKV files…")
            RepairPage.LIST -> ListPage(ui, actions)
            RepairPage.RUNNING -> SectionCard {
                LinearWavyProgressIndicator(progress = { ui.percent / 100f }, Modifier.fillMaxWidth())
                Text("${ui.progressTitle} · ${ui.percent}%")
                Muted(ui.progressDetail)
                Muted("You can leave this screen. The repair carries on.")
                OutlinedButton(actions::cancel, Modifier.fillMaxWidth(), enabled = !ui.cancelling) {
                    Text(if (ui.cancelling) "Cancelling…" else "Cancel")
                }
            }
            RepairPage.DONE -> {
                Text(ui.summary)
                if (ui.lines.isNotEmpty()) SectionCard { ui.lines.forEach { Muted(it) } }
                Button(actions::done, Modifier.fillMaxWidth()) { Text("Done") }
            }
        }
    }
}

@Composable
private fun ListPage(ui: RepairUi, actions: RepairActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Dimens.m)) {
        if (ui.summary.isNotEmpty()) Text(ui.summary)
        if (ui.rows.isNotEmpty()) {
            SectionCard {
                ui.rows.forEach { row ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(row.checked, onCheckedChange = { actions.setChecked(row.key, it) })
                        Column(Modifier.weight(1f)) {
                            Text(row.name)
                            Muted(row.detail)
                        }
                    }
                }
            }
            Muted(
                "Each file is copied, checked, and only then put in place of the original. " +
                    "If anything goes wrong, the original stays as it was.",
            )
            Button(actions::repair, Modifier.fillMaxWidth(), enabled = ui.selectedCount > 0) {
                Text(if (ui.selectedCount == 1) "Repair 1 file" else "Repair ${ui.selectedCount} files")
            }
        }
        if (ui.lines.isNotEmpty()) {
            SectionCard {
                Text("Left alone")
                ui.lines.forEach { Muted(it) }
            }
        }
        OutlinedButton(actions::scan, Modifier.fillMaxWidth()) { Text("Check again") }
    }
}
