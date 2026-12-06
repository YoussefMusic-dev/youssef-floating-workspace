package com.youssef.floatingworkspace

import android.content.ClipData
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.DragEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Floating edge sidebar: activator handle, expandable panel, search, favourites, recents, folders, drag reorder. */
class Sidebar(val svc: WorkspaceService) {

    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: FrameLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var panel: LinearLayout? = null
    private var dim: View? = null
    private var gridHolder: LinearLayout? = null
    private var searchField: EditText? = null
    private var query: String = ""
    private var tab: String = "all"
    var isOpen = false
        private set
    private var attached = false
    private val handler = Handler(Looper.getMainLooper())

    private fun dp(v: Float): Int = Ui.dp(svc, v)

    private fun screen(): Point {
        val p = Point()
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            p.x = b.width(); p.y = b.height()
        } else {
            wm.defaultDisplay.getRealSize(p)
        }
        return p
    }

    private fun statusBarHeight(): Int {
        val id = svc.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) svc.resources.getDimensionPixelSize(id) else dp(24f)
    }

    // ------------------------------------------------------------------ attach
    fun attach() {
        if (attached) return
        val p = Palette.current()
        val sc = screen()
        val rootView = FrameLayout(svc)
        val params = WindowManager.LayoutParams(
            if (Store.settings.handleMode == "strip") dp(Store.settings.activationDp.toFloat()) else dp(Store.settings.handleDp.toFloat() + 6f),
            if (Store.settings.handleMode == "strip") ViewGroup.LayoutParams.MATCH_PARENT else dp(140f),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = if (Store.settings.side == "right") sc.x - params.width else 0
        params.y = if (Store.settings.handleMode == "strip") 0 else (sc.y - dp(140f)) / 2
        lp = params
        root = rootView
        rootView.addView(buildHandle(), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        try {
            wm.addView(rootView, params)
            attached = true
        } catch (e: Exception) {
            Ui.toastShort(svc, "Sidebar could not be added: " + (e.message ?: ""))
        }
    }

    fun detach() {
        try {
            root?.let { wm.removeViewImmediate(it) }
        } catch (e: Exception) {
        }
        root = null
        attached = false
        isOpen = false
    }

    fun refresh() {
        if (!attached) return
        if (isOpen) buildPanel() else rebuildHandle()
    }

    private fun rebuildHandle() {
        val r = root ?: return
        r.removeAllViews()
        r.addView(buildHandle(), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    // ------------------------------------------------------------------ handle
    private fun buildHandle(): View {
        val p = Palette.current()
        val strip = Store.settings.handleMode == "strip"
        val holder = FrameLayout(svc)
        val h = LinearLayout(svc)
        h.orientation = LinearLayout.VERTICAL
        h.gravity = Gravity.CENTER
        h.background = Ui.round(
            Color.argb(210, Color.red(p.surface2), Color.green(p.surface2), Color.blue(p.surface2)),
            dp(14f), dp(1f), Color.argb(90, Color.red(p.accent), Color.green(p.accent), Color.blue(p.accent))
        )
        if (!strip) {
            val grip = View(svc)
            grip.background = Ui.round(p.accent, dp(2f))
            val glp = LinearLayout.LayoutParams(dp(3f), dp(48f))
            h.addView(grip, glp)
            val chev = ImageView(svc)
            chev.setImageDrawable(GlyphDrawable(if (Store.settings.side == "right") Glyphs.ARROW else Glyphs.ARROW, p.dim))
            val cp = dp(4f)
            chev.setPadding(cp, cp, cp, cp)
            chev.rotation = if (Store.settings.side == "right") 180f else 0f
            val clp = LinearLayout.LayoutParams(dp(16f), dp(16f))
            clp.topMargin = dp(4f)
            h.addView(chev, clp)
        }
        val holderLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        holder.addView(h, holderLp)

        var downX = 0f
        var downY = 0f
        var downTime = 0L
        var moved = false
        var longFired = false
        val longPress = Runnable {
            if (!moved) {
                longFired = true
                quickActions()
            }
        }
        h.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY; downTime = System.currentTimeMillis()
                    moved = false; longFired = false
                    handler.postDelayed(longPress, 500)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (Math.abs(dx) > dp(8f) || Math.abs(dy) > dp(8f)) {
                        moved = true
                        handler.removeCallbacks(longPress)
                    }
                    val inward = if (Store.settings.side == "right") -dx else dx
                    if (inward > dp(14f) / Store.settings.sensitivity) {
                        openPanel()
                        return@setOnTouchListener true
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPress)
                    if (longFired) return@setOnTouchListener true
                    val dy = ev.rawY - downY
                    val dt = System.currentTimeMillis() - downTime
                    if (!moved && dt < 300) {
                        val now = System.currentTimeMillis()
                        if (now - lastTap < 320) {
                            lastTap = 0
                            openPanel()
                        } else {
                            lastTap = now
                            openPanel()
                        }
                    } else if (dy < -dp(40f) && Math.abs(ev.rawX - downX) < dp(30f)) {
                        svc.engine.openModule("workspaces")
                    }
                    true
                }
                else -> false
            }
        }
        return holder
    }

    private var lastTap = 0L

    // ------------------------------------------------------------------- panel
    private fun openPanel() {
        if (isOpen) return
        isOpen = true
        val sc = screen()
        val params = lp ?: return
        params.width = ViewGroup.LayoutParams.MATCH_PARENT
        params.height = ViewGroup.LayoutParams.MATCH_PARENT
        params.x = 0
        params.y = 0
        params.flags = WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        buildPanel()
        try {
            wm.updateViewLayout(root, params)
        } catch (e: Exception) {
        }
        val pn = panel
        if (pn != null && Store.settings.animations && Store.settings.perf != "battery") {
            pn.translationX = if (Store.settings.side == "right") pn.width.toFloat() else -pn.width.toFloat()
            pn.animate().translationX(0f).setDuration(170).start()
        }
        if (Store.settings.autoHideMs > 0) {
            handler.postDelayed({ if (isOpen) closePanel() }, Store.settings.autoHideMs.toLong())
        }
    }

    fun closePanel() {
        if (!isOpen) return
        isOpen = false
        val sc = screen()
        val params = lp ?: return
        val pn = panel
        val finish = Runnable {
            params.width = if (Store.settings.handleMode == "strip") dp(Store.settings.activationDp.toFloat())
            else dp(Store.settings.handleDp.toFloat() + 6f)
            params.height = if (Store.settings.handleMode == "strip") ViewGroup.LayoutParams.MATCH_PARENT else dp(140f)
            params.x = if (Store.settings.side == "right") sc.x - params.width else 0
            params.y = if (Store.settings.handleMode == "strip") 0 else (sc.y - dp(140f)) / 2
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            root?.removeAllViews()
            root?.addView(buildHandle(), FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            try {
                wm.updateViewLayout(root, params)
            } catch (e: Exception) {
            }
        }
        if (pn != null && Store.settings.animations && Store.settings.perf != "battery") {
            pn.animate().translationX(if (Store.settings.side == "right") pn.width.toFloat() else -pn.width.toFloat())
                .setDuration(140).withEndAction(finish).start()
        } else {
            finish.run()
        }
    }

    fun toggle() {
        if (isOpen) closePanel() else openPanel()
    }

    private fun buildPanel() {
        val p = Palette.current()
        val r = root ?: return
        r.removeAllViews()
        val sc = screen()

        val dimView = View(svc)
        dimView.setBackgroundColor(Color.argb(90, 0, 0, 0))
        dimView.isClickable = true
        dimView.setOnClickListener { if (Store.settings.closeOutside) closePanel() }
        r.addView(dimView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        dim = dimView

        val panelView = LinearLayout(svc)
        panelView.orientation = LinearLayout.VERTICAL
        val width = Math.min(dp(Store.settings.widthDp.toFloat()), sc.x - dp(40f))
        val alpha = (Store.settings.alpha * 255).toInt()
        panelView.background = Ui.round(
            Color.argb(alpha, Color.red(p.surface), Color.green(p.surface), Color.blue(p.surface)),
            dp(Store.settings.radiusDp.toFloat())
        )
        val flp = FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT)
        flp.gravity = if (Store.settings.side == "right") Gravity.END else Gravity.START
        panelView.layoutParams = flp
        panelView.setPadding(dp(10f), statusBarHeight() + dp(8f), dp(10f), dp(10f))
        panelView.isClickable = true

        // header
        val head = LinearLayout(svc)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val ws = Store.active()
        val mark = FrameLayout(svc)
        val iv = ImageView(svc)
        iv.setImageDrawable(GlyphDrawable(Glyphs.WORKSPACES, ws.accent))
        val mp = dp(5f)
        iv.setPadding(mp, mp, mp, mp)
        mark.addView(iv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        head.addView(mark, LinearLayout.LayoutParams(dp(26f), dp(26f)))
        val nameCol = LinearLayout(svc)
        nameCol.orientation = LinearLayout.VERTICAL
        val nameTv = Ui.tv(svc, ws.name, 14f, p.text, true)
        nameTv.maxLines = 1
        nameCol.addView(nameTv)
        val countTv = Ui.tv(svc, "${ws.items.size} items", 10f, p.dim)
        nameCol.addView(countTv)
        val nlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        nlp.marginStart = dp(8f)
        head.addView(nameCol, nlp)
        head.addView(iconButton(Glyphs.SETTINGS, p.dim) { svc.engine.openModule("settings") })
        head.addView(iconButton(Glyphs.CLOSE, p.dim) { closePanel() })
        panelView.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // search
        val search = W.field(svc, p, "Search apps and tools")
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f)
        searchField = search
        val slp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        slp.topMargin = dp(10f)
        panelView.addView(search, slp)
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                query = s?.toString() ?: ""
                fillGrid()
            }

            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        // tabs
        val tabs = LinearLayout(svc)
        tabs.orientation = LinearLayout.HORIZONTAL
        val tlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        tlp.topMargin = dp(8f)
        panelView.addView(tabs, tlp)
        fun renderTabs() {
            tabs.removeAllViews()
            for ((key, label) in listOf(Pair("all", "All"), Pair("fav", "Favourites"), Pair("recent", "Recent"))) {
                tabs.addView(W.chip(svc, p, label, tab == key) {
                    tab = key
                    renderTabs()
                    fillGrid()
                })
            }
        }
        renderTabs()

        // how external apps open from here
        val modeCap = Ui.tv(svc, "OPEN OTHER APPS AS", 9.5f, p.dim, true)
        val capLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        capLp.topMargin = dp(10f)
        panelView.addView(modeCap, capLp)
        val modeRow = LinearLayout(svc)
        modeRow.orientation = LinearLayout.HORIZONTAL
        modeRow.gravity = Gravity.CENTER_VERTICAL
        val mlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        mlp.topMargin = dp(8f)
        panelView.addView(modeRow, mlp)
        for ((key, label) in listOf(Pair("full", "Full"), Pair("float", "Floating"), Pair("split", "Split"))) {
            modeRow.addView(W.chip(svc, p, label, Store.settings.appLaunchMode == key) {
                Store.settings.appLaunchMode = key
                Store.save()
                if (key == "split" && !A11ySplitService.enabled(svc)) explainSplit()
                buildPanel()
            })
        }

        // grid
        val scroll = ScrollView(svc)
        val grid = LinearLayout(svc)
        grid.orientation = LinearLayout.VERTICAL
        gridHolder = grid
        scroll.addView(grid, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val glp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        glp.topMargin = dp(8f)
        panelView.addView(scroll, glp)

        // footer
        val foot = LinearLayout(svc)
        foot.orientation = LinearLayout.HORIZONTAL
        foot.gravity = Gravity.CENTER_VERTICAL
        val flp2 = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        flp2.topMargin = dp(6f)
        panelView.addView(foot, flp2)
        foot.addView(footerButton("Apps", Glyphs.APPS) { svc.engine.openModule("appmanager") },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        foot.addView(footerButton("Spaces", Glyphs.WORKSPACES) { svc.engine.openModule("workspaces") },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        foot.addView(footerButton("Groups", Glyphs.GROUPS) { svc.engine.openModule("groups") },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        foot.addView(footerButton("More", Glyphs.MENU) { editMode() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        panel = panelView
        r.addView(panelView)
        fillGrid()
    }

    private fun iconButton(glyph: String, color: Int, on: () -> Unit): View {
        val f = FrameLayout(svc)
        val img = ImageView(svc)
        img.setImageDrawable(GlyphDrawable(glyph, color))
        val pad = dp(6f)
        img.setPadding(pad, pad, pad, pad)
        f.addView(img, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        f.isClickable = true
        f.setOnClickListener { on() }
        f.layoutParams = LinearLayout.LayoutParams(dp(30f), dp(30f))
        return f
    }

    private fun footerButton(label: String, glyph: String, on: () -> Unit): View {
        val p = Palette.current()
        val col = LinearLayout(svc)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.isClickable = true
        col.setOnClickListener { on() }
        val img = ImageView(svc)
        img.setImageDrawable(GlyphDrawable(glyph, p.dim))
        val pad = dp(4f)
        img.setPadding(pad, pad, pad, pad)
        col.addView(img, LinearLayout.LayoutParams(dp(20f), dp(20f)))
        val t = Ui.tv(svc, label, 9.5f, p.dim)
        t.gravity = Gravity.CENTER
        col.addView(t)
        return col
    }

    // -------------------------------------------------------------------- grid
    private fun fillGrid() {
        val p = Palette.current()
        val grid = gridHolder ?: return
        grid.removeAllViews()
        val ws = Store.active()
        val cols = Store.settings.gridCols.coerceIn(3, 5)
        val list = when (tab) {
            "fav" -> ws.items.filter { it.fav }
            "recent" -> Store.recents.mapNotNull { pkg ->
                val a = Apps.launchable(svc).firstOrNull { it.pkg == pkg }
                if (a == null) null else Item.app(a.pkg, a.cls, a.label)
            }
            else -> ws.items
        }
        val filtered = if (query.isBlank()) list else list.filter {
            it.label.lowercase().contains(query.lowercase()) ||
                    it.pkg.lowercase().contains(query.lowercase()) ||
                    it.module.lowercase().contains(query.lowercase())
        }
        if (filtered.isEmpty()) {
            grid.addView(Ui.tv(svc, if (query.isBlank()) "Nothing here yet. Add apps from the Apps tool."
            else "No match for \"$query\".", 12f, p.dim))
            return
        }
        var row = LinearLayout(svc)
        row.orientation = LinearLayout.HORIZONTAL
        var col = 0
        for (item in filtered) {
            if (col == 0) {
                row = LinearLayout(svc)
                row.orientation = LinearLayout.HORIZONTAL
                val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                rlp.bottomMargin = dp(6f)
                grid.addView(row, rlp)
            }
            val cell = buildCell(item, ws)
            val clp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            row.addView(cell, clp)
            col++
            if (col >= cols) col = 0
        }
        if (col != 0) {
            for (i in col until cols) {
                val filler = View(svc)
                row.addView(filler, LinearLayout.LayoutParams(0, 1, 1f))
            }
        }
    }

    private fun buildCell(item: Item, ws: Workspace): View {
        val p = Palette.current()
        val cell = LinearLayout(svc)
        cell.orientation = LinearLayout.VERTICAL
        cell.gravity = Gravity.CENTER
        cell.setPadding(0, dp(6f), 0, dp(6f))
        val iconHolder = FrameLayout(svc)
        val iconView: View = when (item.type) {
            "module" -> Ui.glyph(svc, Modules.glyphOf(item.module),
                if (item.color != 0) item.color else Color.argb(38, Color.red(p.accent), Color.green(p.accent), Color.blue(p.accent)),
                if (item.color != 0) p.bg else p.accent, 46, 15f)
            "folder" -> Ui.glyph(svc, Glyphs.FOLDER, Color.argb(38, Color.red(p.accent), Color.green(p.accent), Color.blue(p.accent)), p.accent, 46, 15f)
            else -> Ui.appIcon(svc, item.pkg, 46)
        }
        iconHolder.addView(iconView)
        cell.addView(iconHolder, LinearLayout.LayoutParams(dp(48f), dp(48f)))
        val label = Ui.tv(svc, if (item.type == "module") Modules.titleOf(item.module) else item.label, 10f, p.text)
        label.maxLines = 1
        label.gravity = Gravity.CENTER
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        cell.addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        cell.isClickable = true
        cell.setOnClickListener {
            if (Store.settings.haptic) cell.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            when (item.type) {
                "module" -> svc.engine.openModule(item.module)
                "folder" -> openFolder(item)
                else -> when (Store.settings.appLaunchMode) {
                    "float" -> {
                        val msg = External.launchFloating(svc, item.pkg, External.defaultFloatingBounds(svc))
                        Ui.toastShort(svc, msg)
                        if (Store.settings.closeOutside) closePanel()
                    }
                    "split" -> pickSecond(item.pkg)
                    else -> {
                        Apps.launch(svc, item.pkg, item.cls)
                        if (Store.settings.closeOutside) closePanel()
                    }
                }
            }
        }
        cell.setOnLongClickListener {
            val data = ClipData.newPlainText("item", item.key())
            cell.startDragAndDrop(data, View.DragShadowBuilder(cell), item, 0)
            true
        }
        cell.setOnDragListener { _, ev ->
            when (ev.action) {
                DragEvent.ACTION_DRAG_STARTED -> true
                DragEvent.ACTION_DRAG_ENTERED -> {
                    cell.alpha = 0.5f
                    true
                }
                DragEvent.ACTION_DRAG_EXITED -> {
                    cell.alpha = 1f
                    true
                }
                DragEvent.ACTION_DROP -> {
                    cell.alpha = 1f
                    val dragged = ev.localState as? Item
                    if (dragged != null && dragged.key() != item.key()) {
                        val idxTarget = ws.items.indexOfFirst { it.key() == item.key() }
                        val idxFrom = ws.items.indexOfFirst { it.key() == dragged.key() }
                        if (idxFrom >= 0 && idxTarget >= 0) {
                            ws.items.removeAt(idxFrom)
                            ws.items.add(idxTarget, dragged)
                            Store.save()
                            fillGrid()
                        }
                    }
                    true
                }
                DragEvent.ACTION_DRAG_ENDED -> {
                    cell.alpha = 1f
                    true
                }
                else -> false
            }
        }
        return cell
    }

    private fun openFolder(folder: Item) {
        val p = Palette.current()
        val names = folder.children.map { if (it.type == "module") Modules.titleOf(it.module) else it.label }
        if (names.isEmpty()) {
            Ui.toastShort(svc, "Folder is empty")
            return
        }
        android.app.AlertDialog.Builder(svc)
            .setTitle(folder.label)
            .setItems(names.toTypedArray()) { _, i ->
                val child = folder.children[i]
                when (child.type) {
                    "module" -> svc.engine.openModule(child.module)
                    "folder" -> openFolder(child)
                    else -> Apps.launch(svc, child.pkg, child.cls)
                }
            }
            .showOverlay(svc)
    }

    private fun explainSplit() {
        val p = Palette.current()
        android.app.AlertDialog.Builder(svc)
            .setTitle("Split screen needs the helper")
            .setMessage("Android only lets an app ask for split screen through an accessibility service " +
                    "that you enable yourself. The helper cannot read screen content, cannot see typing and " +
                    "does not watch any app. It sends the system split action and nothing else.")
            .setPositiveButton("Enable helper") { _, _ -> A11ySplitService.openSettings(svc) }
            .setNegativeButton("Not now", null)
            .showOverlay(svc)
    }

    private fun pickSecond(firstPkg: String) {
        val apps = Apps.launchable(svc).filter { it.pkg != firstPkg }
        if (apps.isEmpty()) {
            Ui.toastShort(svc, "No other apps to split with")
            return
        }
        val labels = apps.map { it.label }.toTypedArray()
        android.app.AlertDialog.Builder(svc)
            .setTitle("Split with")
            .setItems(labels) { _, i ->
                val second = apps[i].pkg
                if (!A11ySplitService.enabled(svc)) explainSplit()
                External.launchSplit(svc, firstPkg, second) { line -> Ui.toastShort(svc, line) }
                if (Store.settings.closeOutside) closePanel()
            }
            .showOverlay(svc)
    }

    // ------------------------------------------------------------- quick actions
    private fun quickActions() {
        val p = Palette.current()
        val items = arrayOf(
            "Open search", "New note", "Calculator", "Timer", "Screenshot",
            "Workspaces", "Compatibility checker", "Settings"
        )
        android.app.AlertDialog.Builder(svc)
            .setTitle("Quick actions")
            .setItems(items) { _, i ->
                when (i) {
                    0 -> svc.engine.openModule("search")
                    1 -> svc.engine.openModule("notes")
                    2 -> svc.engine.openModule("calculator")
                    3 -> svc.engine.openModule("timer")
                    4 -> ShotActivity.start(svc)
                    5 -> svc.engine.openModule("workspaces")
                    6 -> svc.engine.openModule("compat")
                    7 -> svc.engine.openModule("settings")
                }
            }
            .showOverlay(svc)
    }

    private fun editMode() {
        val p = Palette.current()
        val ws = Store.active()
        val names = ws.items.map { (if (it.type == "module") Modules.titleOf(it.module) else it.label) +
                (if (it.fav) "  \u2605" else "") }
        if (names.isEmpty()) {
            Ui.toastShort(svc, "Sidebar is empty")
            return
        }
        android.app.AlertDialog.Builder(svc)
            .setTitle("Organise sidebar")
            .setItems(names.toTypedArray()) { _, i -> itemMenu(ws, ws.items[i]) }
            .setPositiveButton("New folder") { _, _ -> createFolder() }
            .setNegativeButton("Close", null)
            .showOverlay(svc)
    }

    private fun createFolder() {
        val p = Palette.current()
        val input = W.field(svc, p, "Folder name")
        val holder = LinearLayout(svc)
        holder.orientation = LinearLayout.VERTICAL
        holder.setPadding(Ui.dp(svc, 16f), Ui.dp(svc, 12f), Ui.dp(svc, 16f), Ui.dp(svc, 4f))
        holder.addView(input)
        android.app.AlertDialog.Builder(svc)
            .setTitle("New folder")
            .setView(holder)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "Folder" }
                val folder = Item("folder", "", "", name, "", 0)
                Store.active().items.add(folder)
                Store.save()
                fillGrid()
                Ui.toastShort(svc, "Folder created. Move apps into it from Organise sidebar.")
            }
            .setNegativeButton("Cancel", null)
            .showOverlay(svc)
    }

    private fun moveToFolder(item: Item) {
        val p = Palette.current()
        val ws = Store.active()
        val folders = ws.items.filter { it.type == "folder" }
        val labels = folders.map { it.label }.toMutableList()
        labels.add("+ New folder")
        android.app.AlertDialog.Builder(svc)
            .setTitle("Move into folder")
            .setItems(labels.toTypedArray()) { _, i ->
                if (i == folders.size) {
                    val input = W.field(svc, p, "Folder name")
                    android.app.AlertDialog.Builder(svc)
                        .setTitle("New folder")
                        .setView(input)
                        .setPositiveButton("Create") { _, _ ->
                            val f = Item("folder", "", "", input.text.toString().trim().ifEmpty { "Folder" }, "", 0)
                            f.children.add(item)
                            ws.items.removeAll { it.key() == item.key() }
                            ws.items.add(f)
                            Store.save()
                            fillGrid()
                        }
                        .setNegativeButton("Cancel", null)
                        .showOverlay(svc)
                } else {
                    val f = folders[i]
                    if (f.key() != item.key()) {
                        f.children.add(item)
                        ws.items.removeAll { it.key() == item.key() }
                        Store.save()
                        fillGrid()
                        Ui.toastShort(svc, "Moved into " + f.label)
                    }
                }
            }
            .showOverlay(svc)
    }

    private fun itemMenu(ws: Workspace, item: Item) {
        val p = Palette.current()
        val actions = arrayOf(
            if (item.fav) "Remove from favourites" else "Add to favourites",
            "Move up", "Move down", "Move into folder", "Change icon colour", "Remove from sidebar"
        )
        android.app.AlertDialog.Builder(svc)
            .setTitle(if (item.type == "module") Modules.titleOf(item.module) else item.label)
            .setItems(actions) { _, which ->
                val idx = ws.items.indexOfFirst { it.key() == item.key() }
                when (which) {
                    0 -> {
                        item.fav = !item.fav
                        Store.save()
                    }
                    1 -> if (idx > 0) {
                        ws.items.removeAt(idx); ws.items.add(idx - 1, item); Store.save()
                    }
                    2 -> if (idx >= 0 && idx < ws.items.size - 1) {
                        ws.items.removeAt(idx); ws.items.add(idx + 1, item); Store.save()
                    }
                    3 -> moveToFolder(item)
                    4 -> {
                        val palette = listOf(
                            0,
                            0xFF6C8CFF.toInt(), 0xFF3ECF8E.toInt(), 0xFFFFB020.toInt(),
                            0xFFFF6B6B.toInt(), 0xFFB487FF.toInt(), 0xFF29C7D6.toInt()
                        )
                        val at = palette.indexOf(item.color)
                        item.color = palette[(at + 1) % palette.size]
                        Store.save()
                    }
                    5 -> Store.removeItem(item)
                }
                fillGrid()
            }
            .showOverlay(svc)
    }
}
