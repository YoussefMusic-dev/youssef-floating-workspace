package com.youssef.floatingworkspace

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Floating window engine: creation, drag, resize from every edge, snap, z-order, minimise, maximise, alpha. */
class WindowEngine(val svc: WorkspaceService) {

    val wm: WindowManager = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    val wins = ArrayList<Win>()
    private var nextId = 1L
    private var zTop = 10

    fun ctx(): Context = svc

    fun screen(): Point {
        val p = Point()
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            p.x = b.width(); p.y = b.height()
        } else {
            val d = wm.defaultDisplay
            d.getRealSize(p)
        }
        return p
    }

    fun dp(v: Float): Int = Ui.dp(svc, v)

    inner class Win(val id: Long, val moduleId: String) : ModuleHost {
        lateinit var view: FrameLayout
        lateinit var lp: WindowManager.LayoutParams
        var titleTv: TextView? = null
        var content: FrameLayout? = null
        var moduleView: View? = null
        var maximized = false
        var pinned = false
        var minimized = false
        var alphaV = 1f
        var savedRect: Rect? = null
        var z: Int = 0

        override fun closeWindow() { close(this) }

        override fun minimizeWindow() { minimize(this) }

        override fun setTitle(t: String) {
            titleTv?.text = t
        }

        override fun toast(s: String) { Ui.toastShort(svc, s) }

        override fun openModule(id: String) { this@WindowEngine.openModule(id) }

        override fun openModuleSlot(id: String, slot: Int) { openSlot(id, slot) }

        override fun openModuleSlotVertical(id: String, slot: Int) { openSlotVertical(id, slot) }

        override fun saveLayout(name: String) { this@WindowEngine.saveLayout(name) }

        override fun restoreLayout(name: String) { this@WindowEngine.restoreLayout(name) }

        override fun launchApp(pkg: String) { Apps.launch(svc, pkg, "") }

        override fun refresh() { svc.refreshSidebar() }
    }

    // ------------------------------------------------------------------ open
    fun openModule(
        id: String, x: Int = -1, y: Int = -1, w: Int = -1, h: Int = -1,
        maxed: Boolean = false, pinnedIn: Boolean = false
    ): Win? {
        val spec = Modules.byId(id)
        if (spec == null) {
            Ui.toastShort(svc, "Unknown module: $id")
            return null
        }
        val sc = screen()
        val p = Palette.current()
        val win = Win(nextId++, id)
        val saved = Store.winFor(id)
        val defW = if (w > 0) w else if (saved != null && saved.w > 0) saved.w else Math.min(sc.x - dp(24f), dp(340f))
        val defH = if (h > 0) h else if (saved != null && saved.h > 0) saved.h else Math.min(sc.y - dp(140f), dp(460f))
        var px = if (x >= 0) x else if (saved != null && saved.x >= 0) saved.x else dp(16f) + (wins.size % 4) * dp(18f)
        var py = if (y >= 0) y else if (saved != null && saved.y >= 0) saved.y else dp(120f) + (wins.size % 4) * dp(18f)
        if (px + defW > sc.x) px = Math.max(0, sc.x - defW)
        if (py + defH > sc.y) py = Math.max(0, sc.y - defH)

        val root = FrameLayout(svc)
        root.background = Ui.round(applyAlpha(p.surface, 0.98f), dp(Store.settings.radiusDp.toFloat()),
            dp(1f), p.divider)

        val column = LinearLayout(svc)
        column.orientation = LinearLayout.VERTICAL
        root.addView(column, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // ---- title bar
        val bar = LinearLayout(svc)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(26f), dp(8f), dp(26f), dp(8f))
        bar.background = Ui.round(p.surface2, dp(Store.settings.radiusDp.toFloat() - 4f))

        val glyphView = FrameLayout(svc)
        val iv = android.widget.ImageView(svc)
        iv.setImageDrawable(GlyphDrawable(spec.glyph, p.accent))
        val gp = dp(6f)
        iv.setPadding(gp, gp, gp, gp)
        glyphView.addView(iv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        bar.addView(glyphView, LinearLayout.LayoutParams(dp(26f), dp(26f)))

        val title = Ui.tv(svc, spec.title, 12.5f, p.text, true)
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        val tlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        tlp.marginStart = dp(8f)
        bar.addView(title, tlp)
        win.titleTv = title

        fun barButton(glyph: String, color: Int, on: () -> Unit): View {
            val f = FrameLayout(svc)
            val img = android.widget.ImageView(svc)
            img.setImageDrawable(GlyphDrawable(glyph, color))
            val pad = dp(7f)
            img.setPadding(pad, pad, pad, pad)
            f.addView(img, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            f.isClickable = true
            f.setOnClickListener { on() }
            val l = LinearLayout.LayoutParams(dp(30f), dp(30f))
            l.marginStart = dp(2f)
            f.layoutParams = l
            return f
        }
        bar.addView(barButton(Glyphs.PIN, if (pinnedIn) p.accent else p.dim) { togglePin(win) })
        bar.addView(barButton(Glyphs.MIN, p.text) { minimize(win) })
        bar.addView(barButton(Glyphs.MAX, p.text) { if (win.maximized) restore(win) else maximize(win) })
        bar.addView(barButton(Glyphs.CLOSE, p.danger) { close(win) })
        column.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42f)))

        // ---- content
        val content = FrameLayout(svc)
        content.setBackgroundColor(Color.TRANSPARENT)
        win.content = content
        column.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- resize handles
        attachResize(root, win, -1, 0)
        attachResize(root, win, 1, 0)
        attachResize(root, win, 0, -1)
        attachResize(root, win, 0, 1)
        attachResize(root, win, -1, -1)
        attachResize(root, win, 1, -1)
        attachResize(root, win, -1, 1)
        attachResize(root, win, 1, 1)

        val lp = WindowManager.LayoutParams(
            defW, defH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = px
        lp.y = py
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        win.lp = lp
        win.view = root
        win.pinned = pinnedIn
        win.alphaV = 1f

        attachBarTouch(bar, win)

        try {
            wm.addView(root, lp)
        } catch (e: Exception) {
            Ui.toastShort(svc, "Could not add window: " + (e.message ?: ""))
            return null
        }
        wins.add(win)
        win.z = ++zTop
        renderModule(win)

        if (Store.settings.animations && Store.settings.perf != "battery") {
            root.scaleX = 0.92f
            root.scaleY = 0.92f
            root.alpha = 0f
            root.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150).start()
        }
        if (maxed) maximize(win)
        bringToFront(win)
        raisePinned(win)
        root.setOnClickListener { if (win.z < zTop) bringToFront(win) }
        return win
    }

    private fun applyAlpha(color: Int, a: Float): Int {
        val al = (Color.alpha(color) * a).toInt().coerceIn(0, 255)
        return Color.argb(al, Color.red(color), Color.green(color), Color.blue(color))
    }

    fun renderModule(win: Win) {
        val content = win.content ?: return
        content.removeAllViews()
        val spec = Modules.byId(win.moduleId) ?: return
        val v = try {
            spec.create(svc, win)
        } catch (e: Exception) {
            Ui.tv(svc, "This module failed to start: " + (e.message ?: ""), 12f, Palette.current().danger)
        }
        win.moduleView = v
        content.addView(v, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private val barHandler = Handler(Looper.getMainLooper())

    /** Title-bar gestures: drag to move, double-tap to maximise, long-press for the window menu. */
    private fun attachBarTouch(bar: View, win: Win) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var longFired = false
        var lastTap = 0L
        val longPress = Runnable {
            if (!moved && !longFired) {
                longFired = true
                windowMenu(win)
            }
        }
        bar.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    startX = win.lp.x; startY = win.lp.y
                    moved = false; longFired = false
                    barHandler.postDelayed(longPress, 520)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (Math.abs(dx) > dp(6f) || Math.abs(dy) > dp(6f)) {
                        moved = true
                        barHandler.removeCallbacks(longPress)
                    }
                    if (moved && !win.maximized) {
                        win.lp.x = startX + dx.toInt()
                        win.lp.y = startY + dy.toInt()
                        clamp(win)
                        try { wm.updateViewLayout(win.view, win.lp) } catch (e: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    barHandler.removeCallbacks(longPress)
                    if (!moved && !longFired) {
                        val now = System.currentTimeMillis()
                        if (now - lastTap < 330) {
                            if (win.maximized) restore(win) else maximize(win)
                            lastTap = 0
                        } else {
                            lastTap = now
                        }
                    } else if (moved) {
                        snapOnRelease(win)
                        persist(win)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    barHandler.removeCallbacks(longPress)
                    true
                }
                else -> false
            }
        }
    }

    /** Pinned windows stay above everything that opens later. */
    private fun raisePinned(except: Win?) {
        for (w in wins) {
            if (w !== except && w.pinned && !w.minimized) {
                try {
                    wm.removeView(w.view)
                    wm.addView(w.view, w.lp)
                    w.z = ++zTop
                } catch (e: Exception) {
                }
            }
        }
    }

    // ------------------------------------------------------------- resize
    private fun attachResize(root: FrameLayout, win: Win, hx: Int, vy: Int) {
        val h = View(svc)
        h.setBackgroundColor(Color.TRANSPARENT)
        val size = if (hx != 0 && vy != 0) dp(20f) else dp(8f)
        val fp = FrameLayout.LayoutParams(if (hx == 0) ViewGroup.LayoutParams.MATCH_PARENT else size,
            if (vy == 0) ViewGroup.LayoutParams.MATCH_PARENT else size)
        fp.gravity = (if (vy < 0) Gravity.TOP else if (vy > 0) Gravity.BOTTOM else Gravity.TOP) or
                (if (hx < 0) Gravity.START else if (hx > 0) Gravity.END else Gravity.START)
        root.addView(h, fp)

        var downX = 0f
        var downY = 0f
        var x0 = 0
        var y0 = 0
        var w0 = 0
        var h0 = 0
        h.setOnTouchListener { _, ev ->
            val lp = win.lp
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    x0 = lp.x; y0 = lp.y; w0 = lp.width; h0 = lp.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).toInt()
                    val dy = (ev.rawY - downY).toInt()
                    val minW = dp(220f)
                    val minH = dp(160f)
                    var nx = x0
                    var ny = y0
                    var nw = w0
                    var nh = h0
                    if (hx < 0) {
                        nw = w0 - dx
                        if (nw < minW) nw = minW
                        nx = x0 + (w0 - nw)
                    } else if (hx > 0) {
                        nw = Math.max(minW, w0 + dx)
                    }
                    if (vy < 0) {
                        nh = h0 - dy
                        if (nh < minH) nh = minH
                        ny = y0 + (h0 - nh)
                    } else if (vy > 0) {
                        nh = Math.max(minH, h0 + dy)
                    }
                    lp.x = nx; lp.y = ny; lp.width = nw; lp.height = nh
                    win.maximized = false
                    try { wm.updateViewLayout(win.view, lp) } catch (e: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    persist(win)
                    true
                }
                else -> false
            }
        }
    }

    // ------------------------------------------------------------- geometry
    fun clamp(win: Win) {
        val sc = screen()
        val lp = win.lp
        if (lp.x < -dp(8f)) lp.x = -dp(8f)
        if (lp.y < 0) lp.y = 0
        if (lp.x > sc.x - dp(60f)) lp.x = sc.x - dp(60f)
        if (lp.y > sc.y - dp(60f)) lp.y = sc.y - dp(60f)
    }

    private fun snapOnRelease(win: Win) {
        val sc = screen()
        val lp = win.lp
        val edge = dp(24f)
        if (lp.y <= edge && lp.height < sc.y * 0.6) {
            maximize(win)
            return
        }
        if (lp.x <= edge) {
            lp.x = 0
            lp.width = sc.x / 2
            lp.height = Math.max(dp(300f), lp.height)
            win.maximized = false
            try { wm.updateViewLayout(win.view, lp) } catch (e: Exception) {}
        } else if (lp.x + lp.width >= sc.x - edge) {
            lp.width = sc.x / 2
            lp.x = sc.x - lp.width
            lp.height = Math.max(dp(300f), lp.height)
            win.maximized = false
            try { wm.updateViewLayout(win.view, lp) } catch (e: Exception) {}
        }
    }

    fun maximize(win: Win) {
        val sc = screen()
        val lp = win.lp
        if (!win.maximized) {
            win.savedRect = Rect(lp.x, lp.y, lp.x + lp.width, lp.y + lp.height)
        }
        lp.x = 0
        lp.y = 0
        lp.width = sc.x
        lp.height = sc.y
        win.maximized = true
        try { wm.updateViewLayout(win.view, lp) } catch (e: Exception) {}
    }

    fun restore(win: Win) {
        val r = win.savedRect ?: return
        val lp = win.lp
        lp.x = r.left; lp.y = r.top
        lp.width = r.width(); lp.height = r.height()
        win.maximized = false
        try { wm.updateViewLayout(win.view, lp) } catch (e: Exception) {}
    }

    fun persist(win: Win) {
        if (win.minimized) return
        Store.saveWin(win.moduleId, win.lp.x, win.lp.y, win.lp.width, win.lp.height, win.maximized, win.pinned)
    }

    fun bringToFront(win: Win) {
        if (win.z == zTop && wins.isNotEmpty() && wins[wins.size - 1] === win) return
        try {
            wm.removeView(win.view)
            wm.addView(win.view, win.lp)
            win.z = ++zTop
        } catch (e: Exception) {
        }
    }

    fun togglePin(win: Win) {
        win.pinned = !win.pinned
        Ui.toastShort(svc, if (win.pinned) "Pinned on top" else "Unpinned")
        persist(win)
        renderBarState(win)
    }

    private fun renderBarState(win: Win) {
        // rebuild the title bar pin tint by re-opening the module view state only
        renderModule(win)
    }

    // ------------------------------------------------------------- minimise
    fun minimize(win: Win) {
        if (win.minimized) {
            restoreFromMini(win)
            return
        }
        val p = Palette.current()
        val sc = screen()
        win.savedRect = Rect(win.lp.x, win.lp.y, win.lp.x + win.lp.width, win.lp.y + win.lp.height)
        val mini = LinearLayout(svc)
        mini.orientation = LinearLayout.HORIZONTAL
        mini.gravity = Gravity.CENTER_VERTICAL
        mini.setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        mini.background = Ui.round(p.surface2, dp(22f), dp(1f), p.divider)
        val iv = android.widget.ImageView(svc)
        iv.setImageDrawable(GlyphDrawable(Modules.glyphOf(win.moduleId), p.accent))
        val pad = dp(5f)
        iv.setPadding(pad, pad, pad, pad)
        mini.addView(iv, LinearLayout.LayoutParams(dp(24f), dp(24f)))
        val label = Ui.tv(svc, Modules.titleOf(win.moduleId), 11.5f, p.text, true)
        label.maxLines = 1
        val llp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        llp.marginStart = dp(6f)
        mini.addView(label, llp)
        val closeX = android.widget.ImageView(svc)
        closeX.setImageDrawable(GlyphDrawable(Glyphs.CLOSE, p.dim))
        val pad2 = dp(5f)
        closeX.setPadding(pad2, pad2, pad2, pad2)
        closeX.isClickable = true
        closeX.setOnClickListener { close(win) }
        mini.addView(closeX, LinearLayout.LayoutParams(dp(24f), dp(24f)))

        var downX = 0f
        var downY = 0f
        var x0 = 0
        var y0 = 0
        var dragged = false
        mini.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY; x0 = win.lp.x; y0 = win.lp.y; dragged = false
                    // must claim the gesture, otherwise no MOVE or UP is ever delivered here
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (Math.abs(dx) > dp(4f) || Math.abs(dy) > dp(4f)) dragged = true
                    if (dragged) {
                        win.lp.x = x0 + dx.toInt()
                        win.lp.y = y0 + dy.toInt()
                        clamp(win)
                        try { wm.updateViewLayout(win.view, win.lp) } catch (e: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) restoreFromMini(win) else persistMini(win)
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }

        win.view.removeAllViews()
        win.view.background = Ui.round(Color.TRANSPARENT, dp(22f))
        win.view.addView(mini, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        win.lp.width = Math.min(dp(190f), sc.x - dp(20f))
        win.lp.height = dp(44f)
        if (win.lp.y < 0) win.lp.y = dp(40f)
        win.minimized = true
        try { wm.updateViewLayout(win.view, win.lp) } catch (e: Exception) {}
    }

    private fun persistMini(win: Win) {
        Store.wins[win.moduleId + ":mini"] = WinSnap(win.moduleId + ":mini", win.lp.x, win.lp.y, win.lp.width, win.lp.height, false, true)
        Store.save()
    }

    fun restoreFromMini(win: Win) {
        if (!win.minimized) return
        val p = Palette.current()
        win.minimized = false
        // rebuild the whole window content
        val root = win.view
        root.removeAllViews()
        root.background = Ui.round(applyAlpha(p.surface, 0.98f), dp(Store.settings.radiusDp.toFloat()), dp(1f), p.divider)
        val rebuilt = buildInner(win)
        root.addView(rebuilt, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        attachResize(root, win, -1, 0)
        attachResize(root, win, 1, 0)
        attachResize(root, win, 0, -1)
        attachResize(root, win, 0, 1)
        attachResize(root, win, -1, -1)
        attachResize(root, win, 1, -1)
        attachResize(root, win, -1, 1)
        attachResize(root, win, 1, 1)
        val r = win.savedRect
        if (r != null) {
            win.lp.x = r.left; win.lp.y = r.top
            win.lp.width = r.width(); win.lp.height = r.height()
        }
        try { wm.updateViewLayout(root, win.lp) } catch (e: Exception) {}
        renderModule(win)
        bringToFront(win)
    }

    /** Rebuilds the title bar + content container after a mini-window restore. */
    private fun buildInner(win: Win): View {
        val p = Palette.current()
        val column = LinearLayout(svc)
        column.orientation = LinearLayout.VERTICAL
        val bar = LinearLayout(svc)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(26f), dp(8f), dp(26f), dp(8f))
        bar.background = Ui.round(p.surface2, dp(Store.settings.radiusDp.toFloat() - 4f))
        val glyphView = FrameLayout(svc)
        val iv = android.widget.ImageView(svc)
        iv.setImageDrawable(GlyphDrawable(Modules.glyphOf(win.moduleId), p.accent))
        val gp = dp(6f)
        iv.setPadding(gp, gp, gp, gp)
        glyphView.addView(iv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        bar.addView(glyphView, LinearLayout.LayoutParams(dp(26f), dp(26f)))
        val title = Ui.tv(svc, Modules.titleOf(win.moduleId), 12.5f, p.text, true)
        title.maxLines = 1
        val tlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        tlp.marginStart = dp(8f)
        bar.addView(title, tlp)
        win.titleTv = title
        fun btn(glyph: String, color: Int, on: () -> Unit): View {
            val f = FrameLayout(svc)
            val img = android.widget.ImageView(svc)
            img.setImageDrawable(GlyphDrawable(glyph, color))
            val pad = dp(7f)
            img.setPadding(pad, pad, pad, pad)
            f.addView(img, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            f.isClickable = true
            f.setOnClickListener { on() }
            val l = LinearLayout.LayoutParams(dp(30f), dp(30f))
            l.marginStart = dp(2f)
            f.layoutParams = l
            return f
        }
        bar.addView(btn(Glyphs.PIN, if (win.pinned) p.accent else p.dim) { togglePin(win) })
        bar.addView(btn(Glyphs.MIN, p.text) { minimize(win) })
        bar.addView(btn(Glyphs.MAX, p.text) { if (win.maximized) restore(win) else maximize(win) })
        bar.addView(btn(Glyphs.CLOSE, p.danger) { close(win) })
        column.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42f)))
        val content = FrameLayout(svc)
        win.content = content
        column.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        attachBarTouch(bar, win)
        return column
    }

    // ---------------------------------------------------------------- menu
    fun windowMenu(win: Win) {
        val p = Palette.current()
        val items = arrayOf(
            if (win.pinned) "Unpin" else "Pin on top",
            if (win.maximized) "Restore size" else "Maximise",
            "Minimise to mini window",
            "Snap left half",
            "Snap right half",
            "Size: small",
            "Size: medium",
            "Size: large",
            "Transparency -10%",
            "Transparency +10%",
            "Close window"
        )
        android.app.AlertDialog.Builder(svc)
            .setTitle(Modules.titleOf(win.moduleId))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> togglePin(win)
                    1 -> if (win.maximized) restore(win) else maximize(win)
                    2 -> minimize(win)
                    3 -> {
                        val sc = screen()
                        win.lp.x = 0; win.lp.width = sc.x / 2; win.maximized = false
                        try { wm.updateViewLayout(win.view, win.lp) } catch (e: Exception) {}
                        persist(win)
                    }
                    4 -> {
                        val sc = screen()
                        win.lp.width = sc.x / 2; win.lp.x = sc.x - win.lp.width; win.maximized = false
                        try { wm.updateViewLayout(win.view, win.lp) } catch (e: Exception) {}
                        persist(win)
                    }
                    5 -> preset(win, 0)
                    6 -> preset(win, 1)
                    7 -> preset(win, 2)
                    8 -> setAlpha(win, win.alphaV - 0.1f)
                    9 -> setAlpha(win, win.alphaV + 0.1f)
                    10 -> close(win)
                }
            }
            .showOverlay(svc)
    }

    fun preset(win: Win, which: Int) {
        val sc = screen()
        val w: Int
        val h: Int
        when (which) {
            0 -> { w = Math.min(sc.x - dp(48f), dp(260f)); h = dp(300f) }
            1 -> { w = Math.min(sc.x - dp(24f), dp(340f)); h = dp(460f) }
            else -> { w = Math.min(sc.x - dp(12f), dp(520f)); h = Math.min(sc.y - dp(120f), dp(700f)) }
        }
        win.lp.width = w
        win.lp.height = h
        win.lp.x = Math.max(0, (sc.x - w) / 2)
        win.lp.y = Math.max(0, (sc.y - h) / 2)
        win.maximized = false
        try { wm.updateViewLayout(win.view, win.lp) } catch (e: Exception) {}
        persist(win)
    }

    fun openSlotVertical(id: String, slot: Int) {
        val sc = screen()
        val h = sc.y / 2 - dp(4f)
        val w = Math.min(sc.x - dp(16f), dp(420f))
        openModule(id, dp(8f), if (slot == 0) dp(8f) else sc.y / 2, w, h)
    }

    fun setAlpha(win: Win, a: Float) {
        win.alphaV = a.coerceIn(0.35f, 1f)
        win.view.alpha = win.alphaV
    }

    // --------------------------------------------------------------- slots
    fun openSlot(id: String, slot: Int) {
        val sc = screen()
        val w = sc.x / 2 - dp(4f)
        val h = Math.min(sc.y - dp(80f), dp(520f))
        val y = dp(60f)
        openModule(id, if (slot == 0) 0 else sc.x / 2, y, w, h)
    }

    // ------------------------------------------------------------- layouts
    fun saveLayout(name: String) {
        val list = mutableListOf<WinSnap>()
        for (w in wins) {
            if (w.minimized) continue
            list.add(WinSnap(w.moduleId, w.lp.x, w.lp.y, w.lp.width, w.lp.height, w.maximized, w.pinned))
        }
        val ws = Store.active()
        ws.layouts.removeAll { it.first == name }
        ws.layouts.add(Pair(name, list))
        Store.save()
        Ui.toastShort(svc, "Saved $name (${list.size} windows)")
    }

    fun restoreLayout(name: String) {
        val ws = Store.active()
        val layout = ws.layouts.firstOrNull { it.first == name } ?: return
        closeAll()
        for (snap in layout.second) {
            openModule(snap.module, snap.x, snap.y, snap.w, snap.h, snap.maxed, snap.pinned)
        }
        Ui.toastShort(svc, "Restored $name")
    }

    fun close(win: Win) {
        try { wm.removeViewImmediate(win.view) } catch (e: Exception) {}
        wins.remove(win)
    }

    fun closeAll() {
        for (w in ArrayList(wins)) close(w)
    }

    fun removeAll() {
        closeAll()
    }
}
