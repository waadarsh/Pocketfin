package com.fishbowl.app.ui

/** The server's own settings, as the Server page shows them. */
data class ServerInfoRow(
    val name: String,
    val language: String,
    val country: String,
    val quickConnect: Boolean,
    /** Whether the server is to serve Jellyfin's web client from its next start. */
    val webClient: Boolean,
)

/** [created] is how long ago; [own] is the key these screens use. */
data class ApiKeyRow(val token: String, val app: String, val created: String, val own: Boolean)

data class PluginRow(
    val id: String,
    val version: String,
    val name: String,
    val status: String,
    val disabled: Boolean,
    val canUninstall: Boolean,
)

interface AdminServerActions {
    fun renameServer()
    fun metadataLanguage()
    fun metadataCountry()
    fun setQuickConnect(on: Boolean)
    fun setWebClient(on: Boolean)
    fun newApiKey()
    fun copyApiKey(token: String)
    fun revokeApiKey(token: String)
    fun setPluginEnabled(plugin: PluginRow, on: Boolean)
    fun uninstallPlugin(plugin: PluginRow)
}
