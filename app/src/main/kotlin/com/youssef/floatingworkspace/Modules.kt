package com.youssef.floatingworkspace

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.CountDownTimer
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything a module can ask of the window that hosts it. */
interface ModuleHost {
    fun closeWindow()
    fun minimizeWindow()
    fun setTitle(t: String)
    fun toast(s: String)
    fun openModule(id: String)
    fun openModuleSlot(id: String, slot: Int)
    fun openModuleSlotVertical(id: String, slot: Int)
    fun saveLayout(name: String)
    fun restoreLayout(name: String)
    fun launchApp(pkg: String)
    fun refresh()
}

interface WsModule {
    val id: String
    val title: String
    val glyph: String
    fun create(ctx: Context, host: ModuleHost): View
}

object Modules {
    val all: List<WsModule> = listOf(
        SearchModule, AppManagerModule, NotesModule, TodoModule, CalendarModule,
        CalculatorModule, FilesModule, BrowserModule, ClipboardModule, TimerModule,
        ClockModule, QuickSettingsModule, MusicModule, NotifModule, WorkspacesModule,
        GroupsModule, SplitModule, CompatModule, SettingsModule, ShotModule
    )

    fun byId(id: String): WsModule? = all.firstOrNull { it.id == id }
    fun titleOf(id: String): String = byId(id)?.title ?: id
    fun glyphOf(id: String): String = byId(id)?.glyph ?: Glyphs.APPS
}

object Calc {
    fun eval(input: String): Double {
        val s = input.replace("×", "*").replace("÷", "/").replace("−", "-").replace(" ", "")
        if (s.isEmpty()) return 0.0
        val p = P(s)
        val v = p.expr()
        if (p.i < s.length) throw IllegalArgumentException("bad expression")
        return v
    }

