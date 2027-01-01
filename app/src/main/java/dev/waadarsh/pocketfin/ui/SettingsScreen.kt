package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.movableContentOf
import io.github.waadarsh.expressivecharts.Status
import io.github.waadarsh.expressivecharts.StatusRow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Build
import android.content.Context
import android.os.Build
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import dev.waadarsh.pocketfin.LiveUpdate
import dev.waadarsh.pocketfin.MediaStorageManager
import dev.waadarsh.pocketfin.RuntimeVersions
import io.github.waadarsh.expressivecharts.DonutChart
import io.github.waadarsh.expressivecharts.PieEntry

object SettingsViews {
    @JvmStatic
    fun settings(context: Context, home: HomeUi, ui: SettingsUi, actions: SettingsActions): View =
        ComposeView(context).apply {
            setContent { PocketfinTheme(home.dark) { FrostSource { SettingsScreen(home, ui, actions) } } }
        }
}

@Composable
private fun SettingsScreen(home: HomeUi, ui: SettingsUi, actions: SettingsActions, modifier: Modifier = Modifier) {
    fun open(page: SettingsPage) {
        ui.page = page
        page.sections.forEach(actions::sectionOpened)
    }
    // A tapped update notification asks for the updates page
    LaunchedEffect(ui.showUpdates) {
        if (ui.showUpdates) {
            open(SettingsPage.UPDATES)
            ui.showUpdates = false
        }
    }
    // Only while this is the screen in front, with the setup overview not over it
    val back = Back<SettingsPage?>(null) { ui.page = null }
        .takeIf { home.tab == 3 && home.navVisible && ui.page != null }

    Surface(modifier.fillMaxSize()) {
        // Each page keeps its own scroll position, starting at the top
        PageSwitch(ui.page, { if (it == null) 0 else 1 }, back = back) { page ->
            // The list of pages sets its two halves side by side; a page itself is one list
            ScrollPage(wide = page == null) { twoPanes ->
                if (page == null) {
                    Root(ui, home.pill, actions, ::open, twoPanes)
                } else {
                    PageTitle(page.title) { ui.page = null }
                    when (page) {
                        SettingsPage.GENERAL -> General(ui, actions)
                        SettingsPage.KEEP -> KeepRunning(ui, actions)
                        SettingsPage.PLAYBACK -> Playback(ui, actions)
                        SettingsPage.LIBRARY -> Library(ui, actions)
                        SettingsPage.ACCOUNTS -> Accounts(ui, actions)
                        SettingsPage.UPDATES -> Updates(ui, actions)
                        SettingsPage.ADVANCED -> Advanced(ui, actions)
                    }
                }
                if (!twoPanes) BarClearance()
            }
        }
    }
}

