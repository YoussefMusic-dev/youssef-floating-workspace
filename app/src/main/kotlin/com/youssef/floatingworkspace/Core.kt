package com.youssef.floatingworkspace

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

const val PREFS = "workspace_state_v1"

fun uid(): String = UUID.randomUUID().toString().substring(0, 8)

/** A sidebar entry: installed app, internal workspace module, or folder. */
class Item {
    var type: String = "app"        // app | module | folder
    var pkg: String = ""
    var cls: String = ""
    var label: String = ""
    var module: String = ""
    var color: Int = 0
    var fav: Boolean = false
    var children: MutableList<Item> = mutableListOf()

    constructor()
    constructor(type: String, pkg: String, cls: String, label: String, module: String, color: Int) {
        this.type = type
        this.pkg = pkg
        this.cls = cls
        this.label = label
        this.module = module
        this.color = color
    }

    fun key(): String = when (type) {
        "app" -> "app:$pkg/$cls"
        "module" -> "module:$module"
        else -> "folder:$label"
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("type", type); o.put("pkg", pkg); o.put("cls", cls)
        o.put("label", label); o.put("module", module); o.put("color", color); o.put("fav", fav)
        val a = JSONArray()
        for (c in children) a.put(c.toJson())
        o.put("children", a)
        return o
    }

    companion object {
        fun app(pkg: String, cls: String, label: String) = Item("app", pkg, cls, label, "", 0)
        fun module(id: String, label: String, color: Int = 0) = Item("module", "", "", label, id, color)

        fun fromJson(o: JSONObject): Item {
            val i = Item()
            i.type = o.optString("type", "app")
            i.pkg = o.optString("pkg", "")
            i.cls = o.optString("cls", "")
            i.label = o.optString("label", "")
            i.module = o.optString("module", "")
            i.color = o.optInt("color", 0)
            i.fav = o.optBoolean("fav", false)
            val a = o.optJSONArray("children")
            if (a != null) for (k in 0 until a.length()) i.children.add(fromJson(a.getJSONObject(k)))
            return i
        }
    }
}

class Group {
    var id: String = uid()
    var name: String = "Group"
    var pkgs: MutableList<String> = mutableListOf()
    var delayMs: Int = 900

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id); o.put("name", name); o.put("delay", delayMs)
        val a = JSONArray(); for (p in pkgs) a.put(p); o.put("pkgs", a)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Group {
            val g = Group()
            g.id = o.optString("id", uid())
            g.name = o.optString("name", "Group")
            g.delayMs = o.optInt("delay", 900)
            val a = o.optJSONArray("pkgs")
            if (a != null) for (k in 0 until a.length()) g.pkgs.add(a.getString(k))
            return g
        }
    }
}

/** Saved geometry of one internal window, used for workspace layout save/restore. */
class WinSnap {
    var module: String = ""
    var x: Int = 0
    var y: Int = 0
    var w: Int = 0
    var h: Int = 0
    var maxed: Boolean = false
    var pinned: Boolean = false

    constructor()
    constructor(module: String, x: Int, y: Int, w: Int, h: Int, maxed: Boolean, pinned: Boolean) {
        this.module = module; this.x = x; this.y = y; this.w = w; this.h = h
        this.maxed = maxed; this.pinned = pinned
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("m", module); o.put("x", x); o.put("y", y); o.put("w", w); o.put("h", h)
        o.put("max", maxed); o.put("pin", pinned)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject) = WinSnap(
            o.optString("m", ""), o.optInt("x", 0), o.optInt("y", 0),
            o.optInt("w", 0), o.optInt("h", 0), o.optBoolean("max", false), o.optBoolean("pin", false)
        )
    }
}