    fun format(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "Error"
        return if (v == Math.floor(v) && Math.abs(v) < 1e15) {
            v.toLong().toString()
        } else {
            String.format(Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')
        }
    }

    private class P(val s: String) {
        var i = 0
        fun expr(): Double {
            var v = term()
            while (i < s.length && (s[i] == '+' || s[i] == '-')) {
                val op = s[i]; i++
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            return v
        }

        fun term(): Double {
            var v = factor()
            while (i < s.length && (s[i] == '*' || s[i] == '/')) {
                val op = s[i]; i++
                val r = factor()
                v = if (op == '*') v * r else v / r
            }
            return v
        }

        fun factor(): Double {
            if (i < s.length && (s[i] == '-' || s[i] == '+')) {
                val op = s[i]; i++
                val v = factor()
                return if (op == '-') -v else v
            }
            if (i < s.length && s[i] == '(') {
                i++
                val v = expr()
                if (i < s.length && s[i] == ')') i++
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (start == i) throw IllegalArgumentException("bad")
            return s.substring(start, i).toDouble()
        }
    }
}

// ---------------------------------------------------------------- calculator
object CalculatorModule : WsModule {
    override val id = "calculator"
    override val title = "Calculator"
    override val glyph = Glyphs.CALC

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val root = Ui.col(ctx)
        root.setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 10f), Ui.dp(ctx, 10f), Ui.dp(ctx, 10f))
        val expr = Ui.tv(ctx, "", 13f, p.dim)
        expr.gravity = Gravity.END
        expr.maxLines = 2
        val display = Ui.tv(ctx, "0", 28f, p.text, true)
        display.gravity = Gravity.END
        display.setPadding(0, Ui.dp(ctx, 2f), 0, Ui.dp(ctx, 8f))
        root.addView(expr, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(display, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        var buf = ""

        fun refresh() {
            display.text = if (buf.isEmpty()) "0" else buf
            expr.text = ""
        }

        fun key(label: String, accent: Boolean, on: () -> Unit): TextView {
            val t = Ui.tv(ctx, label, 17f, if (accent) p.bg else p.text, true)
            t.gravity = Gravity.CENTER
            t.background = if (accent) Ui.round(p.accent, Ui.dp(ctx, 12f)) else Ui.round(p.surface2, Ui.dp(ctx, 12f))
            t.isClickable = true
            t.setOnClickListener {
                if (Store.settings.haptic) t.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                on()
            }
            val lp = LinearLayout.LayoutParams(0, Ui.dp(ctx, 46f), 1f)
            lp.marginStart = Ui.dp(ctx, 4f); lp.marginEnd = Ui.dp(ctx, 4f)
            lp.topMargin = Ui.dp(ctx, 4f); lp.bottomMargin = Ui.dp(ctx, 4f)
            t.layoutParams = lp
            return t
        }

        val rows = listOf(
            listOf("C", "(", ")", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "⌫", "=")
        )
        for (r in rows) {
            val row = Ui.row(ctx)
            for (k in r) {
                val isOp = k == "=" || k == "C"
                row.addView(key(k, isOp) {
                    when (k) {
                        "C" -> { buf = ""; refresh() }
                        "=" -> {
                            try {
                                val v = Calc.eval(buf)
                                expr.text = buf
                                buf = Calc.format(v)
                                display.text = buf
                            } catch (e: Exception) {
                                display.text = "Error"
                                buf = ""
                            }
                        }
                        "⌫" -> { if (buf.isNotEmpty()) buf = buf.substring(0, buf.length - 1); refresh() }
                        else -> { buf += k; refresh() }
                    }
                })
            }
            root.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        refresh()
        return root
    }
}

// --------------------------------------------------------------------- notes
class Note(var id: String, var title: String, var body: String, var ts: Long)

object NoteStore {
    private const val KEY = "notes_v1"

    fun list(ctx: Context): MutableList<Note> {
        val out = mutableListOf<Note>()
        try {
            val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]")
            val a = JSONArray(raw ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Note(o.optString("id"), o.optString("t"), o.optString("b"), o.optLong("ts")))
            }
        } catch (e: Exception) {
        }
        out.sortByDescending { it.ts }
        return out
    }

    fun save(ctx: Context, notes: List<Note>) {
        val a = JSONArray()
        for (n in notes) {
            val o = JSONObject()
            o.put("id", n.id); o.put("t", n.title); o.put("b", n.body); o.put("ts", n.ts)
            a.put(o)
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, a.toString()).apply()
    }
}

object NotesModule : WsModule {
    override val id = "notes"
    override val title = "Notes"
    override val glyph = Glyphs.NOTES

    override fun create(ctx: Context, host: ModuleHost): View = NotesView(ctx, host).root
}

private class NotesView(val ctx: Context, val host: ModuleHost) {
    val p = Palette.current()
    val root = FrameLayout(ctx)

