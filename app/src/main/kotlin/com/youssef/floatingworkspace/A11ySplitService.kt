package com.youssef.floatingworkspace

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Minimal accessibility service whose only job is to ask the system for the split-screen action.
 * No window content, no gestures, no events: canRetrieveWindowContent is false in its config.
 */
class A11ySplitService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: A11ySplitService? = null

        fun componentName(ctx: Context): String =
            ctx.packageName + "/" + A11ySplitService::class.java.name

        /** True when the user has enabled this service in Accessibility settings. */
        fun enabled(ctx: Context): Boolean {
            val flat = try {
                Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            } catch (e: Exception) {
                null
            } ?: return false
            val target = componentName(ctx)
            return flat.split(':').any { it.equals(target, true) || it.equals(A11ySplitService::class.java.name, true) }
        }

        /** True when the service is enabled and currently connected, so a global action can actually be sent. */
        fun ready(): Boolean = instance != null

        fun toggleSplit(): Boolean {
            val s = instance ?: return false
            return try {
                s.performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            } catch (e: Exception) {
                false
            }
        }

        /** Opens the recent-apps switcher, which is where MIUI and HyperOS start a small floating window. */
        fun recents(): Boolean {
            val s = instance ?: return false
            return try {
                s.performGlobalAction(GLOBAL_ACTION_RECENTS)
            } catch (e: Exception) {
                false
            }
        }

        fun openSettings(ctx: Context) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                Ui.toastShort(ctx, "Accessibility settings could not be opened")
            }
        }
    }
}
