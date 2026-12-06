package com.youssef.floatingworkspace

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class Palette(dark: Boolean) {
    val dark: Boolean = dark
    val bg: Int = if (dark) 0xFF0B0F17.toInt() else 0xFFF4F6FB.toInt()
    val surface: Int = if (dark) 0xFF141A26.toInt() else 0xFFFFFFFF.toInt()
    val surface2: Int = if (dark) 0xFF1C2433.toInt() else 0xFFE9EEF6.toInt()
    val surface3: Int = if (dark) 0xFF243044.toInt() else 0xFFDDE4EF.toInt()
    val text: Int = if (dark) 0xFFE9EEF7.toInt() else 0xFF101826.toInt()
    val dim: Int = if (dark) 0xFF93A0B8.toInt() else 0xFF5C6A80.toInt()
    val divider: Int = if (dark) 0xFF232E3E.toInt() else 0xFFDCE3EC.toInt()
    val danger: Int = 0xFFFF6B6B.toInt()
    val ok: Int = 0xFF3ECF8E.toInt()
    val warn: Int = 0xFFFFB020.toInt()
    var accent: Int = 0xFF6C8CFF.toInt()

    companion object {
        fun current(): Palette {
            val s = Store.settings
            val p = Palette(s.theme != "light")
            p.accent = s.accent
            return p
        }
    }
}