class Workspace {
    var id: String = uid()
    var name: String = "Workspace"
    var accent: Int = 0xFF6C8CFF.toInt()
    var items: MutableList<Item> = mutableListOf()
    var groupIds: MutableList<String> = mutableListOf()
    var layouts: MutableList<Pair<String, List<WinSnap>>> = mutableListOf()

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id); o.put("name", name); o.put("accent", accent)
        val ia = JSONArray(); for (i in items) ia.put(i.toJson()); o.put("items", ia)
        val ga = JSONArray(); for (g in groupIds) ga.put(g); o.put("groups", ga)
        val la = JSONArray()
        for ((n, list) in layouts) {
            val l = JSONObject(); l.put("name", n)
            val wa = JSONArray(); for (w in list) wa.put(w.toJson()); l.put("wins", wa)
            la.put(l)
        }
        o.put("layouts", la)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Workspace {
            val w = Workspace()
            w.id = o.optString("id", uid())
            w.name = o.optString("name", "Workspace")
            w.accent = o.optInt("accent", 0xFF6C8CFF.toInt())
            val ia = o.optJSONArray("items")
            if (ia != null) for (k in 0 until ia.length()) w.items.add(Item.fromJson(ia.getJSONObject(k)))
            val ga = o.optJSONArray("groups")
            if (ga != null) for (k in 0 until ga.length()) w.groupIds.add(ga.getString(k))
            val la = o.optJSONArray("layouts")
            if (la != null) for (k in 0 until la.length()) {
                val l = la.getJSONObject(k)
                val wa = l.optJSONArray("wins")
                val list = mutableListOf<WinSnap>()
                if (wa != null) for (j in 0 until wa.length()) list.add(WinSnap.fromJson(wa.getJSONObject(j)))
                w.layouts.add(Pair(l.optString("name", "Layout"), list))
            }
            return w
        }
    }
}

class Settings {
    var side: String = "right"          // right | left
    var widthDp: Int = 300
    var alpha: Float = 0.97f
    var activationDp: Int = 16
    var handleDp: Int = 10
    var theme: String = "dark"          // dark | light
    var accent: Int = 0xFF6C8CFF.toInt()
    var perf: String = "balanced"       // battery | balanced | performance
    var autoHideMs: Int = 0             // 0 = stay open until dismissed
    var handleMode: String = "handle"   // handle | strip
    var sensitivity: Float = 1.0f
    var gridCols: Int = 4
    var closeOutside: Boolean = true
    var animations: Boolean = true
    var radiusDp: Int = 20
    var showRecents: Boolean = true
    var haptic: Boolean = true
    var appLaunchMode: String = "full"   // full | float | split

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("side", side); o.put("width", widthDp); o.put("alpha", alpha.toDouble())
        o.put("activation", activationDp); o.put("handle", handleDp); o.put("theme", theme)
        o.put("accent", accent); o.put("perf", perf); o.put("autoHide", autoHideMs)
        o.put("handleMode", handleMode); o.put("sensitivity", sensitivity.toDouble())
        o.put("cols", gridCols); o.put("closeOutside", closeOutside); o.put("anim", animations)
        o.put("radius", radiusDp); o.put("recents", showRecents); o.put("haptic", haptic)
        o.put("launchMode", appLaunchMode)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Settings {
            val s = Settings()
            s.side = o.optString("side", "right")
            s.widthDp = o.optInt("width", 300)
            s.alpha = o.optDouble("alpha", 0.97).toFloat()
            s.activationDp = o.optInt("activation", 16)
            s.handleDp = o.optInt("handle", 10)
            s.theme = o.optString("theme", "dark")
            s.accent = o.optInt("accent", 0xFF6C8CFF.toInt())
            s.perf = o.optString("perf", "balanced")
            s.autoHideMs = o.optInt("autoHide", 0)
            s.handleMode = o.optString("handleMode", "handle")
            s.sensitivity = o.optDouble("sensitivity", 1.0).toFloat()
            s.gridCols = o.optInt("cols", 4)
            s.closeOutside = o.optBoolean("closeOutside", true)
            s.animations = o.optBoolean("anim", true)
            s.radiusDp = o.optInt("radius", 20)
            s.showRecents = o.optBoolean("recents", true)
            s.haptic = o.optBoolean("haptic", true)
            s.appLaunchMode = o.optString("launchMode", "full")
            return s
        }
    }
}

/** Single source of truth for settings, workspaces, groups, recents and saved geometry. */
object Store {
    private var ctx: Context? = null
    private var sp: SharedPreferences? = null
    var workspaces: MutableList<Workspace> = mutableListOf()
    var groups: MutableList<Group> = mutableListOf()
    var settings: Settings = Settings()
    var activeId: String = ""
    var recents: MutableList<String> = mutableListOf()
    var wins: MutableMap<String, WinSnap> = mutableMapOf()
    var restartCount: Int = 0
    var lastStart: Long = 0L
    var lastStop: Long = 0L

    fun init(c: Context) {
        if (ctx != null) return
        ctx = c.applicationContext
        sp = ctx!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        load()
    }

    fun context(): Context = ctx!!