/** What the activity has to refresh when a page opens. */
private val SettingsPage.sections: List<SettingsSection>
    get() = when (this) {
        SettingsPage.GENERAL -> emptyList()
        SettingsPage.KEEP -> listOf(SettingsSection.PERMISSIONS)
        SettingsPage.PLAYBACK -> listOf(SettingsSection.PLAYBACK)
        SettingsPage.LIBRARY -> listOf(SettingsSection.BACKUP, SettingsSection.IMPORTER)
        SettingsPage.ACCOUNTS -> listOf(SettingsSection.SECURITY, SettingsSection.REMOTE)
        SettingsPage.UPDATES -> listOf(SettingsSection.UPDATES, SettingsSection.ABOUT)
        SettingsPage.ADVANCED -> listOf(SettingsSection.MEMORY)
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.Root(
    ui: SettingsUi,
    pill: PillMotion,
    actions: SettingsActions,
    open: (SettingsPage) -> Unit,
    twoPanes: Boolean,
) {
    PageHeading(pill, 2) {
        Text("Settings", Modifier.padding(vertical = Dimens.s), style = MaterialTheme.typography.headlineMediumEmphasized)
    }
    val missing = ui.permissions?.let { state ->
        listOfNotNull(
            "file access".takeIf { !state.storage },
            "battery optimisation".takeIf { !state.battery },
            "notifications".takeIf { !state.notifications },
        )
    }.orEmpty()
    if (missing.isNotEmpty()) {
        Surface(
            Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Row(Modifier.padding(Dimens.l), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (missing.size == 1) "1 thing needs attention" else "${missing.size} things need attention",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text("Check ${missing.joinToString()}", style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = { open(SettingsPage.KEEP) }) { Text("Fix") }
            }
        }
    }
    val everyday = remember {
        movableContentOf {
            Group {
                PageRow(Icons.Filled.Settings, SettingsPage.GENERAL, "Start-up, look, Quick Settings tile", open)
                PageRow(Icons.Filled.Notifications, SettingsPage.KEEP, "Permissions, alerts, heat and power", open)
                PageRow(Icons.Filled.PlayArrow, SettingsPage.PLAYBACK, "Video chip and codecs", open)
                PageRow(Icons.Filled.Home, SettingsPage.LIBRARY, "Drives, cache, importer, backup", open)
            }
        }
    }
    val rest = remember(ui) {
        movableContentOf {
            Group {
                PageRow(Icons.Filled.Lock, SettingsPage.ACCOUNTS, "Forgotten passwords and Tailscale", open)
                PageRow(Icons.Filled.Info, SettingsPage.UPDATES, "Version ${ui.appVersion}", open)
                PageRow(Icons.Filled.Build, SettingsPage.ADVANCED, "Memory, diagnostics, reset", open)
            }
        }
    }
    if (twoPanes) {
        Panes(first = { everyday() }, second = { rest() })
    } else {
        everyday()
        rest()
    }
}

@Composable
private fun PageRow(icon: ImageVector, page: SettingsPage, detail: String, open: (SettingsPage) -> Unit) {
    NavRow(icon, page.title, detail, onClick = { open(page) })
}

@Composable
private fun Secondary(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(top = Dimens.s, start = Dimens.xs),
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SpecRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.m)) {
        Secondary(label, Modifier.weight(1f))
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun General(ui: SettingsUi, actions: SettingsActions) {
    val context = LocalContext.current
    Group {
        SettingRow(
            "Frosted glass bar",
            if (Frost.supported) "Blurs what scrolls behind the bottom bar" else "Needs Android 12 or later",
            trailing = {
                Switch(checked = Frost.wanted(context), onCheckedChange = { Frost.choose(context, it) }, enabled = Frost.supported)
            },
        )
        SettingRow("OLED black", "True black instead of navy when dark, including the Jellyfin pages and widget", trailing = {
            Switch(checked = Oled.wanted(context), onCheckedChange = actions::setOled)
        })
        SettingRow("Start on app launch", "Start the Jellyfin server when you open Pocketfin", trailing = {
            Switch(checked = ui.autoStart, onCheckedChange = actions::setAutoStart)
        })
        SettingRow(
            "Start when the phone starts",
            "After a restart and the first unlock, starts the server again if it was running.",
            trailing = { Switch(checked = ui.startOnBoot, onCheckedChange = actions::setStartOnBoot) },
        )
        SettingRow("Pocketfin look for Jellyfin", "Themes the Jellyfin pages in this app and in other Jellyfin apps that use your server. Takes effect after a server restart.", trailing = {
            Switch(checked = ui.webTheme, onCheckedChange = actions::setWebTheme)
        })
        SettingRow("Quick Settings tile", "Start, stop and check the server from the notification shade", trailing = {
            FilledTonalButton(onClick = actions::addQuickSettingsTile) { Text("Add tile") }
        })
    }
}

@Composable
@ReadOnlyComposable
private fun sliceColor(kind: SliceKind): Color = when (kind) {
    SliceKind.RUNTIME -> MaterialTheme.colorScheme.secondary
    SliceKind.DATA -> MaterialTheme.colorScheme.primary
    SliceKind.CACHE -> MaterialTheme.colorScheme.tertiary
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StorageCard(ui: SettingsUi, actions: SettingsActions, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text(ui.storageTitle, style = MaterialTheme.typography.titleLargeEmphasized)
        Secondary(ui.storageSubtitle)
        if (ui.storage.isNotEmpty()) {
            // What the three parts leave out, so the donut adds up to the figure in the title
            val other = ui.storageTotal - ui.storage.sumOf { it.bytes }
            val rest = if (other > 0) listOf(PieEntry("Other", other.toFloat(), MaterialTheme.colorScheme.outline))
            else emptyList()
            DonutChart(
                ui.storage.map { PieEntry(it.title, it.bytes.toFloat(), sliceColor(it.kind)) } + rest,
                valueFormatter = { MediaStorageManager.formatBytes(it.toLong()) },
                centerLabel = "In all",
            )
        }
        ui.storage.forEach { slice ->
            val open: (() -> Unit)? = when (slice.kind) {
                SliceKind.DATA -> actions::showDatabaseBreakdown
                SliceKind.CACHE -> actions::showCacheBreakdown
                SliceKind.RUNTIME -> null
            }
            ListItem(
                headlineContent = { Text(slice.title) },
                supportingContent = { Text(slice.detail) },
                leadingContent = {
                    Box(Modifier.size(Dimens.m).clip(MaterialTheme.shapes.small).background(sliceColor(slice.kind)))
                },
                trailingContent = { Text("${slice.size}\n${slice.percent}%") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = if (open != null) Modifier.clickable(onClick = open) else Modifier,
            )
        }
        HorizontalDivider()
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            val half = Modifier.weight(1f)
            FilledTonalButton(onClick = actions::openMediaStorage, modifier = half) { Text("Manage") }
            OutlinedButton(onClick = actions::clearCache, modifier = half) { Text("Clear cache") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DriveCard(drive: Drive, syncing: Boolean, actions: SettingsActions, modifier: Modifier = Modifier) {
    SectionCard(modifier) {
        Text(drive.name, style = MaterialTheme.typography.titleMediumEmphasized)
        Secondary(drive.path)
        Text(if (drive.readOnly) "Read-only" else "Mounted, read and write", style = MaterialTheme.typography.labelLarge)
        Secondary(drive.stats)
        drive.usedFraction?.let { UsageBar(it) }
        Secondary("Buffered atomic writes protect FAT and exFAT drives. Safe flush writes everything to the drive.")
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            val half = Modifier.weight(1f)
            FilledTonalButton(onClick = actions::syncStorage, modifier = half, enabled = !syncing) {
                Text(if (syncing) "Syncing…" else "Safe flush")
            }
            OutlinedButton(onClick = actions::openMediaStorage, modifier = half) { Text("Manage drive") }
        }
    }
}

@Composable
private fun KeepRunning(ui: SettingsUi, actions: SettingsActions) {
    val state = ui.permissions ?: return
    Heading("Needed")
    if (!state.allGranted) {
        Button(onClick = actions::grantNextPermission, Modifier.fillMaxWidth()) { Text(state.nextLabel) }
    }
    Group {
        PermissionRow(
            "All files and media storage", "Lets Jellyfin read movies, music and shows on internal and external drives.",
            if (state.storage) "Granted" else "Required", state.storage, onClick = actions::grantStorage,
        )
        PermissionRow(
            "Battery optimisation exemption", "Stops Android pausing or ending the server in the background.",
            if (state.battery) "Exempt" else "Required", state.battery, onClick = actions::grantBattery,
        )
        PermissionRow(
            "Server notification", "Keeps the server's notification, which protects it in the background.",
            if (state.notifications) "Granted" else "Required", state.notifications, onClick = actions::grantNotifications,
        )
        state.liveUpdate?.let { on ->
            val limited = LiveUpdate.limitedByMaker(Build.MANUFACTURER)
            PermissionRow(
                "Live Update",
                if (limited) {
                    "Samsung shows only apps it has approved in the status bar and Now Bar, so the server may not appear there."
                } else {
                    "Shows the server in the status bar and on the lock screen, where the phone allows it."
                },
                when {
                    !on -> "Off"
                    limited -> "Limited"
                    else -> "On"
                },
                if (on && !limited) true else null, onClick = actions::openLiveUpdateSettings,
            )
        }
        PermissionRow(
            "Background survival and autostart", "Open the phone's battery and autostart manager.",
            "Configure", null, onClick = actions::openBackgroundSettings,
        )
    }
    Heading("Alerts, heat and power")
    Group {
        PermissionRow(
            "Health alerts", "Warns when the server stops, storage runs low or the phone stays on battery.",
            if (state.healthAlerts) "On" else "Off", null, onClick = actions::editHealthAlerts,
        )
        PermissionRow(
            "Heat and power", "Pauses video conversion when the phone is hot, and heavy tasks until it is charging.",
            if (state.powerRules) "On" else "Off", null, onClick = actions::editPowerRules,
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    detail: String,
    state: String,
    granted: Boolean?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingRow(title, detail, modifier, onClick, trailing = {
        Text(
            state,
            style = MaterialTheme.typography.labelLarge,
            color = when (granted) {
                true -> MaterialTheme.colorScheme.tertiary
                false -> MaterialTheme.colorScheme.error
                null -> MaterialTheme.colorScheme.primary
            },
        )
    })
}

@Composable
private fun Playback(ui: SettingsUi, actions: SettingsActions) {
    Group {
        SettingRow(
            "Use phone's video chip",
            "Transcode with less processor use and heat. Falls back to software if the chip cannot handle a video. HEVC output follows this switch after a server restart.",
            trailing = { Switch(checked = ui.videoChip, onCheckedChange = actions::setVideoChip) },
        )
        SettingRow(
            "HDR tone mapping",
            "Normal colours for converted HDR video. Turn off if HDR will not convert on this phone or is too slow; it then looks washed out.",
            trailing = { Switch(checked = ui.toneMapping, onCheckedChange = actions::setToneMapping) },
        )
    }
    Heading("Video chip on this phone")
    SectionCard {
        Secondary("Used when a player can't play a video as it is.")
        ui.videoFormats.forEach { format ->
            SpecRow(
                format.name,
                listOfNotNull(
                    format.decode?.let { "Decodes $it" },
                    format.encode?.let { "Encodes $it" },
                ).joinToString("\n").ifEmpty { "Processor only" },
            )
        }
        SpecRow("Audio codecs", "AAC, Opus, FLAC, MP3, AC3")
        SpecRow("Subtitles", "Embedded subtitles (libass)")
    }
}

@Composable
private fun Library(ui: SettingsUi, actions: SettingsActions) {
    if (ui.missingFolders.isNotEmpty()) {
        Heading("Folders not found")
        Secondary("If the drive is only unplugged, plug it in. Otherwise choose where the folder is now.")
        Group {
            ui.missingFolders.forEach { folder ->
                NavRow(null, folder.library, folder.path, onClick = { actions.replaceFolder(folder.path) })
            }
        }
    }
    StorageCard(ui, actions)
    ui.drives.forEach { DriveCard(it, ui.syncing, actions) }
    Heading("Movie importer")
    Group {
        NavRow(null, "Open movie importer", "Sort downloaded videos into Jellyfin's movie folders", actions::openMovieImporter)
        SettingRow("Detect new downloads", "Alerts you when a download finishes. Never moves files by itself.", trailing = {
            Switch(checked = ui.detectDownloads, onCheckedChange = actions::setDetectDownloads)
        })
        SettingRow("Keep screen awake while importing", "Stops the screen timing out while media is moved or copied.", trailing = {
            Switch(checked = ui.keepScreenOn, onCheckedChange = actions::setKeepScreenOn)
        })
        SettingRow(
            "Metadata provider (TMDB)", "Optional API key for posters and overviews.",
            trailing = { FilledTonalButton(onClick = actions::editTmdbKey) { Text("Key") } },
        )
    }
    Secondary("Naming: Movie Title (Year)/Movie Title (Year).ext\nIf it already exists: keep both. The original is kept.")
    Heading("Backup")
    SectionCard {
        Secondary("Save your Pocketfin settings, accounts and server configuration to one file, or restore from one.")
        SpecRow("Backup snapshot", ui.backupStatus)
        SpecRow("Folder", ui.backupFolder)
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            val half = Modifier.weight(1f)
            Button(onClick = actions::exportBackup, modifier = half) { Text("Export backup") }
            OutlinedButton(onClick = actions::restoreBackup, modifier = half) { Text("Restore…") }
        }
    }
    Group {
        NavRow(null, "Scheduled backup", ui.backupSchedule, actions::scheduleBackup)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Accounts(ui: SettingsUi, actions: SettingsActions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Heading("Forgotten passwords", Modifier.weight(1f))
        TextButton(onClick = actions::refreshAccounts) { Text("Refresh") }
    }
    Secondary("Change a password here without signing in. Users and their access are managed under Your server, on Home.")
    val accounts = ui.accounts
    if (accounts != null && accounts.isEmpty()) {
        Secondary("No Jellyfin accounts yet. Set up your server first, from Your server on Home.")
    }
    accounts?.forEach { account ->
        SectionCard {
            Text(account.name, style = MaterialTheme.typography.titleMediumEmphasized)
            Secondary(
                (if (account.admin) "Administrator • " else "") +
                    if (account.hasPassword) "Password set" else "No password",
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                FilledTonalButton(onClick = { actions.setAccountPassword(account.name) }) { Text("Set password") }
                TextButton(
                    onClick = { actions.resetAccountPassword(account.name) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Reset to blank") }
            }
        }
    }

    Heading("Away from home")
    val remote = ui.remoteAccess
    SectionCard {
        val url = remote.url
        if (url != null) {
            SettingRow("Address away from home", url, trailing = {
                FilledTonalButton(onClick = actions::copyRemoteAddress) { Text("Copy") }
            })
            Secondary(
                "On the device you watch from, install Tailscale, sign in to the same account " +
                    "and connect. Then add this address in your Jellyfin player. Keep the server running here.",
            )
        } else {
            Secondary(
                "Tailscale is a free app that links your own devices privately, with no router " +
                    "setup.\n\n1. Install it on this phone and on each device you watch from.\n" +
                    "2. Sign in to the same account on all of them.\n" +
                    "3. Connect, then come back here for the address.\n\n" +
                    "To stay reachable, turn on Always-on VPN for Tailscale in Android's VPN settings. " +
                    "Android allows one VPN at a time.",
            )
        }
        Button(onClick = actions::openTailscale, Modifier.fillMaxWidth()) {
            Text(if (remote.installed || url != null) "Open Tailscale" else "Get Tailscale")
        }
        val context = LocalContext.current
        Secondary("The server must also allow it: Remote access, under Networking.")
        FilledTonalButton(onClick = { openExtras(context, ExtrasPage.NETWORK) }, Modifier.fillMaxWidth()) {
            Text("Remote access setting")
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Updates(ui: SettingsUi, actions: SettingsActions) {
    UpdatePanel(ui, actions)
    Changelog(ui.currentNotes, ui.earlierNotes)
    Heading("Channel")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(false to "Stable", true to "Beta").forEachIndexed { index, (beta, label) ->
            SegmentedButton(
                selected = ui.beta == beta,
                onClick = { actions.setBetaChannel(beta) },
                shape = SegmentedButtonDefaults.itemShape(index, 2),
            ) { Text(label) }
        }
    }
    Heading("Server")
    Group {
        ui.versions.forEach { version ->
            SettingRow(
                version.name,
                "v${version.version} • ${version.notes}",
                onClick = if (version.id.equals("jellyfin", ignoreCase = true)) actions::showCompatibility else null,
                trailing = { Text(version.badge, style = MaterialTheme.typography.labelLarge) },
            )
        }
    }
    Heading("About Pocketfin")
    SectionCard {
        Secondary("A Jellyfin media server that runs on your phone, with no trackers.")
        SpecRow("Author", "Aadarsh Unni Wilson (waadarsh)")
        SpecRow("Source", "github.com/waadarsh/Pocketfin")
        Heading("Components")
        val installed = RuntimeVersions.current
        SpecRow("Jellyfin server", "${installed.jellyfin} (ARM64)")
        SpecRow(".NET runtime", "${installed.dotnet} Linux Bionic")
        SpecRow("Transcoder", "FFmpeg ${installed.ffmpeg} (Jellyfin build, ARM64)")
        SpecRow("Processor", "ARM64 (aarch64)")
        SpecRow("Database", "SQLite3 (on this phone)")
        SpecRow("Security", "OpenSSL 3.x")
        SpecRow("Isolation", "Android app sandbox")
        SpecRow("Package", ui.packageName)
        SpecRow("Privacy", "Everything stays on the phone, no trackers")
        Heading("Open source licences")
        SpecRow("Pocketfin", "GNU GPL v3.0")
        SpecRow("Fishbowl (original work)", "GNU GPL v3.0")
        SpecRow("Jellyfin server", "GNU GPL v2.0")
        SpecRow("FFmpeg", "LGPL v2.1+ / GPL v2.0+")
        SpecRow(".NET runtime", "MIT")
        SpecRow("Termux", "Apache 2.0")
    }
    Group {
        NavRow(null, "Licence text and notices", "Third-party notices and legal disclaimers", actions::showLicenses)
        NavRow(null, "GitHub", null, actions::openGithub)
        NavRow(null, "Report a bug", null, actions::reportBug)
    }
}

@Composable
private fun Advanced(ui: SettingsUi, actions: SettingsActions) {
    Heading("Memory profile")
    Secondary("Limits how much memory Jellyfin uses. Applies the next time the server starts.")
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        MEMORY_PROFILES.forEachIndexed { index, (key, title, detail) ->
            MemoryChoice(index, key, title, detail, ui, actions)
        }
    }
    Secondary("A limit that is too tight can stop Jellyfin while it scans a large library.")
    Heading("Checks")
    Group {
        NavRow(null, "Run diagnostics", "Server port, processor compatibility and free space", actions::runDiagnostics)
        NavRow(null, "Benchmarks", "Video and audio transcoding", actions::showBenchmarks)
    }
    Heading("Runtime")
    RuntimeState(ui)
    SectionCard {
        if (ui.retryVisible) {
            Button(onClick = actions::retrySetup, Modifier.fillMaxWidth(), enabled = ui.runtimeIdle) { Text("Retry setup") }
        }
        FilledTonalButton(onClick = actions::viewSetup, Modifier.fillMaxWidth()) { Text("View setup overview") }
        OutlinedButton(onClick = actions::reinstallRuntime, Modifier.fillMaxWidth(), enabled = ui.runtimeIdle) {
            Text("Reinstall runtime")
        }
    }
    Heading("Start again")
    SectionCard {
        Secondary("Start Jellyfin again from its setup page. Your videos are kept.")
        OutlinedButton(
            onClick = actions::resetJellyfin,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text("Reset Jellyfin…") }
    }
}

/** What the server runs on, as installed. */
private fun runtimeParts(installed: RuntimeVersions.Versions) = listOf(
    "Jellyfin server" to installed.jellyfin,
    ".NET runtime" to installed.dotnet,
    "Jellyfin FFmpeg" to installed.ffmpeg,
    "System libraries" to "OpenSSL, SQLite",
)

/** Whether the runtime is in place and, when it is, what is in it. */
@Composable
private fun RuntimeState(ui: SettingsUi, modifier: Modifier = Modifier) {
    Group(modifier) {
        Surface(
            Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.extraSmall,
        ) {
            StatusRow(
                ui.runtimeTitle,
                ui.runtimeDetail,
                when (ui.runtimeTone) {
                    RuntimeTone.OK -> Status.Ok
                    RuntimeTone.BUSY -> Status.Warn
                    RuntimeTone.FAILED -> Status.Error
                },
                Modifier.padding(horizontal = Dimens.l),
            )
        }
        if (ui.runtimeTone == RuntimeTone.OK) {
            runtimeParts(RuntimeVersions.current).forEach { (name, version) ->
                SettingRow(name, null, trailing = { Text(version) })
            }
        }
    }
}

private val MEMORY_PROFILES = listOf(
    Triple("auto", "Auto", "Limits only phones with 4 GB or less"),
    Triple("ultra_low", "Ultra-low", "For phones with 1 to 2 GB"),
    Triple("low", "Low", "For phones with 3 to 4 GB"),
    Triple("balanced", "Balanced", "No limits"),
)

/** One of a segmented list: the chosen one changes colour and shape, and carries a tick. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MemoryChoice(
    index: Int,
    key: String,
    title: String,
    detail: String,
    ui: SettingsUi,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    val selected = ui.memoryProfile == key
    SegmentedListItem(
        selected = selected,
        onClick = { actions.setMemoryProfile(key) },
        shapes = ListItemDefaults.segmentedShapes(index = index, count = MEMORY_PROFILES.size),
        modifier = modifier.fillMaxWidth().semantics { role = Role.RadioButton },
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        supportingContent = { Text(detail) },
        trailingContent = {
            // Kept in place when not chosen, so the text does not move
            Box(Modifier.size(Dimens.icon)) {
                if (selected) Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(Dimens.icon))
            }
        },
    ) { Text(title) }
}
