package com.youssef.floatingworkspace

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

// ---------------------------------------------------------------- notification listener
class NotifItem(val pkg: String, val app: String, val title: String, val text: String, val ts: Long)

class NotifListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            if (sbn.packageName == packageName) return
            val n: Notification = sbn.notification
            val ex = n.extras
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
            var text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
            if (text.isEmpty()) {
                val big = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
                if (big.isNotEmpty()) text = big
            }
            val app = try {
                val pm = packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (e: Exception) {
                sbn.packageName
            }
            if (title.isEmpty() && text.isEmpty()) return
            items.add(0, NotifItem(sbn.packageName, app, title, text, sbn.postTime))
            while (items.size > 100) items.removeAt(items.size - 1)
            if (n.category == Notification.CATEGORY_TRANSPORT) {
                mediaTitle = if (title.isEmpty()) app else "$title — $app"
            }
        } catch (e: Exception) {
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {}

    companion object {
        val items: MutableList<NotifItem> = mutableListOf()
        var mediaTitle: String = ""
        var connected: Boolean = false
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
    }
}

// ---------------------------------------------------------------------- search
object SearchModule : WsModule {
    override val id = "search"
    override val title = "Search"
    override val glyph = Glyphs.SEARCH

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val field = W.field(ctx, p, "Search apps, modules, groups, workspaces")
        col.addView(field)
        col.addView(W.gap(ctx, 8))
        val results = Ui.col(ctx)
        col.addView(results)

        fun render(q: String) {
            results.removeAllViews()
            val query = q.trim().lowercase()
            if (query.isEmpty()) {
                results.addView(Ui.tv(ctx, "Type to search everything on this device and in the workspace.", 12f, p.dim))
                return
            }
            var shown = 0
            for (m in Modules.all) {
                if (m.title.lowercase().contains(query)) {
                    shown++
                    results.addView(W.item(ctx, p, Ui.glyph(ctx, m.glyph, p.surface2, p.accent, 32),
                        m.title, "Workspace module") { host.openModule(m.id) })
                }
            }
            for (g in Store.groups) {
                if (g.name.lowercase().contains(query)) {
                    shown++
                    results.addView(W.item(ctx, p, Ui.glyph(ctx, Glyphs.GROUPS, p.surface2, p.accent, 32),
                        g.name, "Group · ${g.pkgs.size} apps") { host.openModule("groups") })
                }
            }
            for (w in Store.workspaces) {
                if (w.name.lowercase().contains(query)) {
                    shown++
                    results.addView(W.item(ctx, p, Ui.glyph(ctx, Glyphs.WORKSPACES, p.surface2, p.accent, 32),
                        w.name, "Workspace profile") { host.openModule("workspaces") })
                }
            }
            val apps = Apps.launchable(ctx).filter { it.label.lowercase().contains(query) }.take(12)
            for (a in apps) {
                shown++
                results.addView(W.item(ctx, p, Ui.appIcon(ctx, a.pkg, 32), a.label, a.pkg) {
                    host.launchApp(a.pkg)
                })
            }
            if (shown == 0) results.addView(Ui.tv(ctx, "No matches for \"$q\".", 12f, p.dim))
        }
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { render(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        render("")
        field.requestFocus()
        return W.scroll(ctx, col)
    }
}

// ----------------------------------------------------------------- app manager
object AppManagerModule : WsModule {
    override val id = "appmanager"
    override val title = "Apps"
    override val glyph = Glyphs.APPS

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val field = W.field(ctx, p, "Filter installed apps")
        col.addView(field)
        col.addView(W.gap(ctx, 8))
        val listCol = Ui.col(ctx)
        col.addView(listCol)