    fun showList() {
        root.removeAllViews()
        val col = W.body(ctx, p)
        val head = Ui.row(ctx)
        head.addView(Ui.tv(ctx, "Notes", 15f, p.text, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.btn(ctx, "New", p.accent, p.bg, p) { showEditor(null) })
        col.addView(head)
        col.addView(W.gap(ctx, 10))
        val notes = NoteStore.list(ctx)
        if (notes.isEmpty()) col.addView(Ui.tv(ctx, "No notes yet.", 12.5f, p.dim))
        for (n in notes) {
            val icon = Ui.glyph(ctx, Glyphs.NOTES, p.surface2, p.accent, 34)
            val item = W.item(ctx, p, icon, if (n.title.isEmpty()) "Untitled" else n.title,
                n.body.take(70)) { showEditor(n) }
            item.setOnLongClickListener {
                NoteStore.save(ctx, NoteStore.list(ctx).filter { it.id != n.id })
                host.toast("Note deleted")
                showList()
                true
            }
            col.addView(item)
        }
        root.addView(W.scroll(ctx, col), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    fun showEditor(note: Note?) {
        root.removeAllViews()
        val draft = note ?: Note(uid(), "", "", System.currentTimeMillis())
        val col = W.body(ctx, p)
        val head = Ui.row(ctx)
        head.addView(Ui.btn(ctx, "Back", android.graphics.Color.TRANSPARENT, p.text, p) { showList() })
        head.addView(Ui.wspace(ctx, 8))
        head.addView(Ui.tv(ctx, if (note == null) "New note" else "Edit note", 15f, p.text, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(Ui.btn(ctx, "Save", p.accent, p.bg, p) {
            draft.ts = System.currentTimeMillis()
            if (draft.title.isEmpty()) draft.title = if (draft.body.isEmpty()) "Note" else draft.body.take(24)
            val notes = NoteStore.list(ctx)
            if (note == null) notes.add(draft)
            else {
                val idx = notes.indexOfFirst { it.id == draft.id }
                if (idx >= 0) notes[idx] = draft else notes.add(draft)
            }
            NoteStore.save(ctx, notes)
            host.toast("Saved")
            showList()
        })
        col.addView(head)
        col.addView(W.gap(ctx, 10))
        val title = W.field(ctx, p, "Title")
        val body = W.field(ctx, p, "Write something", multiline = true)
        title.setText(draft.title)
        body.setText(draft.body)
        title.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { draft.title = s?.toString() ?: "" }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        body.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { draft.body = s?.toString() ?: "" }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        col.addView(title)
        col.addView(W.gap(ctx, 8))
        col.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 160f)))
        root.addView(W.scroll(ctx, col), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    init {
        showList()
    }
}

// ---------------------------------------------------------------------- todo
class Todo(var id: String, var text: String, var done: Boolean)

object TodoStore {
    private const val KEY = "todos_v1"

    fun list(ctx: Context): MutableList<Todo> {
        val out = mutableListOf<Todo>()
        try {
            val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]")
            val a = JSONArray(raw ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Todo(o.optString("id"), o.optString("t"), o.optBoolean("d")))
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun save(ctx: Context, todos: List<Todo>) {
        val a = JSONArray()
        for (t in todos) {
            val o = JSONObject()
            o.put("id", t.id); o.put("t", t.text); o.put("d", t.done)
            a.put(o)
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, a.toString()).apply()
    }
}

object TodoModule : WsModule {
    override val id = "todo"
    override val title = "To-do"
    override val glyph = Glyphs.TODO

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val inputRow = Ui.row(ctx)
        val input = W.field(ctx, p, "New task")
        inputRow.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        inputRow.addView(Ui.wspace(ctx, 8))
        val listHolder = Ui.col(ctx)
        fun render() {
            listHolder.removeAllViews()
            val todos = TodoStore.list(ctx)
            if (todos.isEmpty()) listHolder.addView(Ui.tv(ctx, "Nothing to do.", 12.5f, p.dim))
            for (t in todos) {
                val row = Ui.row(ctx)
                row.setPadding(Ui.dp(ctx, 6f), Ui.dp(ctx, 8f), Ui.dp(ctx, 6f), Ui.dp(ctx, 8f))
                val box = Ui.glyph(ctx, if (t.done) Glyphs.CHECK else Glyphs.TODO,
                    if (t.done) p.ok else p.surface2, if (t.done) p.bg else p.dim, 28, 8f)
                box.isClickable = true
                box.setOnClickListener {
                    val all = TodoStore.list(ctx)
                    for (x in all) if (x.id == t.id) x.done = !x.done
                    TodoStore.save(ctx, all)
                    render()
                }
                row.addView(box)
                row.addView(Ui.wspace(ctx, 10))
                val label = Ui.tv(ctx, t.text, 13f, if (t.done) p.dim else p.text)
                row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val del = Ui.glyph(ctx, Glyphs.CLOSE, Color.TRANSPARENT, p.dim, 24)
                del.isClickable = true
                del.setOnClickListener {
                    TodoStore.save(ctx, TodoStore.list(ctx).filter { it.id != t.id })
                    render()
                }
                row.addView(del)
                listHolder.addView(row)
            }
        }
        inputRow.addView(Ui.btn(ctx, "Add", p.accent, p.bg, p) {
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) {
                val all = TodoStore.list(ctx)
                all.add(Todo(uid(), text, false))
                TodoStore.save(ctx, all)
                input.setText("")
                render()
            }
        })
        col.addView(inputRow)
        col.addView(W.gap(ctx, 10))
        col.addView(listHolder)
        render()
        return W.scroll(ctx, col)
    }
}

// ------------------------------------------------------------------ calendar
object CalendarModule : WsModule {
    override val id = "calendar"
    override val title = "Calendar"
    override val glyph = Glyphs.CALENDAR

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        var month = YearMonth.now()
        val head = Ui.row(ctx)
        val titleTv = Ui.tv(ctx, "", 15f, p.text, true)
        head.addView(Ui.btn(ctx, "‹", Color.TRANSPARENT, p.text, p) {
            month = month.minusMonths(1); titleTv.text = month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        })
        head.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        titleTv.gravity = Gravity.CENTER
        head.addView(Ui.btn(ctx, "›", Color.TRANSPARENT, p.text, p) {
            month = month.plusMonths(1); titleTv.text = month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        })
        col.addView(head)
        titleTv.text = month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        val grid = Ui.col(ctx)
        val daysRow = Ui.row(ctx)
        for (d in listOf("M", "T", "W", "T", "F", "S", "S")) {
            val t = Ui.tv(ctx, d, 10.5f, p.dim, true)
            t.gravity = Gravity.CENTER
            daysRow.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        grid.addView(daysRow)
        val info = Ui.tv(ctx, "", 12f, p.accent)
        fun build() {
            while (grid.childCount > 1) grid.removeViewAt(1)
            val first = month.atDay(1)
            val offset = (first.dayOfWeek.value - 1 + 7) % 7
            var day = 1
            val total = month.lengthOfMonth()
            var cell = offset
            while (day <= total) {
                val row = Ui.row(ctx)
                for (i in 0 until 7) {
                    val t = TextView(ctx)
                    if (cell >= offset && day <= total) {
                        val today = LocalDate.now()
                        val isToday = today.year == month.year && today.monthValue == month.monthValue && today.dayOfMonth == day
                        t.text = day.toString()
                        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                        t.gravity = Gravity.CENTER
                        t.setTextColor(if (isToday) p.bg else p.text)
                        t.background = if (isToday) Ui.round(p.accent, Ui.dp(ctx, 18f))
                        else Ui.round(Color.TRANSPARENT, Ui.dp(ctx, 18f))
                        val d = day
                        t.setOnClickListener {
                            info.text = month.atDay(d).format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy"))
                        }
                        day++
                    } else {
                        t.text = ""
                    }
                    t.setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 8f))
                    row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    cell++
                }
                grid.addView(row)
            }
        }
        build()
        col.addView(grid)
        col.addView(W.gap(ctx, 6))
        col.addView(info)
        col.addView(W.gap(ctx, 8))
        col.addView(Ui.btn(ctx, "Open system calendar", Color.TRANSPARENT, p.text, p) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                host.toast("No calendar app found")
            }
        })
        return W.scroll(ctx, col)
    }
}

