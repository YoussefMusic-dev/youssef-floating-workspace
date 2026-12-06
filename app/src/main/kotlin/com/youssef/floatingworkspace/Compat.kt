package com.youssef.floatingworkspace

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

class Check(val name: String, val status: Int, val detail: String, val fixLabel: String?, val fix: (() -> Unit)?)

/** Runtime device and permission diagnostics; status 0 = supported, 1 = partial / needs action, 2 = unavailable. */
object Compat {
    const val OK = 0
    const val PARTIAL = 1
    const val NO = 2

    fun isXiaomi(): Boolean {
        val m = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")
    }

    fun romName(): String {
        val props = try {
            val c = Class.forName("android.os.SystemProperties")
            val g = c.getMethod("get", String::class.java)
            val inc = g.invoke(null, "ro.mi.os.version.incremental") as? String ?: ""
            val miui = g.invoke(null, "ro.miui.ui.version.name") as? String ?: ""
            val os = g.invoke(null, "ro.mi.os.version.name") as? String ?: ""
            "|" + inc + "|" + miui + "|" + os
        } catch (e: Throwable) {
            ""
        }
        val hay = (props + "|" + Build.DISPLAY + "|" + Build.VERSION.INCREMENTAL + "|" + Build.VERSION.RELEASE).uppercase()
        return when {
            hay.contains("HYPEROS") || hay.contains("OS1.") || hay.contains("OS2.") -> "HyperOS"
            hay.contains("MIUI") -> "MIUI"
            isXiaomi() -> "Xiaomi ROM (version string not exposed)"
            else -> "AOSP / other"
        }
    }

    fun hasOverlay(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    fun hasNotifAccess(ctx: Context): Boolean {
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: ""
        return flat.contains(ctx.packageName)
    }

    fun canPip(ctx: Context): Boolean = try {
        ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    } catch (e: Exception) {
        false
    }

    fun isFreeform(ctx: Context): Boolean = try {
        ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
    } catch (e: Exception) {
        false
    }

    fun batteryIgnored(ctx: Context): Boolean = try {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(ctx.packageName)
    } catch (e: Exception) {
        false
    }

    fun isLowRam(ctx: Context): Boolean = try {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.isLowRamDevice
    } catch (e: Exception) {
        false
    }

    fun backgroundRestricted(ctx: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 28) {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.isBackgroundRestricted
        } else false
    } catch (e: Exception) {
        false
    }

    fun hasNotifPermission(ctx: Context): Boolean = NotifHelper.hasPermission(ctx)

    fun appCount(ctx: Context): Int = Apps.launchable(ctx).size