        fun render(q: String) {
            listCol.removeAllViews()
            val all = Apps.launchable(ctx)
            val filtered = if (q.isBlank()) all else all.filter { it.label.lowercase().contains(q.lowercase()) }
            listCol.addView(Ui.tv(ctx, "${filtered.size} apps", 11f, p.dim))
            for (a in filtered.take(120)) {
                val row = Ui.row(ctx)
                row.setPadding(Ui.dp(ctx, 6f), Ui.dp(ctx, 6f), Ui.dp(ctx, 6f), Ui.dp(ctx, 6f))
                row.addView(Ui.appIcon(ctx, a.pkg, 34))
                row.addView(Ui.wspace(ctx, 10))
                val text = Ui.col(ctx)
                text.addView(Ui.tv(ctx, a.label, 13f, p.text))
                text.addView(Ui.tv(ctx, a.pkg, 10.5f, p.dim))
                row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val inSidebar = Store.contains("app:${a.pkg}/${a.cls}")
                val toggle = Ui.glyph(ctx, if (inSidebar) Glyphs.CHECK else Glyphs.PLUS,
                    if (inSidebar) p.ok else p.surface2, if (inSidebar) p.bg else p.accent, 28, 9f)
                toggle.isClickable = true
                toggle.setOnClickListener {
                    if (inSidebar) {
                        val item = Item.app(a.pkg, a.cls, a.label)
                        Store.removeItem(item)
                        host.toast("Removed from sidebar")
                    } else {
                        Store.addItem(Item.app(a.pkg, a.cls, a.label))
                        host.toast("Added to sidebar")
                    }
                    host.refresh()
                    render(field.text.toString())
                }
                row.addView(toggle)
                row.isClickable = true
                row.setOnClickListener { host.launchApp(a.pkg) }
                row.setOnLongClickListener {
                    try {
                        ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + a.pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) {
                        host.toast("No app info available")
                    }
                    true
                }
                listCol.addView(row)
            }
        }
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { render(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        render("")
        return W.scroll(ctx, col)
    }
}

// --------------------------------------------------------------------- music
object MusicModule : WsModule {
    override val id = "music"
    override val title = "Media"
    override val glyph = Glyphs.MUSIC

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = Ui.tv(ctx, if (NotifListener.mediaTitle.isEmpty()) "No media notification captured"
        else NotifListener.mediaTitle, 13f, p.text, true)
        now.gravity = Gravity.CENTER
        col.addView(now)
        col.addView(W.gap(ctx, 4))
        col.addView(Ui.tv(ctx, if (Compat.hasNotifAccess(ctx)) "Media controls use system media key events."
        else "Grant notification access to also show the current track title.", 10.5f, p.dim))
        col.addView(W.gap(ctx, 12))
        val row = Ui.row(ctx)
        row.gravity = Gravity.CENTER
        fun key(code: Int, glyph: String) {
            val b = Ui.glyph(ctx, glyph, p.surface2, p.text, 44, 22f)
            b.isClickable = true
            b.setOnClickListener {
                try {
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                } catch (e: Exception) {
                    host.toast("Media keys not accepted")
                }
            }
            val lp = LinearLayout.LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 44f))
            lp.marginStart = Ui.dp(ctx, 8f); lp.marginEnd = Ui.dp(ctx, 8f)
            b.layoutParams = lp
            row.addView(b)
        }
        key(KeyEvent.KEYCODE_MEDIA_PREVIOUS, Glyphs.ARROW)
        key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, Glyphs.CHECK)
        key(KeyEvent.KEYCODE_MEDIA_NEXT, Glyphs.ARROW)
        col.addView(row)
        col.addView(W.gap(ctx, 14))
        col.addView(W.sliderRow(ctx, p, "Media volume", am.getStreamVolume(AudioManager.STREAM_MUSIC),
            0, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), "") { v ->
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
            } catch (e: Exception) {
            }
        })
        col.addView(Ui.btn(ctx, "Open music app", Color.TRANSPARENT, p.text, p) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW).setType("audio/*")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                host.toast("No music app found")
            }
        })
        return col
    }
}

