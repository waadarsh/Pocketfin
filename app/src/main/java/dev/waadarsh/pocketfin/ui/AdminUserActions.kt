package dev.waadarsh.pocketfin.ui

/** A user's limits and parental controls. */
interface AdminUserActions {
    fun userLimits(id: String)
    fun userParental(id: String)
}
