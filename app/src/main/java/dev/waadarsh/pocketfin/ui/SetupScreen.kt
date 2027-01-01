package dev.waadarsh.pocketfin.ui

import android.content.Context
import android.view.View
import dev.waadarsh.pocketfin.RuntimeVersions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import dev.waadarsh.pocketfin.R
import io.github.waadarsh.expressivecharts.Step
import io.github.waadarsh.expressivecharts.Stepper
import io.github.waadarsh.expressivecharts.StepperOrientation

object SetupViews {
    @JvmStatic
    fun setup(context: Context, home: HomeUi, ui: SetupUi, permissions: SettingsUi, actions: SetupActions): View =
        ComposeView(context).apply {
            setContent { PocketfinTheme(home.dark) { SetupScreen(ui, permissions.permissions, actions) } }
        }
}

/** The stages the bootstrapper itself reports, in order. */
private fun steps(jellyfin: String) = listOf(
    Step("Preparing the runtime"),
    // Before it is unpacked there is no installed version to name
    Step(
        "Extracting Jellyfin${if (jellyfin == RuntimeVersions.UNKNOWN) "" else " $jellyfin"}, .NET and FFmpeg",
        "Unpacked from inside the app",
    ),
    Step("Setting permissions and system libraries"),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SetupScreen(ui: SetupUi, permissions: Permissions?, actions: SetupActions, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxSize()) {
        Box(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = Dimens.contentMax).fillMaxWidth().padding(Dimens.l),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Dimens.m),
            ) {
                Icon(
                    painterResource(R.drawable.ic_pocketfin_logo),
                    contentDescription = null,
                    modifier = Modifier.padding(top = Dimens.xl).size(Dimens.statusBadge),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text("Pocketfin setup", style = MaterialTheme.typography.headlineMediumEmphasized)
                // Once installed, the card below says it
                if (!ui.installed) {
                    Text(
                        ui.detail,
                        color = toneColor(ui.detailTone),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                if (ui.installed) InstalledCard() else Progress(ui)
                SectionCard {
                    Text("System and port check", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(ui.preflight, style = MaterialTheme.typography.bodyMedium)
                }
                PermissionCard(permissions, actions)
                // Once installed, the Activity tab is where the log is read
                if (ui.log.isNotEmpty() && !ui.installed) LogCard(ui.log)
                if (!ui.installed && !ui.failed) {
                    Text(
                        "Keep Pocketfin open while the runtime unpacks. This only happens once.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                val wide = Modifier.fillMaxWidth().heightIn(min = Dimens.button)
                if (ui.dismissVisible) {
                    Button(actions::dismissSetup, wide) { Text(if (ui.installed) "Close" else "Continue to Pocketfin") }
                }
                if (ui.failed) {
                    Button(actions::retryFailedSetup, wide) { Text("Retry setup") }
                    OutlinedButton(actions::reinstallRuntime, wide) { Text("Clean reinstall") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Progress(ui: SetupUi, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Installing", Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized)
            Text(
                if (ui.failed) "Failed" else "${ui.percent}%",
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = toneColor(if (ui.failed) Tone.BAD else Tone.ACCENT),
            )
        }
        LinearWavyProgressIndicator(progress = { ui.percent / 100f }, Modifier.fillMaxWidth())
        Stepper(steps(RuntimeVersions.current.jellyfin), ui.step, orientation = StepperOrientation.Vertical)
    }
}

/** One finished thing: the stages only matter while they are running. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InstalledCard(modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = Dimens.m),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Dimens.m),
        ) {
            Surface(
                Modifier.size(Dimens.successBadge),
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(Dimens.successGlyph))
                }
            }
            Text("Installed", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                "Jellyfin, .NET and FFmpeg are unpacked and ready.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LogCard(log: String, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text("Log", style = MaterialTheme.typography.titleMediumEmphasized)
        Text(
            log,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PermissionCard(permissions: Permissions?, actions: SetupActions, modifier: Modifier = Modifier) {
    val state = permissions ?: return
    SectionCard(modifier) {
        Text("Permissions", style = MaterialTheme.typography.titleMedium)
        Text(
            "Allow these so streaming continues in the background and external drives can be read.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SetupPermission(
            "All files and media access", "Internal and external media drives",
            if (state.storage) "Granted" else "Required", if (state.storage) Tone.GOOD else Tone.BAD,
            actions::requestSetupStorage,
        )
        SetupPermission(
            "Battery optimisation exemption", "Playback continues with the screen off",
            if (state.battery) "Exempt" else "Required", if (state.battery) Tone.GOOD else Tone.WARNING,
            actions::requestSetupBattery,
        )
        SetupPermission(
            "Server notification", "Protects the server and shows its status",
            if (state.notifications) "Granted" else "Required", if (state.notifications) Tone.GOOD else Tone.BAD,
            actions::requestSetupNotifications,
        )
        SetupPermission(
            "Autostart and background survival", "The phone's power manager settings",
            "Configure", Tone.ACCENT, actions::requestSetupBackground,
        )
        Button(actions::grantNextPermission, Modifier.fillMaxWidth(), enabled = !state.allGranted) {
            Text(if (state.allGranted) "All permissions granted" else state.nextLabel)
        }
    }
}

@Composable
private fun SetupPermission(
    title: String,
    detail: String,
    state: String,
    tone: Tone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), color = Color.Transparent) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(detail) },
            trailingContent = { Text(state, color = toneColor(tone), style = MaterialTheme.typography.labelLarge) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}