// --------------------------------------------------------------- notifications
object NotifModule : WsModule {
    override val id = "notif"
    override val title = "Notifications"
    override val glyph = Glyphs.NOTIF

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        if (!Compat.hasNotifAccess(ctx)) {
            col.addView(Ui.tv(ctx, "Notification access is not granted, so no history can be collected.", 12.5f, p.warn))
            col.addView(W.gap(ctx, 8))
            col.addView(Ui.btn(ctx, "Grant notification access", p.accent, p.bg, p) {
                Compat.openNotifAccessSettings(ctx)
            })
            return col
        }
        val listCol = Ui.col(ctx)
        fun render() {
            listCol.removeAllViews()
            if (NotifListener.items.isEmpty()) {
                listCol.addView(Ui.tv(ctx, "No notifications captured yet.", 12f, p.dim))
            }
            for (n in NotifListener.items.take(40)) {
                val row = Ui.row(ctx)
                row.setPadding(Ui.dp(ctx, 6f), Ui.dp(ctx, 7f), Ui.dp(ctx, 6f), Ui.dp(ctx, 7f))
                row.addView(Ui.appIcon(ctx, n.pkg, 28))
                row.addView(Ui.wspace(ctx, 8))
                val c2 = Ui.col(ctx)
                c2.addView(Ui.tv(ctx, if (n.title.isEmpty()) n.app else n.title, 12.5f, p.text))
                c2.addView(Ui.tv(ctx, n.text, 11f, p.dim))
                row.addView(c2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val t = Ui.tv(ctx, android.text.format.DateFormat.format("HH:mm", java.util.Date(n.ts)).toString(), 10f, p.dim)
                row.addView(t)
                listCol.addView(row)
            }
        }
        val head = Ui.row(ctx)
        head.addView(Ui.tv(ctx, "History", 14f, p.text, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.btn(ctx, "Clear", Color.TRANSPARENT, p.text, p) {
            NotifListener.items.clear(); render()
        })
        col.addView(head)
        col.addView(W.gap(ctx, 6))
        col.addView(listCol)
        col.addView(W.gap(ctx, 8))
        col.addView(Ui.tv(ctx, "Collected only while notification access is granted. Nothing leaves the device.",
            10.5f, p.dim))
        render()
        return W.scroll(ctx, col)
    }
}

// ---------------------------------------------------------------- workspaces
object WorkspacesModule : WsModule {
    override val id = "workspaces"
    override val title = "Workspaces"
    override val glyph = Glyphs.WORKSPACES

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val listCol = Ui.col(ctx)
        fun render() {
            listCol.removeAllViews()
            for (w in Store.workspaces) {
                val active = w.id == Store.activeId
                val row = Ui.row(ctx)
                row.setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 9f), Ui.dp(ctx, 8f), Ui.dp(ctx, 9f))
                row.background = Ui.round(if (active) Color.argb(40, Color.red(w.accent), Color.green(w.accent), Color.blue(w.accent)) else p.surface2, Ui.dp(ctx, 14f))
                row.addView(Ui.glyph(ctx, Glyphs.WORKSPACES, w.accent, p.bg, 32, 10f))
                row.addView(Ui.wspace(ctx, 10))
                val c2 = Ui.col(ctx)
                c2.addView(Ui.tv(ctx, w.name, 13.5f, p.text, true))
                c2.addView(Ui.tv(ctx, "${w.items.size} items · ${w.layouts.size} saved layouts", 10.5f, p.dim))
                row.addView(c2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (active) row.addView(W.badge(ctx, p, "ACTIVE", p.ok))
                row.isClickable = true
                row.setOnClickListener {
                    Store.setActive(w.id)
                    host.refresh()
                    host.toast("Switched to ${w.name}")
                    render()
                }
                row.setOnLongClickListener {
                    editWorkspace(ctx, host, w) { render() }
                    true
                }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = Ui.dp(ctx, 6f)
                row.layoutParams = lp
                listCol.addView(row)
            }
        }
        val head = Ui.row(ctx)
        head.addView(Ui.tv(ctx, "Profiles", 14f, p.text, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.btn(ctx, "New", p.accent, p.bg, p) {
            val w = Workspace()
            w.name = "Workspace ${Store.workspaces.size + 1}"
            w.accent = p.accent
            w.items.addAll(Store.active().items.take(6))
            Store.workspaces.add(w)
            Store.save()
            host.refresh()
            render()
        })
        col.addView(head)
        col.addView(W.gap(ctx, 8))
        col.addView(listCol)
        col.addView(W.gap(ctx, 8))
        col.addView(Ui.tv(ctx, "Long-press a profile to rename, duplicate, delete, save or restore its window layout.",
            10.5f, p.dim))
        col.addView(W.gap(ctx, 8))
        col.addView(Ui.btn(ctx, "Save current windows as layout", Color.TRANSPARENT, p.text, p) {
            host.saveLayout("Layout " + (Store.active().layouts.size + 1))
            host.toast("Layout saved")
            render()
        })
        val layouts = Store.active().layouts
        if (layouts.isNotEmpty()) {
            col.addView(W.gap(ctx, 6))
            for (l in layouts) {
                col.addView(W.item(ctx, p, Ui.glyph(ctx, Glyphs.WORKSPACES, p.surface2, p.accent, 30),
                    l.first, "${l.second.size} windows") { host.restoreLayout(l.first) })
            }
        }
        render()
        return W.scroll(ctx, col)
    }

