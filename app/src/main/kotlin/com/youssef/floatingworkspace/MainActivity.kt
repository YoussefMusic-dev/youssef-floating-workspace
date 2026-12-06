package com.youssef.floatingworkspace

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var p: Palette
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    private var screen = "home"
    private var starting = false

    private val stateListener: () -> Unit = {
        runOnUiThread {
            starting = false
            if (screen == "home") show("home")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        p = Palette.current()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(p.bg)

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.setBackgroundColor(p.surface)
        nav.setPadding(0, Ui.dp(this, 6f), 0, Ui.dp(this, 6f))
        root.addView(nav, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 58f)))

        setContentView(root)
        buildNav()
        show("home")
        if (!NotifHelper.hasPermission(this)) {
            try {
                NotifHelper.request(this)
            } catch (e: Exception) {
            }
        }
    }

    override fun onResume() {
        super.onResume()
        WorkspaceService.addListener(stateListener)
        show(screen)
    }

    override fun onPause() {
        WorkspaceService.removeListener(stateListener)
        super.onPause()
    }

    private fun buildNav() {
        nav.removeAllViews()
        val items = listOf(
            Triple("home", "Home", Glyphs.WORKSPACES),
            Triple("apps", "Apps", Glyphs.APPS),
            Triple("spaces", "Spaces", Glyphs.GROUPS),
            Triple("settings", "Settings", Glyphs.SETTINGS),
            Triple("diag", "Device", Glyphs.COMPAT)
        )
        for ((key, label, glyph) in items) {
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER
            col.isClickable = true
            col.setOnClickListener { show(key) }
            val iv = android.widget.ImageView(this)
            iv.setImageDrawable(GlyphDrawable(glyph, if (screen == key) p.accent else p.dim))
            val pad = Ui.dp(this, 4f)
            iv.setPadding(pad, pad, pad, pad)
            col.addView(iv, LinearLayout.LayoutParams(Ui.dp(this, 22f), Ui.dp(this, 22f)))
            val t = Ui.tv(this, label, 9.5f, if (screen == key) p.accent else p.dim, screen == key)
            t.gravity = Gravity.CENTER
            col.addView(t)
            nav.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
    }

    private fun show(key: String) {
        screen = key
        buildNav()
        content.removeAllViews()
        val body = when (key) {
            "apps" -> screenApps()
            "spaces" -> screenSpaces()
            "settings" -> screenSettings()
            "diag" -> screenDiag()
            else -> screenHome()
        }
        val scroll = ScrollView(this)
        scroll.addView(body)
        content.addView(scroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun body(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(Ui.dp(this, 16f), Ui.dp(this, 18f), Ui.dp(this, 16f), Ui.dp(this, 24f))
        return l
    }

    private fun header(title: String, sub: String): View {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        val t = Ui.tv(this, title, 22f, p.text, true)
        l.addView(t)
        l.addView(Ui.tv(this, sub, 12f, p.dim))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = Ui.dp(this, 14f)
        l.layoutParams = lp
        return l
    }

    // -------------------------------------------------------------------- home
    private fun screenHome(): View {
        val l = body()
        l.addView(header("Floating Workspace", "${Build.MANUFACTURER} ${Build.MODEL} · ${Compat.romName()} · Android ${Build.VERSION.RELEASE}"))

        // status card
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = Ui.gradient(
            Color.argb(255, Color.red(p.accent), Color.green(p.accent), Color.blue(p.accent)),
            0xFF1B2340.toInt(), Ui.dp(this, 22f)
        )
        card.setPadding(Ui.dp(this, 16f), Ui.dp(this, 16f), Ui.dp(this, 16f), Ui.dp(this, 16f))
        val running = WorkspaceService.running
        val status = Ui.tv(this,
            if (running) "Workspace is running" else if (starting) "Starting..." else "Workspace is stopped",
            16f, Color.WHITE, true)
        card.addView(status)
        card.addView(Ui.tv(this,
            if (running) "The sidebar handle sits on the ${Store.settings.side} edge. Drag it inward or tap it."
            else if (starting) "Waiting for the foreground service to come up."
            else "Start it to get the floating sidebar and windows over other apps.",
            11.5f, Color.argb(220, 255, 255, 255)))
        card.addView(Ui.space(this, 12))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(Ui.btn(this, if (running) "Stop" else "Start", Color.WHITE, 0xFF16203A.toInt(), p) {
            if (WorkspaceService.running) {
                starting = false
                WorkspaceService.stop(this)
                show("home")
            } else if (!Compat.hasOverlay(this)) {
                Compat.openOverlaySettings(this)
                Ui.toastShort(this, "Grant display over other apps first")
            } else {
                starting = true
                WorkspaceService.start(this)
                show("home")
                content.postDelayed({
                    starting = false
                    if (screen == "home") show("home")
                }, 1500)
            }
        })
        row.addView(Ui.wspace(this, 8))
        row.addView(Ui.btn(this, "Open sidebar", Color.TRANSPARENT, Color.WHITE, p) {
            if (!WorkspaceService.running) WorkspaceService.start(this)
            WorkspaceService.toggle(this)
        })
        card.addView(row)
        val clp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        clp.bottomMargin = Ui.dp(this, 14f)
        l.addView(card, clp)

        // setup checklist
        l.addView(W.section(this, p, "Setup checklist"))
        val checks = listOf(
            Triple("Display over other apps", Compat.hasOverlay(this)) { Compat.openOverlaySettings(this) },
            Triple("Notifications", NotifHelper.hasPermission(this)) { NotifHelper.request(this) },
            Triple("Battery optimisation exemption", Compat.batteryIgnored(this)) { Compat.openBatterySettings(this) },
            Triple("Notification access (history)", Compat.hasNotifAccess(this)) { Compat.openNotifAccessSettings(this) },
            Triple("Autostart (MIUI / HyperOS)", false) {
                if (!Compat.openAutostart(this)) Compat.openAppDetails(this)
            }
        )
        for ((label, ok, fix) in checks) {
            val rowc = LinearLayout(this)
            rowc.orientation = LinearLayout.HORIZONTAL
            rowc.gravity = Gravity.CENTER_VERTICAL
            rowc.setPadding(Ui.dp(this, 12f), Ui.dp(this, 11f), Ui.dp(this, 12f), Ui.dp(this, 11f))
            rowc.background = Ui.round(p.surface, Ui.dp(this, 14f))
            val dot = View(this)
            dot.background = Ui.round(if (ok) p.ok else p.warn, Ui.dp(this, 5f))
            rowc.addView(dot, LinearLayout.LayoutParams(Ui.dp(this, 10f), Ui.dp(this, 10f)))
            val tv = Ui.tv(this, label, 13f, p.text)
            val tlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            tlp.marginStart = Ui.dp(this, 10f)
            rowc.addView(tv, tlp)
            if (!ok) {
                rowc.addView(Ui.btn(this, "Fix", p.accent, p.bg, p) { fix(); show("home") })
            } else {
                rowc.addView(W.badge(this, p, "OK", p.ok))
            }
            rowc.isClickable = true
            rowc.setOnClickListener { fix() }
            val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            rlp.bottomMargin = Ui.dp(this, 6f)
            l.addView(rowc, rlp)
        }
        l.addView(Ui.tv(this, "Autostart cannot be read by an app, so it always shows as a manual step. " +
                "Open it once and allow Floating Workspace.", 10.5f, p.dim))

        // tools
        l.addView(W.section(this, p, "Tools"))
        val grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        val cols = 4
        var rowG: LinearLayout? = null
        Modules.all.forEachIndexed { i, m ->
            if (i % cols == 0) {
                rowG = LinearLayout(this)
                rowG!!.orientation = LinearLayout.HORIZONTAL
                val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                rlp.bottomMargin = Ui.dp(this, 10f)
                grid.addView(rowG, rlp)
            }
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER
            cell.isClickable = true
            cell.setOnClickListener { openModule(m.id) }
            cell.addView(Ui.glyph(this, m.glyph, p.surface2, p.accent, 44, 14f))
            val t = Ui.tv(this, m.title, 9.5f, p.dim)
            t.gravity = Gravity.CENTER
            t.maxLines = 1
            cell.addView(t)
            rowG!!.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        l.addView(grid)
        l.addView(Ui.tv(this, "Each tool opens as a real floating window over whatever app you are in.",
            10.5f, p.dim))

        // instructions
        l.addView(W.section(this, p, "On the phone"))
        val steps = listOf(
            "1. Grant Display over other apps: without it nothing can float.",
            "2. Tap Start. A handle appears on the chosen edge.",
            "3. Tap or drag the handle inward to open the sidebar.",
            "4. Long-press the handle for quick actions; swipe up on it for workspaces.",
            "5. In MIUI/HyperOS also allow Autostart and set Battery saver to No restrictions.",
            "6. Android can still stop any background service; the notification keeps it alive as long as the system allows."
        )
        for (s in steps) {
            l.addView(Ui.tv(this, s, 12f, p.text))
            l.addView(Ui.space(this, 6))
        }
        return l
    }

    private fun openModule(id: String) {
        if (!Compat.hasOverlay(this)) {
            Ui.toastShort(this, "Grant display over other apps first")
            Compat.openOverlaySettings(this)
            return
        }
        WorkspaceService.openModule(this, id)
        Ui.toastShort(this, "Opening " + Modules.titleOf(id))
    }

    // -------------------------------------------------------------------- apps
    private fun screenApps(): View {
        val l = body()
        l.addView(header("Apps", "Everything installed, plus what is on the sidebar"))
        val search = W.field(this, p, "Filter apps")
        l.addView(search)
        l.addView(Ui.space(this, 10))
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        l.addView(list)

        fun render(q: String) {
            list.removeAllViews()
            val all = Apps.launchable(this)
            val filtered = if (q.isBlank()) all else all.filter { it.label.lowercase().contains(q.lowercase()) }
            for (a in filtered.take(150)) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(Ui.dp(this, 6f), Ui.dp(this, 8f), Ui.dp(this, 6f), Ui.dp(this, 8f))
                row.addView(Ui.appIcon(this, a.pkg, 36))
                val col = LinearLayout(this)
                col.orientation = LinearLayout.VERTICAL
                col.addView(Ui.tv(this, a.label, 13f, p.text))
                col.addView(Ui.tv(this, a.pkg, 10f, p.dim))
                val clp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                clp.marginStart = Ui.dp(this, 10f)
                row.addView(col, clp)
                val inSide = Store.contains("app:${a.pkg}/${a.cls}")
                row.addView(Ui.btn(this, if (inSide) "On sidebar" else "Add", if (inSide) Color.TRANSPARENT else p.accent,
                    if (inSide) p.dim else p.bg, p) {
                    if (inSide) Store.removeItem(Item.app(a.pkg, a.cls, a.label))
                    else Store.addItem(Item.app(a.pkg, a.cls, a.label))
                    render(search.text.toString())
                })
                row.isClickable = true
                row.setOnClickListener { Apps.launch(this, a.pkg, a.cls) }
                list.addView(row)
            }
            if (filtered.isEmpty()) list.addView(Ui.tv(this, "No apps match.", 12f, p.dim))
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { render(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        render("")
        return l
    }

    // ------------------------------------------------------------------ spaces
    private fun screenSpaces(): View {
        val l = body()
        l.addView(header("Workspaces", "Profiles for the sidebar, groups and saved layouts"))
        for (w in Store.workspaces) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.background = Ui.round(p.surface, Ui.dp(this, 16f))
            card.setPadding(Ui.dp(this, 14f), Ui.dp(this, 14f), Ui.dp(this, 14f), Ui.dp(this, 14f))
            val top = LinearLayout(this)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            top.addView(Ui.glyph(this, Glyphs.WORKSPACES, w.accent, p.bg, 34, 11f))
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.addView(Ui.tv(this, w.name, 14f, p.text, true))
            col.addView(Ui.tv(this, "${w.items.size} items · ${w.layouts.size} layouts · ${w.groupIds.size} groups", 10.5f, p.dim))
            val clp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            clp.marginStart = Ui.dp(this, 10f)
            top.addView(col, clp)
            if (w.id == Store.activeId) top.addView(W.badge(this, p, "ACTIVE", p.ok))
            card.addView(top)
            card.addView(Ui.space(this, 10))
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.addView(Ui.btn(this, "Activate", p.accent, p.bg, p) {
                Store.setActive(w.id)
                WorkspaceService.openModule(this, "workspaces")
                show("spaces")
            })
            row.addView(Ui.wspace(this, 8))
            row.addView(Ui.btn(this, "Duplicate", Color.TRANSPARENT, p.text, p) {
                val copy = Workspace.fromJson(w.toJson())
                copy.id = uid()
                copy.name = w.name + " copy"
                Store.workspaces.add(copy)
                Store.save()
                show("spaces")
            })
            row.addView(Ui.wspace(this, 8))
            row.addView(Ui.btn(this, "Delete", Color.TRANSPARENT, p.danger, p) {
                if (Store.workspaces.size > 1) {
                    Store.workspaces.removeAll { it.id == w.id }
                    if (Store.activeId == w.id) Store.activeId = Store.workspaces[0].id
                    Store.save()
                    show("spaces")
                } else Ui.toastShort(this, "Keep at least one workspace")
            })
            card.addView(row)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = Ui.dp(this, 10f)
            l.addView(card, lp)
        }
        l.addView(Ui.btn(this, "New workspace", p.accent, p.bg, p) {
            val w = Workspace()
            w.name = "Workspace ${Store.workspaces.size + 1}"
            w.accent = p.accent
            w.items.addAll(Store.active().items.take(6))
            Store.workspaces.add(w)
            Store.save()
            show("spaces")
        })
        l.addView(Ui.space(this, 12))
        l.addView(W.section(this, p, "Groups"))
        for (g in Store.groups) {
            l.addView(W.item(this, p, Ui.glyph(this, Glyphs.GROUPS, p.surface2, p.accent, 32),
                g.name, "${g.pkgs.size} apps") {
                val handler = android.os.Handler(android.os.Looper.getMainLooper())
                g.pkgs.forEachIndexed { i, pkg ->
                    handler.postDelayed({ Apps.launch(this, pkg, "") }, (i * g.delayMs).toLong())
                }
            })
        }
        l.addView(Ui.btn(this, "New group", Color.TRANSPARENT, p.text, p) {
            val g = Group()
            g.name = "Group ${Store.groups.size + 1}"
            Store.groups.add(g)
            Store.save()
            show("spaces")
        })
        return l
    }

    // ---------------------------------------------------------------- settings
    private fun screenSettings(): View {
        val l = body()
        val s = Store.settings
        l.addView(header("Settings", "Applies to the sidebar and every window"))
        fun commit() {
            Store.save()
            WorkspaceService.running.let { }
            try {
                startService(Intent(this, WorkspaceService::class.java).setAction(WorkspaceService.ACTION_REFRESH))
            } catch (e: Exception) {
            }
        }
        l.addView(W.section(this, p, "Sidebar"))
        l.addView(W.sliderRow(this, p, "Width", s.widthDp, 200, 420, " dp") { v -> s.widthDp = v; commit() })
        l.addView(W.sliderRow(this, p, "Opacity", (s.alpha * 100).toInt(), 40, 100, "%") { v ->
            s.alpha = v / 100f; commit()
        })
        l.addView(W.sliderRow(this, p, "Edge activation", s.activationDp, 8, 40, " dp") { v ->
            s.activationDp = v; commit()
        })
        l.addView(W.sliderRow(this, p, "Corner radius", s.radiusDp, 4, 32, " dp") { v -> s.radiusDp = v; commit() })
        val side = LinearLayout(this)
        side.orientation = LinearLayout.HORIZONTAL
        side.gravity = Gravity.CENTER_VERTICAL
        side.addView(Ui.tv(this, "Edge", 13f, p.text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        side.addView(W.chip(this, p, "Left", s.side == "left") { s.side = "left"; commit(); show("settings") })
        side.addView(W.chip(this, p, "Right", s.side == "right") { s.side = "right"; commit(); show("settings") })
        l.addView(side)
        val mode = LinearLayout(this)
        mode.orientation = LinearLayout.HORIZONTAL
        mode.gravity = Gravity.CENTER_VERTICAL
        mode.addView(Ui.tv(this, "Activator", 13f, p.text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        mode.addView(W.chip(this, p, "Handle", s.handleMode == "handle") { s.handleMode = "handle"; commit(); show("settings") })
        mode.addView(W.chip(this, p, "Full edge", s.handleMode == "strip") { s.handleMode = "strip"; commit(); show("settings") })
        l.addView(mode)

        l.addView(W.section(this, p, "Other apps"))
        val launch = LinearLayout(this)
        launch.orientation = LinearLayout.HORIZONTAL
        launch.gravity = Gravity.CENTER_VERTICAL
        launch.addView(Ui.tv(this, "Open apps", 13f, p.text),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        for (mode in listOf("full", "float", "split")) {
            val label = when (mode) {
                "float" -> "Floating"
                "split" -> "Split"
                else -> "Full"
            }
            launch.addView(W.chip(this, p, label, s.appLaunchMode == mode) {
                s.appLaunchMode = mode
                commit()
                show("settings")
            })
        }
        l.addView(launch)
        l.addView(Ui.tv(this, "Floating opens another app in a bounded window when the device supports " +
                "freeform. Split asks Android for split screen through the accessibility helper.", 10.5f, p.dim))

        l.addView(W.section(this, p, "Behaviour"))
        l.addView(W.switchRow(this, p, "Close on outside tap", "", s.closeOutside) { b -> s.closeOutside = b; commit() })
        l.addView(W.switchRow(this, p, "Animations", "", s.animations) { b -> s.animations = b; commit() })
        l.addView(W.switchRow(this, p, "Haptics", "", s.haptic) { b -> s.haptic = b; commit() })
        l.addView(W.sliderRow(this, p, "Auto-hide", s.autoHideMs / 1000, 0, 30, " s") { v -> s.autoHideMs = v * 1000; commit() })

        l.addView(W.section(this, p, "Performance"))
        val perf = LinearLayout(this)
        perf.orientation = LinearLayout.HORIZONTAL
        for (m in listOf("battery", "balanced", "performance")) {
            perf.addView(W.chip(this, p, m.replaceFirstChar { it.uppercase() }, s.perf == m) {
                s.perf = m; commit(); show("settings")
            })
        }
        l.addView(perf)

        l.addView(W.section(this, p, "Appearance"))
        val theme = LinearLayout(this)
        theme.orientation = LinearLayout.HORIZONTAL
        theme.addView(W.chip(this, p, "Dark", s.theme == "dark") { s.theme = "dark"; commit(); p = Palette.current(); show("settings") })
        theme.addView(W.chip(this, p, "Light", s.theme == "light") { s.theme = "light"; commit(); p = Palette.current(); show("settings") })
        l.addView(theme)
        l.addView(Ui.space(this, 8))
        val accents = LinearLayout(this)
        accents.orientation = LinearLayout.HORIZONTAL
        for (c in listOf(0xFF6C8CFF, 0xFF3ECF8E, 0xFFFFB020, 0xFFFF6B6B, 0xFFB487FF, 0xFF29C7D6)) {
            val cc = c.toInt()
            val sw = View(this)
            sw.background = Ui.round(cc, Ui.dp(this, 22f), if (s.accent == cc) Ui.dp(this, 3f) else 0, p.text)
            sw.isClickable = true
            sw.setOnClickListener { s.accent = cc; commit(); p = Palette.current(); show("settings") }
            val lp = LinearLayout.LayoutParams(Ui.dp(this, 38f), Ui.dp(this, 38f))
            lp.marginEnd = Ui.dp(this, 8f)
            accents.addView(sw, lp)
        }
        l.addView(accents)
        return l
    }

    // ------------------------------------------------------------- diagnostics
    private fun screenDiag(): View {
        val l = body()
        l.addView(header("Device diagnostics", "What this device and ROM actually allow"))
        for (c in Compat.checks(this)) {
            val color = when (c.status) {
                Compat.OK -> p.ok
                Compat.PARTIAL -> p.warn
                else -> p.danger
            }
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.background = Ui.round(p.surface, Ui.dp(this, 14f))
            card.setPadding(Ui.dp(this, 12f), Ui.dp(this, 12f), Ui.dp(this, 12f), Ui.dp(this, 12f))
            val top = LinearLayout(this)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            top.addView(Ui.tv(this, c.name, 13f, p.text, true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(W.badge(this, p, when (c.status) {
                Compat.OK -> "SUPPORTED"
                Compat.PARTIAL -> "PARTIAL"
                else -> "UNAVAILABLE"
            }, color))
            card.addView(top)
            card.addView(Ui.space(this, 4))
            card.addView(Ui.tv(this, c.detail, 11.5f, p.dim))
            if (c.fix != null && c.fixLabel != null) {
                card.addView(Ui.space(this, 8))
                val f = c.fix
                card.addView(Ui.btn(this, c.fixLabel, p.accent, p.bg, p) { f?.invoke(); show("diag") })
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = Ui.dp(this, 8f)
            l.addView(card, lp)
        }
        l.addView(Ui.space(this, 6))
        l.addView(Ui.btn(this, "Open autostart settings", Color.TRANSPARENT, p.text, p) {
            if (!Compat.openAutostart(this)) {
                Ui.toastShort(this, "Autostart screen not found; opening app info")
                Compat.openAppDetails(this)
            }
        })
        l.addView(Ui.space(this, 8))
        l.addView(Ui.btn(this, "Re-run checks", p.accent, p.bg, p) { show("diag") })
        l.addView(Ui.space(this, 10))
        l.addView(Ui.tv(this, "MIUI and HyperOS build their own screens for autostart and battery. Their names change " +
                "between versions, so the buttons above try several intents and fall back to app info.", 10.5f, p.dim))
        return l
    }
}