// --------------------------------------------------------------------- clock
object ClockModule : WsModule {
    override val id = "clock"
    override val title = "Clock"
    override val glyph = Glyphs.CLOCK

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val time = Ui.tv(ctx, "", 40f, p.text, true)
        time.gravity = Gravity.CENTER
        val date = Ui.tv(ctx, "", 13f, p.dim)
        date.gravity = Gravity.CENTER
        col.addView(time)
        col.addView(date)
        col.addView(W.gap(ctx, 12))
        val extra = Ui.tv(ctx, "", 12f, p.dim)
        extra.gravity = Gravity.CENTER
        col.addView(extra)
        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                val now = java.util.Date()
                time.text = android.text.format.DateFormat.format("HH:mm:ss", now)
                date.text = android.text.format.DateFormat.format("EEEE, d MMMM yyyy", now)
                val up = android.os.SystemClock.elapsedRealtime()
                extra.text = "Uptime ${up / 3600000}h ${(up / 60000) % 60}m"
                handler.postDelayed(this, 1000)
            }
        }
        handler.post(tick)
        col.addView(W.gap(ctx, 10))
        col.addView(Ui.btn(ctx, "Open alarm clock", Color.TRANSPARENT, p.text, p) {
            try {
                ctx.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                host.toast("No clock app found")
            }
        })
        return col
    }
}