    private fun editWorkspace(ctx: Context, host: ModuleHost, w: Workspace, after: () -> Unit) {
        val p = Palette.current()
        val dlg = android.app.AlertDialog.Builder(ctx)
        val body = Ui.col(ctx)
        body.setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 16f), Ui.dp(ctx, 16f), Ui.dp(ctx, 16f))
        body.setBackgroundColor(p.surface)
        val name = W.field(ctx, p, "Workspace name")
        name.setText(w.name)
        body.addView(name)
        body.addView(W.gap(ctx, 10))
        val row = Ui.row(ctx)
        row.addView(Ui.btn(ctx, "Rename", p.accent, p.bg, p) {
            val n = name.text.toString().trim()
            if (n.isNotEmpty()) {
                w.name = n; Store.save(); host.refresh(); after()
            }
        })
        row.addView(Ui.wspace(ctx, 8))
        row.addView(Ui.btn(ctx, "Duplicate", Color.TRANSPARENT, p.text, p) {
            val copy = Workspace.fromJson(w.toJson())
            copy.id = uid()
            copy.name = w.name + " copy"
            Store.workspaces.add(copy)
            Store.save(); after()
        })
        body.addView(row)
        body.addView(W.gap(ctx, 8))
        val row2 = Ui.row(ctx)
        row2.addView(Ui.btn(ctx, "Save layout", Color.TRANSPARENT, p.text, p) {
            host.saveLayout("Layout " + (w.layouts.size + 1)); after()
        })
        row2.addView(Ui.wspace(ctx, 8))
        row2.addView(Ui.btn(ctx, "Delete", Color.TRANSPARENT, p.danger, p) {
            if (Store.workspaces.size > 1) {
                Store.workspaces.removeAll { it.id == w.id }
                if (Store.activeId == w.id) Store.activeId = Store.workspaces[0].id
                Store.save(); host.refresh(); after()
            } else host.toast("Keep at least one workspace")
        })
        body.addView(row2)
        dlg.setView(body)
        dlg.setNegativeButton("Close") { d, _ -> d.dismiss() }
        dlg.showOverlay(ctx)
    }
}

// -------------------------------------------------------------------- groups
object GroupsModule : WsModule {
    override val id = "groups"
    override val title = "Groups"
    override val glyph = Glyphs.GROUPS

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val listCol = Ui.col(ctx)
        fun render() {
            listCol.removeAllViews()
            if (Store.groups.isEmpty()) listCol.addView(Ui.tv(ctx, "No groups yet.", 12f, p.dim))
            for (g in Store.groups) {
                val card = Ui.col(ctx)
                card.background = Ui.round(p.surface2, Ui.dp(ctx, 14f))
                card.setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 10f), Ui.dp(ctx, 10f), Ui.dp(ctx, 10f))
                val head = Ui.row(ctx)
                head.addView(Ui.tv(ctx, g.name, 13.5f, p.text, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                head.addView(Ui.tv(ctx, "${g.pkgs.size} apps", 10.5f, p.dim))
                card.addView(head)
                card.addView(W.gap(ctx, 6))
                val appsRow = Ui.row(ctx)
                for (pkg in g.pkgs.take(8)) appsRow.addView(Ui.appIcon(ctx, pkg, 26))
                card.addView(appsRow)
                card.addView(W.gap(ctx, 8))
                val btnRow = Ui.row(ctx)
                btnRow.addView(Ui.btn(ctx, "Launch sequence", p.accent, p.bg, p) {
                    launchSequence(ctx, g, host)
                })
                btnRow.addView(Ui.wspace(ctx, 8))
                btnRow.addView(Ui.btn(ctx, "Add apps", Color.TRANSPARENT, p.text, p) {
                    pickApps(ctx, host, g) { render() }
                })
                btnRow.addView(Ui.wspace(ctx, 8))
                btnRow.addView(Ui.btn(ctx, "Delete", Color.TRANSPARENT, p.danger, p) {
                    Store.groups.removeAll { it.id == g.id }
                    Store.save(); render()
                })
                card.addView(btnRow)
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = Ui.dp(ctx, 8f)
                card.layoutParams = lp
                listCol.addView(card)
            }
        }
        val head = Ui.row(ctx)
        head.addView(Ui.tv(ctx, "App groups", 14f, p.text, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.btn(ctx, "New", p.accent, p.bg, p) {
            val g = Group()
            g.name = "Group ${Store.groups.size + 1}"
            Store.groups.add(g)
            Store.save()
            render()
        })
        col.addView(head)
        col.addView(W.gap(ctx, 8))
        col.addView(listCol)
        col.addView(W.gap(ctx, 8))
        col.addView(Ui.tv(ctx, "Android lets one app come to the foreground at a time, so a group launches its " +
                "apps in sequence with a short gap. Use the Split tool for two apps side by side.", 10.5f, p.dim))
        render()
        return W.scroll(ctx, col)
    }

