@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** What can be asked of a device that is playing. */
enum class PlayAction { PAUSE, RESUME, STOP, MESSAGE }

/** The buttons under something that is playing, or why there are none. */
@Composable
internal fun PlayingControls(row: PlayingRow, onAction: (PlayAction) -> Unit, modifier: Modifier = Modifier) {
    if (!row.controllable) {
        Text(
            "This device cannot be paused or stopped from here.",
            modifier,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (!row.controllable && !row.takesMessages) return
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        if (row.controllable) {
            val toggle = if (row.paused) PlayAction.RESUME else PlayAction.PAUSE
            KindButton(if (row.paused) "Resume" else "Pause", ButtonKind.PRIMARY, true, { onAction(toggle) })
            KindButton("Stop", ButtonKind.RED, true, { onAction(PlayAction.STOP) })
        }
        if (row.takesMessages) KindButton("Message", ButtonKind.TONAL, true, { onAction(PlayAction.MESSAGE) })
    }
}
