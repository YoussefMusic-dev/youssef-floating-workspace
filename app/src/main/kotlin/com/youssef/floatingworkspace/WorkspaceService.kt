package com.youssef.floatingworkspace

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder

/** Foreground host for the sidebar and every floating window. */
class WorkspaceService : Service() {

    companion object {
        const val ACTION_START = "com.youssef.floatingworkspace.action.START"
        const val ACTION_STOP = "com.youssef.floatingworkspace.action.STOP"
        const val ACTION_TOGGLE = "com.youssef.floatingworkspace.action.TOGGLE"
        const val ACTION_MODULE = "com.youssef.floatingworkspace.action.MODULE"
        const val ACTION_REFRESH = "com.youssef.floatingworkspace.action.REFRESH"
        const val EXTRA_MODULE = "module"
        const val NOTIF_ID = 41
        const val CHANNEL = "workspace_service"

        @Volatile
        var running = false
            private set

        private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

        fun addListener(l: () -> Unit) {
            if (!listeners.contains(l)) listeners.add(l)
        }

        fun removeListener(l: () -> Unit) {
            listeners.remove(l)
        }

        private fun publish() {
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            for (l in listeners) {
                main.post {
                    try {
                        l()
                    } catch (e: Exception) {
                    }
                }
            }
        }

        fun start(ctx: Context) {
            val i = Intent(ctx, WorkspaceService::class.java).setAction(ACTION_START)
            try {
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
            } catch (e: Exception) {
                Ui.toastShort(ctx, "Service could not start: " + (e.message ?: ""))
            }
        }

        fun stop(ctx: Context) {
            val i = Intent(ctx, WorkspaceService::class.java).setAction(ACTION_STOP)
            try {
                ctx.startService(i)
            } catch (e: Exception) {
                running = false
            }
        }

        fun toggle(ctx: Context) {
            val i = Intent(ctx, WorkspaceService::class.java).setAction(ACTION_TOGGLE)
            try {
                if (running) ctx.startService(i) else start(ctx)
            } catch (e: Exception) {
                Ui.toastShort(ctx, "Not running")
            }
        }

        fun openModule(ctx: Context, id: String) {
            val i = Intent(ctx, WorkspaceService::class.java)
                .setAction(ACTION_MODULE)
                .putExtra(EXTRA_MODULE, id)
            try {
                if (running) ctx.startService(i) else {
                    start(ctx)
                    val j = Intent(ctx, WorkspaceService::class.java)
                        .setAction(ACTION_MODULE).putExtra(EXTRA_MODULE, id)
                    ctx.startService(j)
                }
            } catch (e: Exception) {
            }
        }
    }

    lateinit var engine: WindowEngine
    lateinit var sidebar: Sidebar
    private var pendingModule: String? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        createChannel()
        try {
            startForeground(NOTIF_ID, buildNotification())
        } catch (e: Exception) {
        }
        Store.restartCount += 1
        Store.lastStart = System.currentTimeMillis()
        Store.save()
        engine = WindowEngine(this)
        sidebar = Sidebar(this)
        running = true
        publish()
        if (Compat.hasOverlay(this)) sidebar.attach()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                if (!Compat.hasOverlay(this)) {
                    Ui.toastShort(this, "Grant display-over-other-apps first")
                } else {
                    sidebar.attach()
                    sidebar.toggle()
                }
            }
            ACTION_MODULE -> {
                val id = intent.getStringExtra(EXTRA_MODULE)
                if (id != null) {
                    if (Compat.hasOverlay(this)) engine.openModule(id)
                    else pendingModule = id
                }
            }
            ACTION_REFRESH -> sidebar.refresh()
            else -> {
                if (!Compat.hasOverlay(this)) {
                    Ui.toastShort(this, "Grant display-over-other-apps to show the sidebar")
                }
            }
        }
        val pm = pendingModule
        if (pm != null && Compat.hasOverlay(this)) {
            pendingModule = null
            engine.openModule(pm)
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        try {
            sidebar.detach()
            sidebar.attach()
        } catch (e: Exception) {
        }
    }

    override fun onDestroy() {
        running = false
        publish()
        Store.lastStop = System.currentTimeMillis()
        Store.save()
        try {
            sidebar.detach()
        } catch (e: Exception) {
        }
        try {
            engine.removeAll()
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    fun refreshSidebar() {
        try {
            sidebar.refresh()
        } catch (e: Exception) {
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(CHANNEL, "Floating workspace", NotificationManager.IMPORTANCE_LOW)
            ch.description = "Keeps the sidebar and floating windows alive"
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggle = PendingIntent.getService(
            this, 2, Intent(this, WorkspaceService::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 3, Intent(this, WorkspaceService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        return b.setContentTitle("Floating Workspace")
            .setContentText("Sidebar and windows are running")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Toggle sidebar", toggle).build())
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }
}
