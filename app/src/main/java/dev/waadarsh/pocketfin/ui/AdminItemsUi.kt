package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What leads from "Your server" to the item and library source screens. */
interface AdminItemActions {
    fun browseItems()
    fun librarySources(library: String)
}

data class ItemLibrary(val id: String, val name: String)

data class ItemRow(val id: String, val title: String, val detail: String)

/** One item. [children] names what is listed under it, and is empty when nothing is. */
data class ItemDetail(
    val id: String,
    val title: String,
    val type: String,
    val path: String,
    val overview: String,
    val canIdentify: Boolean,
    val canDelete: Boolean,
    val children: String,
    val hasSubtitles: Boolean = false,
)

data class IdField(val key: String, val label: String, val value: String)

data class MatchRow(val title: String, val detail: String, val overview: String)

/** The search for the right match; [matches] is null until a search has answered. */
data class Identify(
    val name: String,
    val year: String,
    val ids: List<IdField>,
    val replaceImages: Boolean = true,
    val matches: List<MatchRow>? = null,
)

class ItemsUi {
    var libraries by mutableStateOf(emptyList<ItemLibrary>())
    /** The id of the library listed, or null for all. */
    var library by mutableStateOf<String?>(null)
    var search by mutableStateOf("")
    /** The item whose episodes or songs are listed, if any. */
    var parent by mutableStateOf<ItemDetail?>(null)
    /** Null while the first page is being read. */
    var rows by mutableStateOf<List<ItemRow>?>(null)
    var total by mutableStateOf(0)
    var item by mutableStateOf<ItemDetail?>(null)
    var identify by mutableStateOf<Identify?>(null)
    var busy by mutableStateOf(false)
    var problem by mutableStateOf("")
}

interface ItemsActions {
    fun back()
    fun chooseLibrary(id: String?)
    fun search()
    fun more()
    fun open(id: String)
    fun showChildren()
    fun refreshItem()
    fun edit()
    fun startIdentify()
    fun find()
    fun apply(index: Int)
    fun delete()
    fun subtitles()
}

data class SourceRow(val name: String, val on: Boolean)

data class SourceGroup(val title: String, val sources: List<SourceRow>)

class SourcesUi {
    var loading by mutableStateOf(true)
    var problem by mutableStateOf("")
    var language by mutableStateOf("")
    var country by mutableStateOf("")
    var groups by mutableStateOf(emptyList<SourceGroup>())
}

interface SourcesActions {
    fun language()
    fun country()
    fun turn(group: Int, source: Int, on: Boolean)
    fun move(group: Int, source: Int, by: Int)
    fun save()
    fun close()
}