// --------------------------------------------------------------------- timer
object TimerModule : WsModule {
    override val id = "timer"
    override val title = "Timer"
    override val glyph = Glyphs.TIMER

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val display = Ui.tv(ctx, "05:00", 40f, p.text, true)
        display.gravity = Gravity.CENTER
        col.addView(display)
        var totalMs = 300000L
        var remaining = totalMs
        var running = false
        var timer: CountDownTimer? = null
        val row = Ui.row(ctx)
        fun label() {
            val m = remaining / 60000
            val s = (remaining % 60000) / 1000
            display.text = String.format(Locale.US, "%02d:%02d", m, s)
        }
        val startBtn = Ui.btn(ctx, "Start", p.accent, p.bg, p) {
            if (running) return@btn
            running = true
            timer = object : CountDownTimer(remaining, 250) {
                override fun onTick(ms: Long) {
                    remaining = ms
                    label()
                }

                override fun onFinish() {
                    running = false
                    remaining = totalMs
                    label()
                    host.toast("Timer finished")
                    try {
                        val tg = android.media.ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
                        tg.startTone(android.media.ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900)
                        Handler(Looper.getMainLooper()).postDelayed({ tg.release() }, 1200)
                    } catch (e: Exception) {
                    }
                }
            }.start()
        }
        row.addView(startBtn)
        row.addView(Ui.wspace(ctx, 8))
        row.addView(Ui.btn(ctx, "Pause", Color.TRANSPARENT, p.text, p) {
            timer?.cancel(); running = false
        })
        row.addView(Ui.wspace(ctx, 8))
        row.addView(Ui.btn(ctx, "Reset", Color.TRANSPARENT, p.text, p) {
            timer?.cancel(); running = false; remaining = totalMs; label()
        })
        col.addView(row)
        col.addView(W.gap(ctx, 12))
        col.addView(W.sliderRow(ctx, p, "Minutes", 5, 1, 60, " min") { v ->
            if (!running) { totalMs = v * 60000L; remaining = totalMs; label() }
        })
        label()
        return col
    }
}