object Ui {
    fun dp(c: Context, v: Float): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun round(color: Int, radiusPx: Int, strokePx: Int = 0, strokeColor: Int = 0): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.setColor(color)
        d.cornerRadius = radiusPx.toFloat()
        if (strokePx > 0) d.setStroke(strokePx, strokeColor)
        return d
    }

    fun gradient(c1: Int, c2: Int, radiusPx: Int): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c1, c2))
        d.cornerRadius = radiusPx.toFloat()
        return d
    }

    fun tv(c: Context, s: CharSequence, sizeSp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(c)
        t.text = s
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        t.includeFontPadding = false
        return t
    }

    fun row(c: Context): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        return l
    }

    fun col(c: Context): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        return l
    }

    fun space(c: Context, h: Int): View {
        val v = View(c)
        v.layoutParams = LinearLayout.LayoutParams(1, dp(c, h.toFloat()))
        return v
    }

    fun wspace(c: Context, w: Int): View {
        val v = View(c)
        v.layoutParams = LinearLayout.LayoutParams(dp(c, w.toFloat()), 1)
        return v
    }

    fun divider(c: Context, p: Palette): View {
        val v = View(c)
        v.setBackgroundColor(p.divider)
        v.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
        return v
    }

    /** Text-styled button; solid fill when bg is opaque, outline when bg == Color.TRANSPARENT. */
    fun btn(c: Context, label: String, bg: Int, fg: Int, p: Palette, on: () -> Unit): TextView {
        val b = tv(c, label, 13.5f, fg, true)
        b.gravity = Gravity.CENTER
        b.setPadding(dp(c, 14f), dp(c, 9f), dp(c, 14f), dp(c, 9f))
        if (bg == Color.TRANSPARENT) {
            b.background = round(Color.TRANSPARENT, dp(c, 12f), dp(c, 1f), p.divider)
        } else {
            b.background = round(bg, dp(c, 12f))
        }
        b.isClickable = true
        b.setOnClickListener { on() }
        return b
    }

    fun card(c: Context, p: Palette, radiusDp: Float = 18f, fill: Int = 0): LinearLayout {
        val l = col(c)
        l.background = round(if (fill == 0) p.surface else fill, dp(c, radiusDp))
        val pad = dp(c, 14f)
        l.setPadding(pad, pad, pad, pad)
        l.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        return l
    }

    fun glyph(c: Context, kind: String, bg: Int, fg: Int, sizeDp: Int, radiusDp: Float = 14f): View {
        val f = android.widget.FrameLayout(c)
        f.background = round(bg, dp(c, radiusDp))
        val iv = ImageView(c)
        iv.setImageDrawable(GlyphDrawable(kind, fg))
        val pad = dp(c, sizeDp * 0.24f)
        iv.setPadding(pad, pad, pad, pad)
        f.addView(iv, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT
        ))
        f.layoutParams = LinearLayout.LayoutParams(dp(c, sizeDp.toFloat()), dp(c, sizeDp.toFloat()))
        return f
    }

    fun appIcon(c: Context, pkg: String, sizeDp: Int): View {
        val f = android.widget.FrameLayout(c)
        val iv = ImageView(c)
        val d = Apps.icon(c, pkg)
        if (d != null) {
            iv.setImageDrawable(d)
            val pad = dp(c, sizeDp * 0.10f)
            iv.setPadding(pad, pad, pad, pad)
        } else {
            iv.setImageDrawable(GlyphDrawable(Glyphs.APPS, 0xFFB9C6E4.toInt()))
            val pad = dp(c, sizeDp * 0.22f)
            iv.setPadding(pad, pad, pad, pad)
        }
        f.addView(iv, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT
        ))
        f.layoutParams = LinearLayout.LayoutParams(dp(c, sizeDp.toFloat()), dp(c, sizeDp.toFloat()))
        return f
    }

    fun toastShort(c: Context, msg: String) {
        android.widget.Toast.makeText(c, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
}

object Glyphs {
    const val CALC = "calc"
    const val NOTES = "notes"
    const val TODO = "todo"
    const val CALENDAR = "calendar"
    const val CLOCK = "clock"
    const val TIMER = "timer"
    const val FILES = "files"
    const val BROWSER = "browser"
    const val CLIP = "clip"
    const val SETTINGS = "settings"
    const val MUSIC = "music"
    const val NOTIF = "notif"
    const val APPS = "apps"
    const val WORKSPACES = "workspaces"
    const val SEARCH = "search"
    const val COMPAT = "compat"
    const val GROUPS = "groups"
    const val SPLIT = "split"
    const val CLOSE = "close"
    const val MIN = "min"
    const val MAX = "max"
    const val PIN = "pin"
    const val MENU = "menu"
    const val PLUS = "plus"
    const val MINUS = "minus"
    const val DRAG = "drag"
    const val CHECK = "check"
    const val SHOT = "shot"
    const val FOLDER = "folder"
    const val ARROW = "arrow"
}

/** Vector-free icon set drawn with canvas primitives on a 24x24 grid. */
class GlyphDrawable(private val kind: String, private val color: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.9f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = this@GlyphDrawable.color
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = this@GlyphDrawable.color
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val s = minOf(b.width(), b.height()) / 24f
        canvas.save()
        canvas.translate(b.left + (b.width() - 24f * s) / 2f, b.top + (b.height() - 24f * s) / 2f)
        canvas.scale(s, s)
        val p = Path()
        when (kind) {
            Glyphs.CALC -> {
                canvas.drawRoundRect(RectF(5f, 3f, 19f, 21f), 2.5f, 2.5f, paint)
                canvas.drawLine(8f, 8.5f, 16f, 8.5f, paint)
                canvas.drawCircle(9f, 13f, 1f, fill); canvas.drawCircle(13f, 13f, 1f, fill)
                canvas.drawCircle(9f, 17f, 1f, fill); canvas.drawCircle(13f, 17f, 1f, fill)
            }
            Glyphs.NOTES -> {
                canvas.drawRoundRect(RectF(4f, 3f, 20f, 21f), 2.5f, 2.5f, paint)
                canvas.drawLine(8f, 8f, 16f, 8f, paint)
                canvas.drawLine(8f, 12f, 16f, 12f, paint)
                canvas.drawLine(8f, 16f, 13f, 16f, paint)
            }
            Glyphs.TODO -> {
                canvas.drawRoundRect(RectF(3f, 4f, 21f, 20f), 2.5f, 2.5f, paint)
                for (i in 0..2) {
                    val y = 8.5f + i * 4f
                    canvas.drawRect(RectF(6f, y - 1.2f, 8.4f, y + 1.2f), paint)
                    canvas.drawLine(10.5f, y, 17f, y, paint)
                }
            }
            Glyphs.CALENDAR -> {
                canvas.drawRoundRect(RectF(3f, 5f, 21f, 21f), 2.5f, 2.5f, paint)
                canvas.drawLine(3f, 10f, 21f, 10f, paint)
                canvas.drawLine(8f, 3f, 8f, 6.5f, paint)
                canvas.drawLine(16f, 3f, 16f, 6.5f, paint)
                canvas.drawCircle(8.5f, 14f, 1.1f, fill)
                canvas.drawCircle(12f, 14f, 1.1f, fill)
                canvas.drawCircle(15.5f, 14f, 1.1f, fill)
                canvas.drawCircle(8.5f, 17.5f, 1.1f, fill)
            }
            Glyphs.CLOCK -> {
                canvas.drawCircle(12f, 12f, 8.5f, paint)
                canvas.drawLine(12f, 7f, 12f, 12f, paint)
                canvas.drawLine(12f, 12f, 15.5f, 14f, paint)
            }
            Glyphs.TIMER -> {
                canvas.drawCircle(12f, 13.5f, 7.5f, paint)
                canvas.drawLine(12f, 13.5f, 12f, 9f, paint)
                canvas.drawLine(9.5f, 2.5f, 14.5f, 2.5f, paint)
                canvas.drawLine(12f, 2.5f, 12f, 5f, paint)
            }
            Glyphs.FILES -> {
                p.moveTo(3f, 7f); p.lineTo(10f, 7f); p.lineTo(12f, 9.5f); p.lineTo(21f, 9.5f)
                p.lineTo(21f, 19f); p.lineTo(3f, 19f); p.close()
                canvas.drawPath(p, paint)
            }
            Glyphs.BROWSER -> {
                canvas.drawCircle(12f, 12f, 8.5f, paint)
                canvas.drawLine(3.5f, 12f, 20.5f, 12f, paint)
                canvas.drawOval(RectF(8f, 3.5f, 16f, 20.5f), paint)
            }
            Glyphs.CLIP -> {
                canvas.drawRoundRect(RectF(6f, 4f, 18f, 21f), 2f, 2f, paint)
                canvas.drawRoundRect(RectF(9f, 2f, 15f, 5.5f), 1.5f, 1.5f, paint)
                canvas.drawLine(9f, 10f, 15f, 10f, paint)
                canvas.drawLine(9f, 14f, 15f, 14f, paint)
            }
            Glyphs.SETTINGS -> {
                canvas.drawCircle(12f, 12f, 3.2f, paint)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val x1 = 12f + 6f * Math.cos(a).toFloat()
                    val y1 = 12f + 6f * Math.sin(a).toFloat()
                    val x2 = 12f + 8.6f * Math.cos(a).toFloat()
                    val y2 = 12f + 8.6f * Math.sin(a).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, paint)
                }
            }
            Glyphs.MUSIC -> {
                canvas.drawLine(9f, 17f, 9f, 5f, paint)
                canvas.drawLine(9f, 5f, 18f, 7f, paint)
                canvas.drawLine(18f, 7f, 18f, 15f, paint)
                canvas.drawCircle(7f, 17.5f, 2.2f, paint)
                canvas.drawCircle(16f, 15.5f, 2.2f, paint)
            }
            Glyphs.NOTIF -> {
                p.moveTo(6f, 17f); p.lineTo(6f, 11f)
                p.cubicTo(6f, 7f, 8.5f, 5f, 12f, 5f)
                p.cubicTo(15.5f, 5f, 18f, 7f, 18f, 11f)
                p.lineTo(18f, 17f); p.lineTo(6f, 17f); p.close()
                canvas.drawPath(p, paint)
                canvas.drawLine(10f, 20f, 14f, 20f, paint)
            }
            Glyphs.APPS -> {
                for (r in 0..2) for (c in 0..2) {
                    canvas.drawCircle(7f + c * 5f, 7f + r * 5f, 1.5f, fill)
                }
            }
            Glyphs.WORKSPACES -> {
                canvas.drawRoundRect(RectF(3f, 5f, 15f, 13f), 2f, 2f, paint)
                canvas.drawRoundRect(RectF(9f, 11f, 21f, 19f), 2f, 2f, paint)
            }
            Glyphs.SEARCH -> {
                canvas.drawCircle(10.5f, 10.5f, 6.5f, paint)
                canvas.drawLine(15.5f, 15.5f, 20.5f, 20.5f, paint)
            }
            Glyphs.COMPAT -> {
                p.moveTo(12f, 2.5f); p.lineTo(20f, 6f); p.lineTo(20f, 12f)
                p.cubicTo(20f, 17f, 16.5f, 20f, 12f, 21.5f)
                p.cubicTo(7.5f, 20f, 4f, 17f, 4f, 12f)
                p.lineTo(4f, 6f); p.close()
                canvas.drawPath(p, paint)
                canvas.drawLine(8.5f, 12f, 11f, 14.5f, paint)
                canvas.drawLine(11f, 14.5f, 16f, 9f, paint)
            }
            Glyphs.GROUPS -> {
                canvas.drawCircle(8f, 9f, 3.2f, paint)
                canvas.drawCircle(16f, 9f, 3.2f, paint)
                canvas.drawCircle(12f, 16.5f, 3.2f, paint)
            }
            Glyphs.SPLIT -> {
                canvas.drawRoundRect(RectF(3f, 4f, 21f, 20f), 2.5f, 2.5f, paint)
                canvas.drawLine(12f, 4f, 12f, 20f, paint)
            }
            Glyphs.CLOSE -> {
                canvas.drawLine(7f, 7f, 17f, 17f, paint)
                canvas.drawLine(17f, 7f, 7f, 17f, paint)
            }
            Glyphs.MIN -> canvas.drawLine(6f, 12f, 18f, 12f, paint)
            Glyphs.MAX -> canvas.drawRect(RectF(6f, 6f, 18f, 18f), paint)
            Glyphs.PIN -> {
                canvas.drawCircle(12f, 9f, 4f, paint)
                canvas.drawLine(12f, 13f, 12f, 20f, paint)
            }
            Glyphs.MENU -> {
                canvas.drawLine(5f, 8f, 19f, 8f, paint)
                canvas.drawLine(5f, 12f, 19f, 12f, paint)
                canvas.drawLine(5f, 16f, 19f, 16f, paint)
            }
            Glyphs.PLUS -> {
                canvas.drawLine(12f, 6f, 12f, 18f, paint)
                canvas.drawLine(6f, 12f, 18f, 12f, paint)
            }
            Glyphs.MINUS -> canvas.drawLine(6f, 12f, 18f, 12f, paint)
            Glyphs.DRAG -> {
                for (r in 0..2) for (c in 0..1) canvas.drawCircle(9f + c * 6f, 6f + r * 6f, 1.4f, fill)
            }
            Glyphs.CHECK -> {
                canvas.drawLine(5f, 12.5f, 10f, 17.5f, paint)
                canvas.drawLine(10f, 17.5f, 19f, 7f, paint)
            }
            Glyphs.SHOT -> {
                canvas.drawRoundRect(RectF(3f, 7f, 21f, 19f), 2.5f, 2.5f, paint)
                canvas.drawCircle(12f, 13f, 3.2f, paint)
                canvas.drawLine(8f, 7f, 9.5f, 4.5f, paint)
                canvas.drawLine(9.5f, 4.5f, 14.5f, 4.5f, paint)
                canvas.drawLine(14.5f, 4.5f, 16f, 7f, paint)
            }
            Glyphs.FOLDER -> {
                p.moveTo(3f, 6.5f); p.lineTo(10f, 6.5f); p.lineTo(12f, 9f); p.lineTo(21f, 9f)
                p.lineTo(21f, 19f); p.lineTo(3f, 19f); p.close()
                canvas.drawPath(p, paint)
            }
            Glyphs.ARROW -> {
                canvas.drawLine(5f, 12f, 19f, 12f, paint)
                canvas.drawLine(13f, 6f, 19f, 12f, paint)
                canvas.drawLine(13f, 18f, 19f, 12f, paint)
            }
            else -> canvas.drawCircle(12f, 12f, 7f, paint)
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        fill.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
        fill.colorFilter = colorFilter
    }

    @Deprecated("deprecated in superclass")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

