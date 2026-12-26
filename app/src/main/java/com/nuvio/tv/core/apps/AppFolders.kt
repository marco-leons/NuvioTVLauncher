package com.nuvio.tv.core.apps

import org.json.JSONArray
import org.json.JSONObject

/** A folder of apps: [apps] are package names, in order. [id] stands where a package name does ("folder:<random>"). */
data class AppFolder(val id: String, val name: String, val apps: List<String>)

/** What happened to a request to move an app in or out of a folder. */
enum class FolderResult { DONE, PIN_NEEDED, WRONG_PIN, NOT_FOUND }

/** The saved folders of one profile, kept apart from Android so it can be tested. An app is in one folder at most. */
object AppFolders {
    internal const val PREFS = "launcher_apps"
    internal const val KEY = "folders"
    private const val ID_PREFIX = "folder:"
    private const val NAME_MAX = 40

    fun isFolder(id: String) = id.startsWith(ID_PREFIX)

    fun newId() = ID_PREFIX + java.util.UUID.randomUUID().toString().take(8)

    /** A name as it is kept: one line, no longer than an app's own name can be. */
    fun cleanName(name: String): String = name.replace('\n', ' ').replace('\t', ' ').trim().take(NAME_MAX)

    fun encode(folders: List<AppFolder>): String = JSONArray().apply {
        folders.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("apps", JSONArray(it.apps))) }
    }.toString()

    fun decode(saved: String?): List<AppFolder> = runCatching {
        val all = JSONArray(saved ?: return emptyList())
        val taken = mutableSetOf<String>()
        (0 until all.length()).mapNotNull { i ->
            val o = all.getJSONObject(i)
            val id = o.getString("id").takeIf(::isFolder) ?: return@mapNotNull null
            val apps = o.getJSONArray("apps")
            AppFolder(id, cleanName(o.optString("name")), (0 until apps.length()).map { apps.getString(it) }.filter { !isFolder(it) && taken.add(it) })
        }.filter { it.apps.isNotEmpty() }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    fun of(folders: List<AppFolder>, app: String): AppFolder? = folders.firstOrNull { app in it.apps }

    /** [app] at the end of [folderId], out of the folder it was in; null when there is no such folder. */
    fun put(folders: List<AppFolder>, app: String, folderId: String): List<AppFolder>? {
        if (isFolder(app) || folders.none { it.id == folderId }) return null
        if (of(folders, app)?.id == folderId) return folders
        return takeOut(folders, app).map { if (it.id == folderId) it.copy(apps = it.apps + app) else it }
    }

    /** [app] out of its folder. A folder left empty goes. */
    fun takeOut(folders: List<AppFolder>, app: String): List<AppFolder> =
        folders.map { it.copy(apps = it.apps - app) }.filter { it.apps.isNotEmpty() }

    /** [folderId]'s apps in the order [shown]; ones not in it (not installed here) stay, after them. */
    fun reorder(folders: List<AppFolder>, folderId: String, shown: List<String>): List<AppFolder> = folders.map { folder ->
        if (folder.id != folderId) return@map folder
        val listed = shown.filter { it in folder.apps }.distinct()
        folder.copy(apps = listed + (folder.apps - listed.toSet()))
    }

    /**
     * The whole tile order ([all], hidden ones too) with the tiles in [shown] in their new order: each takes one of the
     * places those tiles had, so the others stay where they are.
     */
    fun mergeOrder(all: List<String>, shown: List<String>): List<String> {
        val moving = shown.distinct().filter { it in all }
        val next = moving.iterator()
        return all.map { if (it in moving) next.next() else it }
    }
}