// --------------------------------------------------------------------- files
object FilesModule : WsModule {
    override val id = "files"
    override val title = "Files"
    override val glyph = Glyphs.FILES

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        var dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val pathTv = Ui.tv(ctx, "", 11.5f, p.dim)
        val listCol = Ui.col(ctx)
        fun render() {
            listCol.removeAllViews()
            pathTv.text = dir.absolutePath
            val parent = dir.parentFile
            if (parent != null) {
                listCol.addView(W.item(ctx, p, Ui.glyph(ctx, Glyphs.ARROW, p.surface2, p.accent, 30), "..", parent.name) {
                    dir = parent; render()
                })
            }
            val files = try { dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })) } catch (e: Exception) { null }
            if (files == null || files.isEmpty()) {
                listCol.addView(Ui.tv(ctx, "Empty folder.", 12.5f, p.dim))
            } else {
                for (f in files.take(200)) {
                    val sub = if (f.isDirectory) "Folder" else "${f.length() / 1024} KB"
                    listCol.addView(W.item(ctx, p,
                        Ui.glyph(ctx, if (f.isDirectory) Glyphs.FOLDER else Glyphs.FILES, p.surface2, p.accent, 30),
                        f.name, sub) {
                        if (f.isDirectory) { dir = f; render() } else openFile(ctx, f, host)
                    })
                }
            }
        }
        col.addView(pathTv)
        col.addView(W.gap(ctx, 8))
        col.addView(listCol)
        col.addView(W.gap(ctx, 10))
        col.addView(Ui.btn(ctx, "Open system file manager", Color.TRANSPARENT, p.text, p) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW).setType("*/*")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                host.toast("No file manager found")
            }
        })
        col.addView(Ui.tv(ctx, "Showing this app's private folder, which needs no storage permission. " +
                "Use the system file manager for shared storage.", 10.5f, p.dim))
        render()
        return W.scroll(ctx, col)
    }

    private fun openFile(ctx: Context, f: File, host: ModuleHost) {
        try {
            val uri = FileProviderLite.uriFor(f)
            val mime = mimeOf(f.name)
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (e: Exception) {
            host.toast("No app can open this file")
        }
    }

    private fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "txt", "md", "log" -> "text/plain"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "pdf" -> "application/pdf"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            else -> "*/*"
        }
    }
}

// ------------------------------------------------------------------- browser
object BrowserModule : WsModule {
    override val id = "browser"
    override val title = "Browser"
    override val glyph = Glyphs.BROWSER

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = Ui.col(ctx)
        val bar = Ui.row(ctx)
        bar.setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), Ui.dp(ctx, 4f))
        val url = W.field(ctx, p, "Search or type a URL")
        url.inputType = InputType.TYPE_TEXT_VARIATION_URI
        url.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_GO
        bar.addView(url, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(Ui.wspace(ctx, 6))
        bar.addView(Ui.btn(ctx, "Go", p.accent, p.bg, p) { })
        col.addView(bar)

        val web = WebView(ctx)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.useWideViewPort = true
        web.settings.loadWithOverviewMode = true
        web.settings.setSupportZoom(true)
        web.webViewClient = WebViewClient()
        web.webChromeClient = WebChromeClient()
        col.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val nav = Ui.row(ctx)
        nav.setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 4f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f))
        nav.addView(Ui.btn(ctx, "‹", Color.TRANSPARENT, p.text, p) { if (web.canGoBack()) web.goBack() })
        nav.addView(Ui.wspace(ctx, 6))
        nav.addView(Ui.btn(ctx, "›", Color.TRANSPARENT, p.text, p) { if (web.canGoForward()) web.goForward() })
        nav.addView(Ui.wspace(ctx, 6))
        nav.addView(Ui.btn(ctx, "Reload", Color.TRANSPARENT, p.text, p) { web.reload() })
        nav.addView(Ui.wspace(ctx, 6))
        nav.addView(Ui.btn(ctx, "PiP", Color.TRANSPARENT, p.text, p) {
            val u = web.url ?: url.text.toString()
            if (u.isEmpty()) { host.toast("Open a page first"); return@btn }
            PipActivity.start(ctx, u)
        })
        col.addView(nav)

        fun load(input: String) {
            var u = input.trim()
            if (u.isEmpty()) return
            if (!u.startsWith("http://") && !u.startsWith("https://")) {
                u = if (u.contains('.') && !u.contains(' ')) "https://$u"
                else "https://duckduckgo.com/?q=" + android.net.Uri.encode(u)
            }
            web.loadUrl(u)
        }
        val goBtn = bar.getChildAt(2) as TextView
        goBtn.setOnClickListener { load(url.text.toString()) }
        url.setOnEditorActionListener { _, _, _ -> load(url.text.toString()); true }
        load("https://duckduckgo.com")
        return col
    }
}