    private fun launchSequence(ctx: Context, g: Group, host: ModuleHost) {
        if (g.pkgs.isEmpty()) {
            host.toast("Group is empty")
            return
        }
        val handler = Handler(Looper.getMainLooper())
        g.pkgs.forEachIndexed { i, pkg ->
            handler.postDelayed({
                Apps.launch(ctx, pkg, "")
            }, (i * g.delayMs).toLong())
        }
        host.toast("Launching ${g.pkgs.size} apps")
    }

    private fun pickApps(ctx: Context, host: ModuleHost, g: Group, after: () -> Unit) {
        val p = Palette.current()
        val apps = Apps.launchable(ctx)
        val labels = apps.map { it.label + "  ·  " + it.pkg }.toTypedArray()
        val checked = apps.map { g.pkgs.contains(it.pkg) }.toBooleanArray()
        val dlg = android.app.AlertDialog.Builder(ctx)
        dlg.setTitle("Apps in ${g.name}")
        dlg.setMultiChoiceItems(labels, checked) { _, which, isChecked ->
            checked[which] = isChecked
        }
        dlg.setPositiveButton("Save") { _, _ ->
            g.pkgs.clear()
            apps.forEachIndexed { i, a -> if (checked[i]) g.pkgs.add(a.pkg) }
            Store.save()
            after()
        }
        dlg.setNegativeButton("Cancel", null)
        dlg.showOverlay(ctx)
    }
}

// --------------------------------------------------------------- split screen
object SplitModule : WsModule {
    override val id = "split"
    override val title = "Split screen"
    override val glyph = Glyphs.SPLIT

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        var first = ""
        var second = ""
        val firstTv = Ui.tv(ctx, "First app: not selected", 12.5f, p.text)
        val secondTv = Ui.tv(ctx, "Second app: not selected", 12.5f, p.text)
        val logView = Ui.tv(ctx, "", 11f, p.dim)

        fun append(line: String) {
            val old = logView.text?.toString() ?: ""
            logView.text = if (old.isEmpty()) line else old + "\n" + line
        }

        fun pick(which: Int) {
            val apps = Apps.launchable(ctx)
            val labels = apps.map { it.label }.toTypedArray()
            android.app.AlertDialog.Builder(ctx)
                .setTitle("Choose an app")
                .setItems(labels) { _, i ->
                    if (which == 1) {
                        first = apps[i].pkg
                        firstTv.text = "First app: " + apps[i].label
                    } else {
                        second = apps[i].pkg
                        secondTv.text = "Second app: " + apps[i].label
                    }
                }
                .showOverlay(ctx)
        }

