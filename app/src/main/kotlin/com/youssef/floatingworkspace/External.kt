package com.youssef.floatingworkspace

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/**
 * Launch routes for apps that are not workspace modules. Android decides what actually happens:
 * freeform windows only exist when the device enables them, and the split action only comes from
 * an accessibility service the user turned on.
 */
object External {

    /**
     * MIUI and HyperOS have their own small-window mode, started from the recent-apps card.
     * No app can put another app into it, but the helper can open recent apps for the user.
     */
    fun showRecents(ctx: Context): String {
        if (!A11ySplitService.enabled(ctx)) {
            return "Turn on the split helper first, then this opens recent apps"
        }
        if (!A11ySplitService.recents()) {
            return "Recent apps did not open; the helper is not connected yet"
        }
        return "Long-press the app card, then tap the floating window icon"
    }

    fun freeformFeature(ctx: Context): Boolean = try {
        ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
    } catch (e: Exception) {
        false
    }

    fun freeformSetting(ctx: Context): Int = try {
        Settings.Global.getInt(ctx.contentResolver, "enable_freeform_support", -1)
    } catch (e: Exception) {
        -1
    }

    fun freeformLikely(ctx: Context): Boolean = freeformFeature(ctx) || freeformSetting(ctx) == 1

    fun splitSupported(): Boolean = Build.VERSION.SDK_INT >= 24

    fun defaultFloatingBounds(ctx: Context): Rect {
        val dm = ctx.resources.displayMetrics
        val w = Math.min((320 * dm.density).toInt(), dm.widthPixels - 24)
        val h = Math.min((440 * dm.density).toInt(), dm.heightPixels - 160)
        val x = Math.max(0, (dm.widthPixels - w) / 2)
        val y = Math.max(0, (dm.heightPixels - h) / 3)
        return Rect(x, y, x + w, y + h)
    }

    /** Asks for a freeform window at these bounds. Returns a user-facing sentence. */
    fun launchFloating(ctx: Context, pkg: String, b: Rect): String {
        val i = try {
            ctx.packageManager.getLaunchIntentForPackage(pkg)
        } catch (e: Exception) {
            null
        } ?: return "This app has no launchable activity"
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            val opts = ActivityOptions.makeBasic()
            opts.setLaunchBounds(b)
            ctx.startActivity(i, opts.toBundle())
            Store.addRecent(pkg)
            if (freeformLikely(ctx)) "Requested a floating window"
            else "Requested a window. This device reports no freeform support, so Android will most likely open it full screen"
        } catch (e: Exception) {
            "Could not open it: " + (e.message ?: "")
        }
    }

    /**
     * One-tap split: open the first app, ask the system to enter split screen through the
     * accessibility action, then open the second app adjacent to it.
     */
    fun launchSplit(ctx: Context, first: String, second: String, log: (String) -> Unit) {
        val h = Handler(Looper.getMainLooper())
        val a = try {
            ctx.packageManager.getLaunchIntentForPackage(first)
        } catch (e: Exception) {
            null
        }
        if (a == null) {
            log("The first app cannot be launched")
            return
        }
        a.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        try {
            ctx.startActivity(a)
        } catch (e: Exception) {
            log("The first app failed to open: " + (e.message ?: ""))
            return
        }
        log("1/3 opened the first app")
        h.postDelayed({
            if (!A11ySplitService.enabled(ctx)) {
                log("2/3 split helper is off, so the system will not be asked. Opening the second app normally.")
                h.postDelayed({ launchSecond(ctx, second, log) }, 600)
                return@postDelayed
            }
            val ok = A11ySplitService.toggleSplit()
            log(if (ok) "2/3 asked the system for split screen" else "2/3 the system refused the split action")
            h.postDelayed({ launchSecond(ctx, second, log) }, 1200)
        }, 1000)
    }

    private fun launchSecond(ctx: Context, pkg: String, log: (String) -> Unit) {
        val b = try {
            ctx.packageManager.getLaunchIntentForPackage(pkg)
        } catch (e: Exception) {
            null
        }
        if (b == null) {
            log("The second app cannot be launched")
            return
        }
        b.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        try {
            ctx.startActivity(b)
            Store.addRecent(pkg)
            log("3/3 opened the second app next to the first")
        } catch (e: Exception) {
            log("The second app failed to open: " + (e.message ?: ""))
        }
    }

    fun openDeveloperOptions(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) {
            }
        }
    }

    const val HOW_SPLIT = "One tap split works like this: the app opens the first app, asks Android for the " +
            "system split action through the accessibility helper you enable, then opens the second app next to it. " +
            "The helper cannot read screen content, cannot see typing and does not watch any app; it only sends " +
            "that one system action."

    const val HOW_FREEFORM = "Floating windows for other apps need Android freeform support. If the device does not " +
            "offer it, an app cannot create that window, and nothing short of a system change will. Two routes exist " +
            "without root: HyperOS keeps its own floating window gesture (open Recents, long press the app card, choose " +
            "the floating window icon), and freeform can be switched on over adb with " +
            "'adb shell settings put global enable_freeform_support 1' followed by a reboot. After a reboot this app " +
            "will detect it and the Floating launch option starts working."
}