// ----------------------------------------------------------------- clipboard
object ClipboardModule : WsModule {
    override val id = "clipboard"
    override val title = "Clipboard"
    override val glyph = Glyphs.CLIP

    private val history = mutableListOf<String>()

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val current = Ui.tv(ctx, "", 13f, p.text)
        val listCol = Ui.col(ctx)
        fun render() {
            listCol.removeAllViews()
            if (history.isEmpty()) listCol.addView(Ui.tv(ctx, "Nothing captured yet. Copy text anywhere, then reopen.", 12f, p.dim))
            for (h in history) {
                val row = W.item(ctx, p, Ui.glyph(ctx, Glyphs.CLIP, p.surface2, p.accent, 30), h.take(60), null, null)
                row.setOnClickListener {
                    cm.setPrimaryClip(ClipData.newPlainText("workspace", h))
                    host.toast("Copied")
                }
                listCol.addView(row)
            }
        }
        fun capture() {
            try {
                val clip = cm.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    val t = clip.getItemAt(0).coerceToText(ctx).toString()
                    if (t.isNotEmpty()) {
                        current.text = t
                        if (history.none { it == t }) {
                            history.add(0, t)
                            while (history.size > 20) history.removeAt(history.size - 1)
                        }
                        render()
                    }
                }
            } catch (e: Exception) {
            }
        }
        val listener = ClipboardManager.OnPrimaryClipChangedListener { capture() }
        cm.addPrimaryClipChangedListener(listener)
        col.addView(Ui.tv(ctx, "Current clipboard", 11f, p.dim, true))
        col.addView(W.gap(ctx, 6))
        col.addView(current)
        col.addView(W.gap(ctx, 10))
        val row = Ui.row(ctx)
        row.addView(Ui.btn(ctx, "Refresh", p.accent, p.bg, p) { capture() })
        row.addView(Ui.wspace(ctx, 8))
        row.addView(Ui.btn(ctx, "Clear history", Color.TRANSPARENT, p.text, p) { history.clear(); render() })
        col.addView(row)
        col.addView(W.gap(ctx, 10))
        col.addView(listCol)
        col.addView(W.gap(ctx, 6))
        col.addView(Ui.tv(ctx, "Android only lets an app read the clipboard while it has focus, so capture " +
                "happens while a workspace window is focused.", 10.5f, p.dim))
        capture()
        return W.scroll(ctx, col)
    }
}

// -------------------------------------------------------------- quick settings
object QuickSettingsModule : WsModule {
    override val id = "quicksettings"
    override val title = "Quick settings"
    override val glyph = Glyphs.SETTINGS

    override fun create(ctx: Context, host: ModuleHost): View {
        val p = Palette.current()
        val col = W.body(ctx, p)
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        col.addView(Ui.tv(ctx, "Battery $level%", 14f, p.text, true))
        col.addView(W.gap(ctx, 10))

        fun panel(action: String, label: String) {
            col.addView(W.item(ctx, p, Ui.glyph(ctx, Glyphs.SETTINGS, p.surface2, p.accent, 30), label, null) {
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } else {
                        ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                } catch (e: Exception) {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e2: Exception) {
                        host.toast("Settings unavailable")
                    }
                }
            })
        }
        panel(Settings.Panel.ACTION_WIFI, "Wi-Fi")
        panel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, "Internet")
        panel(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth")
        panel(Settings.Panel.ACTION_VOLUME, "Sound and volume")
        panel(Settings.ACTION_DISPLAY_SETTINGS, "Display and brightness")
        panel(Settings.ACTION_BATTERY_SAVER_SETTINGS, "Battery")

        col.addView(W.gap(ctx, 10))
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        col.addView(W.sliderRow(ctx, p, "Media volume",
            am.getStreamVolume(AudioManager.STREAM_MUSIC), 0,
            am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), "") { v ->
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
            } catch (e: Exception) {
            }
        })
        return W.scroll(ctx, col)
    }
}