class AppEntry(val pkg: String, val cls: String, val label: String)

object Apps {
    private var cache: List<AppEntry>? = null
    private var cacheTime = 0L

    fun launchable(c: Context): List<AppEntry> {
        val now = System.currentTimeMillis()
        val cached = cache
        if (cached != null && now - cacheTime < 60_000L) return cached
        val out = ArrayList<AppEntry>()
        try {
            val pm = c.packageManager
            val intent = android.content.Intent(android.content.Intent.ACTION_MAIN, null)
            intent.addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            val list = pm.queryIntentActivities(intent, 0)
            for (ri in list) {
                val pkg = ri.activityInfo.packageName
                if (pkg == c.packageName) continue
                out.add(AppEntry(pkg, ri.activityInfo.name, ri.loadLabel(pm).toString()))
            }
            out.sortBy { it.label.lowercase() }
        } catch (e: Exception) {
        }
        cache = out
        cacheTime = now
        return out
    }

    fun icon(c: Context, pkg: String): Drawable? {
        return try {
            c.packageManager.getApplicationIcon(pkg)
        } catch (e: Exception) {
            null
        }
    }

    fun label(c: Context, pkg: String): String {
        return try {
            val pm = c.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    fun launch(c: Context, pkg: String, cls: String, extraFlags: Int = 0): Boolean {
        return try {
            val i = if (cls.isNotEmpty()) {
                android.content.Intent().setClassName(pkg, cls)
            } else {
                c.packageManager.getLaunchIntentForPackage(pkg)
                    ?: android.content.Intent(android.content.Intent.ACTION_MAIN)
                        .addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(pkg)
            }
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or extraFlags)
            c.startActivity(i)
            Store.addRecent(pkg)
            true
        } catch (e: Exception) {
            false
        }
    }
}

/** Dialogs opened from the service (sidebar, windows, modules) need an overlay window type. */
fun android.app.AlertDialog.Builder.showOverlay(ctx: Context): android.app.AlertDialog {
    val d = create()
    try {
        if (ctx !is android.app.Activity) {
            d.window?.setType(
                if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else WindowManager.LayoutParams.TYPE_PHONE
            )
        }
    } catch (e: Exception) {
    }
    d.show()
    return d
}