    fun openOverlaySettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) {
            }
        }
    }

    fun openBatterySettings(ctx: Context) {
        try {
            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + ctx.packageName))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) {
            }
        }
    }

    fun openNotifAccessSettings(ctx: Context) {
        try {
            ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) {
            }
        }
    }

    /** Best-effort deep links into MIUI/HyperOS autostart and battery screens; each falls back to app details. */
    fun openAutostart(ctx: Context): Boolean {
        val candidates = listOf(
            Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent().setClassName("com.miui.securitycenter", "com.miui.powercenter.PowerSettings"),
            Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT)
        )
        for (i in candidates) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
                return true
            } catch (e: Exception) {
            }
        }
        return false
    }

    fun openAppDetails(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
        }
    }

    fun checks(ctx: Context): List<Check> {
        val out = mutableListOf<Check>()
        out.add(Check("Android version", OK, "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", null, null))
        out.add(Check("Device", OK, "${Build.MANUFACTURER} ${Build.MODEL}", null, null))
        out.add(Check("System environment", OK, romName(), null, null))
        out.add(Check("Screen", OK, screenInfo(ctx), null, null))

        out.add(
            Check("Display over other apps", if (hasOverlay(ctx)) OK else NO,
                if (hasOverlay(ctx)) "Granted: sidebar and floating windows can draw over apps"
                else "Missing. Nothing can float until this is granted.",
                if (hasOverlay(ctx)) null else "Open permission", if (hasOverlay(ctx)) null else ({ openOverlaySettings(ctx) }))
        )
        out.add(
            Check("Notifications", if (hasNotifPermission(ctx)) OK else PARTIAL,
                if (hasNotifPermission(ctx)) "Allowed: foreground service notice is visible"
                else "Denied: the foreground service runs but its notice is hidden, which makes MIUI more likely to kill it.",
                if (hasNotifPermission(ctx)) null else "Allow", if (hasNotifPermission(ctx)) null else ({ NotifHelper.request(ctx) }))
        )
        out.add(
            Check("Battery optimisation", if (batteryIgnored(ctx)) OK else PARTIAL,
                if (batteryIgnored(ctx)) "This app is exempt from Doze app stand-by"
                else "Not exempt: MIUI may freeze the sidebar in the background.",
                if (batteryIgnored(ctx)) null else "Request exemption", if (batteryIgnored(ctx)) null else ({ openBatterySettings(ctx) }))
        )
        out.add(
            Check("Background activity", if (backgroundRestricted(ctx)) PARTIAL else OK,
                if (backgroundRestricted(ctx)) "Background execution is restricted by the system"
                else "Not restricted by the system",
                null, null)
        )
        out.add(
            Check("Picture-in-Picture", if (canPip(ctx)) OK else NO,
                if (canPip(ctx)) "Supported: the browser can be sent to a PiP window" else "Not reported by this device",
                null, null)
        )
        out.add(
            Check("Multi-window", if (Build.VERSION.SDK_INT >= 24) OK else NO,
                if (isFreeform(ctx)) "Freeform windows supported; split-screen also available"
                else "Split-screen available. MIUI decides per app; freeform is not offered by this device.",
                null, null)
        )
        out.add(
            Check("Application visibility", if (appCount(ctx) > 0) OK else NO,
                "${appCount(ctx)} launchable apps visible to the app manager", null, null)
        )
        out.add(
            Check("Foreground service", if (hasOverlay(ctx)) OK else PARTIAL,
                "Special-use foreground service declared; starts only with overlay permission",
                null, null)
        )
        val restarts = Store.restartCount
        val last = Store.lastStart
        out.add(
            Check("Service restart behaviour", OK,
                "Started $restarts time(s) since install; last start " + if (last == 0L) "never" else
                    android.text.format.DateFormat.format("d MMM HH:mm", java.util.Date(last)).toString(),
                null, null)
        )
        out.add(
            Check("Split screen helper", if (A11ySplitService.enabled(ctx)) OK else PARTIAL,
                if (A11ySplitService.enabled(ctx))
                    "Enabled: this app can ask the system for split screen, so one-tap split works"
                else "Off. Without it the app cannot request split screen; it can only open apps full screen.",
                if (A11ySplitService.enabled(ctx)) null else "Enable helper",
                if (A11ySplitService.enabled(ctx)) null else ({ A11ySplitService.openSettings(ctx) }))
        )
        out.add(
            Check("Floating windows for other apps", if (External.freeformLikely(ctx)) OK else NO,
                if (External.freeformLikely(ctx))
                    "Freeform support detected, so other apps can be asked to open in a window"
                else "No freeform support reported (setting value ${External.freeformSetting(ctx)}). " +
                        "Android will open other apps full screen; only workspace tools can float.",
                if (External.freeformLikely(ctx)) null else "Developer options",
                if (External.freeformLikely(ctx)) null else ({ External.openDeveloperOptions(ctx) }))
        )
        out.add(
            Check("Memory", if (isLowRam(ctx)) PARTIAL else OK,
                if (isLowRam(ctx)) "System reports a low-RAM device: Battery saver mode recommended"
                else "Not flagged as low-RAM; ${Runtime.getRuntime().maxMemory() / (1024 * 1024)} MB heap limit for this app",
                null, null)
        )
        return out
    }

    private fun screenInfo(ctx: Context): String {
        val dm = ctx.resources.displayMetrics
        return "${dm.widthPixels} x ${dm.heightPixels} px, ${dm.densityDpi} dpi, ${dm.density}x"
    }
}

object NotifHelper {
    fun hasPermission(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            return nm.areNotificationsEnabled()
        }
        return ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED
    }

    fun request(ctx: Context) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && ctx is android.app.Activity) {
                ctx.requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 91)
            } else {
                val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                i.putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
            }
        } catch (e: Exception) {
        }
    }
}
