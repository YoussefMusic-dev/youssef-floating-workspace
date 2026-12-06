package com.youssef.floatingworkspace

import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** Reusable premium-UI building blocks shared by every module and screen. */
object W {
    fun pad(c: Context, v: View, dp: Int) {
        val p = Ui.dp(c, dp.toFloat())
        v.setPadding(p, p, p, p)
    }

    fun section(c: Context, p: Palette, s: String): TextView {
        val t = Ui.tv(c, s.uppercase(), 11f, p.dim, true)
        t.letterSpacing = 0.08f
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = Ui.dp(c, 6f)
        lp.bottomMargin = Ui.dp(c, 6f)
        t.layoutParams = lp
        return t
    }

    fun scroll(c: Context, child: View): ScrollView {
        val s = ScrollView(c)
        s.isFillViewport = true
        s.addView(child, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ))
        s.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
        )
        return s
    }

    fun item(
        c: Context, p: Palette, icon: View?, title: String, sub: String?, onClick: (() -> Unit)?
    ): LinearLayout {
        val row = Ui.row(c)
        row.setPadding(Ui.dp(c, 8f), Ui.dp(c, 8f), Ui.dp(c, 8f), Ui.dp(c, 8f))
        row.background = Ui.round(Color.TRANSPARENT, Ui.dp(c, 12f))
        if (icon != null) {
            row.addView(icon)
            row.addView(Ui.wspace(c, 10))
        }
        val col = Ui.col(c)
        col.addView(Ui.tv(c, title, 13.5f, p.text))
        if (!sub.isNullOrEmpty()) {
            val s = Ui.tv(c, sub, 11.5f, p.dim)
            s.maxLines = 2
            col.addView(s)
        }
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (onClick != null) {
            row.isClickable = true
            row.setOnClickListener { onClick() }
        }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = Ui.dp(c, 2f)
        row.layoutParams = lp
        return row
    }

    fun field(c: Context, p: Palette, hint: String, multiline: Boolean = false): EditText {
        val e = EditText(c)
        e.hint = hint
        e.setTextColor(p.text)
        e.setHintTextColor(p.dim)
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        e.background = Ui.round(p.surface2, Ui.dp(c, 12f))
        val padH = Ui.dp(c, 12f)
        val padV = Ui.dp(c, 10f)
        e.setPadding(padH, padV, padH, padV)
        e.inputType = if (multiline) {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        } else {
            InputType.TYPE_CLASS_TEXT
        }
        if (multiline) {
            e.minLines = 3
            e.gravity = Gravity.TOP
        }
        e.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        return e
    }

    fun sliderRow(
        c: Context, p: Palette, label: String, value: Int, min: Int, max: Int, unit: String,
        onChange: (Int) -> Unit
    ): LinearLayout {
        val col = Ui.col(c)
        val head = Ui.row(c)
        val name = Ui.tv(c, label, 13f, p.text)
        head.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val valTv = Ui.tv(c, "$value$unit", 12.5f, p.accent, true)
        head.addView(valTv)
        col.addView(head)
        val sb = SeekBar(c)
        sb.max = (max - min).coerceAtLeast(1)
        sb.progress = (value - min).coerceIn(0, sb.max)
        sb.progressTintList = android.content.res.ColorStateList.valueOf(p.accent)
        sb.thumbTintList = android.content.res.ColorStateList.valueOf(p.accent)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, prog: Int, fromUser: Boolean) {
                val v = min + prog
                valTv.text = "$v$unit"
                if (fromUser) onChange(v)
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        col.addView(sb)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = Ui.dp(c, 6f)
        col.layoutParams = lp
        return col
    }

    fun switchRow(
        c: Context, p: Palette, label: String, sub: String, checked: Boolean,
        onChange: (Boolean) -> Unit
    ): LinearLayout {
        val row = Ui.row(c)
        val col = Ui.col(c)
        col.addView(Ui.tv(c, label, 13.5f, p.text))
        if (sub.isNotEmpty()) col.addView(Ui.tv(c, sub, 11.5f, p.dim))
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(c)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { _, b -> onChange(b) }
        row.addView(sw)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = Ui.dp(c, 8f)
        row.layoutParams = lp
        return row
    }

    fun chip(c: Context, p: Palette, text: String, active: Boolean, onClick: () -> Unit): TextView {
        val t = Ui.tv(c, text, 12f, if (active) p.bg else p.text, active)
        t.gravity = Gravity.CENTER
        t.setPadding(Ui.dp(c, 12f), Ui.dp(c, 7f), Ui.dp(c, 12f), Ui.dp(c, 7f))
        t.background = if (active) Ui.round(p.accent, Ui.dp(c, 20f)) else Ui.round(p.surface2, Ui.dp(c, 20f))
        t.isClickable = true
        t.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.rightMargin = Ui.dp(c, 6f)
        t.layoutParams = lp
        return t
    }

    fun badge(c: Context, p: Palette, text: String, color: Int): TextView {
        val t = Ui.tv(c, text, 10.5f, color, true)
        t.setPadding(Ui.dp(c, 7f), Ui.dp(c, 3f), Ui.dp(c, 7f), Ui.dp(c, 3f))
        t.background = Ui.round(Color.argb(28, Color.red(color), Color.green(color), Color.blue(color)), Ui.dp(c, 8f))
        return t
    }

    fun body(c: Context, p: Palette): LinearLayout {
        val l = Ui.col(c)
        l.setPadding(Ui.dp(c, 12f), Ui.dp(c, 12f), Ui.dp(c, 12f), Ui.dp(c, 12f))
        return l
    }

    fun gap(c: Context, h: Int): View = Ui.space(c, h)
}