        // ---- split helper status
        val helperOn = A11ySplitService.enabled(ctx)
        val status = Ui.col(ctx)
        status.background = Ui.round(p.surface2, Ui.dp(ctx, 14f))
        status.setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f))
        val statusRow = Ui.row(ctx)
        statusRow.addView(Ui.tv(ctx, "Split helper", 13f, p.text, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        statusRow.addView(W.badge(ctx, p, if (helperOn) "ON" else "OFF", if (helperOn) p.ok else p.warn))
        status.addView(statusRow)
        status.addView(W.gap(ctx, 4))
        status.addView(Ui.tv(ctx, if (helperOn)
            "Android lets this app ask for split screen through the accessibility helper."
        else "Off. Android only allows an app to request split screen through an accessibility service " +
                "that you enable yourself.", 11f, p.dim))
        if (!helperOn) {
            status.addView(W.gap(ctx, 8))
            status.addView(Ui.btn(ctx, "Enable split helper", p.accent, p.bg, p) {
                A11ySplitService.openSettings(ctx)
                host.toast("Enable Floating Workspace split helper")
            })
        }
        col.addView(status)

        // ---- one tap split
        col.addView(W.section(ctx, p, "One tap split"))
        col.addView(firstTv)
        col.addView(W.gap(ctx, 4))
        col.addView(secondTv)
        col.addView(W.gap(ctx, 8))
        val pickRow = Ui.row(ctx)
        pickRow.addView(Ui.btn(ctx, "Pick first", Color.TRANSPARENT, p.text, p) { pick(1) })
        pickRow.addView(Ui.wspace(ctx, 8))
        pickRow.addView(Ui.btn(ctx, "Pick second", Color.TRANSPARENT, p.text, p) { pick(2) })
        col.addView(pickRow)
        col.addView(W.gap(ctx, 8))
        col.addView(Ui.btn(ctx, "Open both in split screen", p.accent, p.bg, p) {
            if (first.isEmpty() || second.isEmpty()) {
                host.toast("Pick both apps first")
            } else {
                logView.text = ""
                External.launchSplit(ctx, first, second) { line -> append(line) }
            }
        })
        col.addView(W.gap(ctx, 6))
        col.addView(logView)
        col.addView(W.gap(ctx, 8))
        col.addView(Ui.tv(ctx, External.HOW_SPLIT, 10.5f, p.dim))

        // ---- floating windows for other apps
        col.addView(W.section(ctx, p, "Floating window for another app"))
        val freeform = External.freeformLikely(ctx)
        val ff = Ui.col(ctx)
        ff.background = Ui.round(p.surface2, Ui.dp(ctx, 14f))
        ff.setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f))
        val ffRow = Ui.row(ctx)
        ffRow.addView(Ui.tv(ctx, "Freeform support", 13f, p.text, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        ffRow.addView(W.badge(ctx, p, if (freeform) "DETECTED" else "NOT OFFERED", if (freeform) p.ok else p.danger))
        ff.addView(ffRow)
        ff.addView(W.gap(ctx, 4))
        ff.addView(Ui.tv(ctx, if (freeform)
            "This device reports freeform windows. Asking an app for a bounded window should work."
        else "This device does not report freeform windows, so Android will open other apps full screen. " +
                "That is a system capability, not something this app can create.", 11f, p.dim))
        ff.addView(W.gap(ctx, 8))
        val ffRow2 = Ui.row(ctx)
        ffRow2.addView(Ui.btn(ctx, "Try floating", Color.TRANSPARENT, p.text, p) {
            if (first.isEmpty()) {
                host.toast("Pick the first app above")
            } else {
                val msg = External.launchFloating(ctx, first, External.defaultFloatingBounds(ctx))
                host.toast(msg)
                append(msg)
            }
        })
        ffRow2.addView(Ui.wspace(ctx, 8))
        ffRow2.addView(Ui.btn(ctx, "Developer options", Color.TRANSPARENT, p.text, p) {
            External.openDeveloperOptions(ctx)
        })
        ff.addView(ffRow2)
        col.addView(ff)
        col.addView(W.gap(ctx, 8))
        col.addView(Ui.tv(ctx, External.HOW_FREEFORM, 10.5f, p.dim))

        col.addView(W.section(ctx, p, "MIUI and HyperOS small window"))
        col.addView(Ui.tv(ctx,
            "Xiaomi phones have a small floating window of their own. No app can start it for another app: " +
            "you open the app, open recent apps, long-press its card and tap the floating window icon. " +
            "The helper can open recent apps for you so this is two taps.", 11f, p.text))
        val mrow = Ui.row(ctx)
        mrow.addView(Ui.btn(ctx, "Show recent apps", Color.TRANSPARENT, p.text, p) {
            val msg = External.showRecents(ctx)
            host.toast(msg)
        })
        mrow.addView(W.badge(ctx, p, if (A11ySplitService.enabled(ctx)) "HELPER ON" else "HELPER OFF",
            if (A11ySplitService.enabled(ctx)) p.ok else p.dim))
        col.addView(mrow)

        // ---- workspace internal split
        col.addView(W.section(ctx, p, "Workspace internal split"))
        col.addView(Ui.tv(ctx, "Two workspace tools side by side or stacked, each in a real floating window " +
                "that you can move and resize. This is the workspace engine, not Android split-screen.",
            10.5f, p.dim))
        col.addView(W.gap(ctx, 8))
        val row2 = Ui.row(ctx)
        row2.addView(Ui.btn(ctx, "Calculator | Notes", Color.TRANSPARENT, p.text, p) {
            host.openModuleSlot("calculator", 0)
            host.openModuleSlot("notes", 1)
        })
        row2.addView(Ui.wspace(ctx, 8))
        row2.addView(Ui.btn(ctx, "Browser | To-do", Color.TRANSPARENT, p.text, p) {
            host.openModuleSlot("browser", 0)
            host.openModuleSlot("todo", 1)
        })
        col.addView(row2)
        col.addView(W.gap(ctx, 8))
        val row3 = Ui.row(ctx)
        row3.addView(Ui.btn(ctx, "Stacked: Calculator / Notes", Color.TRANSPARENT, p.text, p) {
            host.openModuleSlotVertical("calculator", 0)
            host.openModuleSlotVertical("notes", 1)
        })
        col.addView(row3)
        return W.scroll(ctx, col)
    }
}