    private fun load() {
        val raw = sp?.getString("state", null)
        if (raw.isNullOrEmpty()) {
            seed()
            save()
            return
        }
        try {
            val o = JSONObject(raw)
            settings = Settings.fromJson(o.optJSONObject("settings") ?: JSONObject())
            activeId = o.optString("active", "")
            restartCount = o.optInt("restarts", 0)
            lastStart = o.optLong("lastStart", 0L)
            lastStop = o.optLong("lastStop", 0L)
            workspaces.clear()
            val wa = o.optJSONArray("workspaces")
            if (wa != null) for (i in 0 until wa.length()) workspaces.add(Workspace.fromJson(wa.getJSONObject(i)))
            groups.clear()
            val ga = o.optJSONArray("groups")
            if (ga != null) for (i in 0 until ga.length()) groups.add(Group.fromJson(ga.getJSONObject(i)))
            recents.clear()
            val ra = o.optJSONArray("recents")
            if (ra != null) for (i in 0 until ra.length()) recents.add(ra.getString(i))
            wins.clear()
            val winObj = o.optJSONObject("wins")
            if (winObj != null) {
                val keys = winObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    wins[k] = WinSnap.fromJson(winObj.getJSONObject(k))
                }
            }
        } catch (e: Exception) {
            seed()
        }
        if (workspaces.isEmpty()) seed()
        if (workspaces.none { it.id == activeId }) activeId = workspaces[0].id
    }

    private fun seed() {
        workspaces.clear(); groups.clear()
        val w = Workspace()
        w.id = "work"; w.name = "Work"; w.accent = 0xFF6C8CFF.toInt()
        for (m in listOf("search", "appmanager", "notes", "todo", "calendar", "calculator",
                "files", "browser", "clipboard", "timer", "clock", "quicksettings", "music",
                "notif", "workspaces", "groups", "split", "compat", "settings")) {
            val spec = Modules.byId(m)
            if (spec != null) w.items.add(Item.module(m, spec.title))
        }
        val personal = Workspace()
        personal.id = "personal"; personal.name = "Personal"; personal.accent = 0xFF3ECF8E.toInt()
        for (m in listOf("notes", "todo", "music", "calendar", "browser", "clock")) {
            val spec = Modules.byId(m)
            if (spec != null) personal.items.add(Item.module(m, spec.title))
        }
        workspaces.add(w); workspaces.add(personal)
        activeId = w.id
        val g = Group(); g.name = "Work set"
        groups.add(g)
    }

    fun save() {
        val o = JSONObject()
        o.put("settings", settings.toJson())
        o.put("active", activeId)
        o.put("restarts", restartCount)
        o.put("lastStart", lastStart)
        o.put("lastStop", lastStop)
        val wa = JSONArray(); for (w in workspaces) wa.put(w.toJson()); o.put("workspaces", wa)
        val ga = JSONArray(); for (g in groups) ga.put(g.toJson()); o.put("groups", ga)
        val ra = JSONArray(); for (r in recents) ra.put(r); o.put("recents", ra)
        val winObj = JSONObject()
        for ((k, v) in wins) winObj.put(k, v.toJson())
        o.put("wins", winObj)
        sp?.edit()?.putString("state", o.toString())?.apply()
    }

    fun active(): Workspace {
        if (workspaces.isEmpty()) seed()
        return workspaces.firstOrNull { it.id == activeId } ?: workspaces[0]
    }

    fun setActive(id: String) {
        activeId = id
        save()
    }

    fun addRecent(pkg: String) {
        recents.remove(pkg)
        recents.add(0, pkg)
        while (recents.size > 12) recents.removeAt(recents.size - 1)
        save()
    }

    fun addItem(item: Item) {
        val w = active()
        if (w.items.none { it.key() == item.key() }) {
            w.items.add(item)
            save()
        }
    }

    fun removeItem(item: Item) {
        val w = active()
        w.items.removeAll { it.key() == item.key() }
        for (f in w.items) f.children.removeAll { it.key() == item.key() }
        save()
    }

    fun contains(key: String): Boolean {
        val w = active()
        if (w.items.any { it.key() == key }) return true
        return w.items.any { f -> f.children.any { it.key() == key } }
    }

    fun saveWin(key: String, x: Int, y: Int, w: Int, h: Int, maxed: Boolean, pinned: Boolean) {
        wins[key] = WinSnap(key, x, y, w, h, maxed, pinned)
        save()
    }

    fun winFor(key: String): WinSnap? = wins[key]
}
