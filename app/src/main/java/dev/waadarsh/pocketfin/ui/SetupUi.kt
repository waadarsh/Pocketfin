package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What the setup screen shows. Permissions come from [SettingsUi]. */
class SetupUi {
    var detail by mutableStateOf("Preparing runtime environment...")
    var detailTone by mutableStateOf(Tone.MUTED)
    var percent by mutableIntStateOf(0)
    var failed by mutableStateOf(false)
    /** The stage being worked on, from 0; past the last one when all are done. */
    var step by mutableIntStateOf(0)
    var preflight by mutableStateOf("")
    /** The last lines of the real log; empty until there are any. */
    var log by mutableStateOf("")
    /** The runtime is in place, so there is no progress to show. */
    var installed by mutableStateOf(false)
    var dismissVisible by mutableStateOf(false)
}

interface SetupActions {
    fun dismissSetup()
    fun retryFailedSetup()
    fun reinstallRuntime()
    fun grantNextPermission()
    fun requestSetupStorage()
    fun requestSetupBattery()
    fun requestSetupNotifications()
    fun requestSetupBackground()
}