// ------------------------------------------------------------- compatibility
object CompatModule : WsModule {
    override val id = "compat"
    override val title = "Compatibility"
    override val glyph = Glyphs.COMPAT

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val listCol = Ui.col(ctx)
        fun render() {
            listCol.removeAllViews()
            for (c in Compat.checks(ctx)) {
                val color = when (c.status) {
                    Compat.OK -> p.ok
                    Compat.PARTIAL -> p.warn
                    else -> p.danger
                }
                val card = Ui.col(ctx)
                card.background = Ui.round(p.surface2, Ui.dp(ctx, 12f))
                card.setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 10f), Ui.dp(ctx, 10f), Ui.dp(ctx, 10f))
                val head = Ui.row(ctx)
                head.addView(Ui.tv(ctx, c.name, 12.5f, p.text, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                head.addView(W.badge(ctx, p, when (c.status) {
                    Compat.OK -> "SUPPORTED"
                    Compat.PARTIAL -> "PARTIAL"
                    else -> "UNAVAILABLE"
                }, color))
                card.addView(head)
                card.addView(W.gap(ctx, 4))
                card.addView(Ui.tv(ctx, c.detail, 11f, p.dim))
                if (c.fix != null && c.fixLabel != null) {
                    card.addView(W.gap(ctx, 6))
                    val f = c.fix
                    card.addView(Ui.btn(ctx, c.fixLabel, p.accent, p.bg, p) { f?.invoke(); render() })
                }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.bottomMargin = Ui.dp(ctx, 6f)
                card.layoutParams = lp
                listCol.addView(card)
            }
        }
        col.addView(Ui.tv(ctx, "Device diagnostics", 14f, p.text, true))
        col.addView(W.gap(ctx, 8))
        col.addView(listCol)
        col.addView(W.gap(ctx, 10))
        col.addView(Ui.btn(ctx, "Autostart settings (MIUI / HyperOS)", Color.TRANSPARENT, p.text, p) {
            if (!Compat.openAutostart(ctx)) {
                host.toast("Autostart screen not found; opening app info")
                Compat.openAppDetails(ctx)
            }
        })
        col.addView(W.gap(ctx, 6))
        col.addView(Ui.btn(ctx, "Re-run checks", Color.TRANSPARENT, p.text, p) { render() })
        col.addView(W.gap(ctx, 10))
        col.addView(Ui.tv(ctx, "Autostart and battery screens differ between MIUI versions; if a button does not " +
                "open, use Settings > Apps > Floating Workspace and enable Autostart there.", 10.5f, p.dim))
        render()
        return W.scroll(ctx, col)
    }
}

// ------------------------------------------------------------------ settings
object SettingsModule : WsModule {
    override val id = "settings"
    override val title = "Settings"
    override val glyph = Glyphs.SETTINGS

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val s = Store.settings
        val col = W.body(ctx, p)
        fun commit() {
            Store.save()
            host.refresh()
        }
        col.addView(W.section(ctx, p, "Sidebar"))
        col.addView(W.sliderRow(ctx, p, "Width", s.widthDp, 200, 420, " dp") { v -> s.widthDp = v; commit() })
        col.addView(W.sliderRow(ctx, p, "Transparency", (s.alpha * 100).toInt(), 40, 100, "%") { v ->
            s.alpha = v / 100f; commit()
        })
        col.addView(W.sliderRow(ctx, p, "Edge activation area", s.activationDp, 8, 40, " dp") { v ->
            s.activationDp = v; commit()
        })
        col.addView(W.sliderRow(ctx, p, "Corner radius", s.radiusDp, 4, 32, " dp") { v ->
            s.radiusDp = v; commit()
        })
        val sideRow = Ui.row(ctx)
        sideRow.addView(Ui.tv(ctx, "Edge", 13f, p.text),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sideRow.addView(W.chip(ctx, p, "Left", s.side == "left") { s.side = "left"; commit() })
        sideRow.addView(W.chip(ctx, p, "Right", s.side == "right") { s.side = "right"; commit() })
        col.addView(sideRow)
        val modeRow = Ui.row(ctx)
        modeRow.addView(Ui.tv(ctx, "Activator", 13f, p.text),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        modeRow.addView(W.chip(ctx, p, "Handle", s.handleMode == "handle") { s.handleMode = "handle"; commit() })
        modeRow.addView(W.chip(ctx, p, "Full edge", s.handleMode == "strip") { s.handleMode = "strip"; commit() })
        col.addView(modeRow)
        col.addView(Ui.tv(ctx, "Full edge captures touches along that edge; the handle only captures its own area.",
            10f, p.dim))

        col.addView(W.section(ctx, p, "Behaviour"))
        col.addView(W.switchRow(ctx, p, "Close on outside tap", "", s.closeOutside) { b ->
            s.closeOutside = b; commit()
        })
        col.addView(W.switchRow(ctx, p, "Animations", "Turn off for the lowest CPU use", s.animations) { b ->
            s.animations = b; commit()
        })
        col.addView(W.switchRow(ctx, p, "Haptics", "", s.haptic) { b -> s.haptic = b; commit() })
        col.addView(W.switchRow(ctx, p, "Show recent apps", "", s.showRecents) { b -> s.showRecents = b; commit() })
        col.addView(W.sliderRow(ctx, p, "Auto-hide after", s.autoHideMs / 1000, 0, 30, " s") { v ->
            s.autoHideMs = v * 1000; commit()
        })

        col.addView(W.section(ctx, p, "Other apps"))
        val launchRow = Ui.row(ctx)
        launchRow.addView(Ui.tv(ctx, "Open apps", 13f, p.text),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        for (mode in listOf("full", "float", "split")) {
            val label = when (mode) {
                "float" -> "Floating"
                "split" -> "Split"
                else -> "Full"
            }
            launchRow.addView(W.chip(ctx, p, label, s.appLaunchMode == mode) {
                s.appLaunchMode = mode
                commit()
            })
        }
        col.addView(launchRow)
        col.addView(Ui.tv(ctx, "What a tap on an app in the sidebar does. Floating needs freeform support on " +
                "the device; split needs the split helper.", 10f, p.dim))

        col.addView(W.section(ctx, p, "Performance"))
        val perfRow = Ui.row(ctx)
        for (mode in listOf("battery", "balanced", "performance")) {
            perfRow.addView(W.chip(ctx, p, mode.replaceFirstChar { it.uppercase() }, s.perf == mode) {
                s.perf = mode
                commit()
            })
        }
        col.addView(perfRow)
        col.addView(Ui.tv(ctx, "Battery saver: no animations, throttled refreshes. Performance: all effects on.",
            10f, p.dim))

        col.addView(W.section(ctx, p, "Appearance"))
        val themeRow = Ui.row(ctx)
        themeRow.addView(W.chip(ctx, p, "Dark", s.theme == "dark") { s.theme = "dark"; commit() })
        themeRow.addView(W.chip(ctx, p, "Light", s.theme == "light") { s.theme = "light"; commit() })
        col.addView(themeRow)
        col.addView(W.gap(ctx, 8))
        val accentRow = Ui.row(ctx)
        for (c in listOf(0xFF6C8CFF, 0xFF3ECF8E, 0xFFFFB020, 0xFFFF6B6B, 0xFFB487FF, 0xFF29C7D6)) {
            val sw = View(ctx)
            val cc = c.toInt()
            sw.background = Ui.round(cc, Ui.dp(ctx, 20f),
                if (s.accent == cc) Ui.dp(ctx, 3f) else 0, p.text)
            sw.isClickable = true
            sw.setOnClickListener { s.accent = cc; commit() }
            val lp = LinearLayout.LayoutParams(Ui.dp(ctx, 34f), Ui.dp(ctx, 34f))
            lp.marginEnd = Ui.dp(ctx, 8f)
            sw.layoutParams = lp
            accentRow.addView(sw)
        }
        col.addView(accentRow)
        return W.scroll(ctx, col)
    }
}

// ---------------------------------------------------------------- screenshot
object ShotModule : WsModule {
    override val id = "shot"
    override val title = "Screenshot"
    override val glyph = Glyphs.SHOT

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        col.addView(Ui.tv(ctx, "Screen capture", 14f, p.text, true))
        col.addView(W.gap(ctx, 6))
        col.addView(Ui.tv(ctx, "Android requires your explicit consent for each capture and shows a system dialog. " +
                "The app cannot read the screen silently; that would need a system-level capture service.", 11f, p.dim))
        col.addView(W.gap(ctx, 10))
        col.addView(Ui.btn(ctx, "Start capture", p.accent, p.bg, p) {
            ShotActivity.start(ctx)
        })
        col.addView(W.gap(ctx, 10))
        col.addView(Ui.tv(ctx, "Saved captures appear in Pictures/FloatingWorkspace and are listed in the Files module.",
            10.5f, p.dim))
        return col
    }
}
