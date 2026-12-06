# Floating Workspace

A native Android multitasking workspace: a floating edge sidebar, a floating window engine,
mini windows, popup tools, app groups, workspace profiles, universal search, a device
compatibility checker and Android split-screen / Picture-in-Picture integration.

Package: `com.youssef.floatingworkspace`
Version: 1.0.1 (versionCode 2)
Built against: Android 14 (API 34), minimum Android 8.0 (API 26)

## Install

1. Copy `FloatingWorkspace-1.0.1.apk` to the phone and open it.
2. Allow "install unknown apps" for the file manager or Chrome if the phone asks.
3. Install and open **Floating Workspace**.

## First-run setup (required, in this order)

1. **Display over other apps** - tap Fix on the Home screen. Without this permission nothing
   can float; the app cannot draw over other apps.
2. **Notifications** - allow. The foreground service notification is what keeps MIUI/HyperOS
   from freezing the sidebar. A hidden notification makes the service much easier to kill.
3. **Battery optimisation** - request the exemption. Then in MIUI/HyperOS also set
   Settings > Apps > Floating Workspace > Battery saver > **No restrictions**.
4. **Autostart** (MIUI/HyperOS only) - Settings > Apps > Floating Workspace > Autostart > allow.
   Android does not let an app read or set this, so the app can only open the screen for you.
5. **Notification access** - optional, only for the notification history module.

Then tap **Start** on the Home screen. A handle appears on the chosen screen edge.

## Using it

- Tap the handle, or drag it inward, to open the sidebar.
- Long-press the handle for quick actions. Swipe up on it to open Workspaces.
- Drag one sidebar icon onto another to reorder. Long-press does not open a menu; use
  **More > Organise sidebar** for the menu-based reordering and favourites.
- Tap a tool to open it as a floating window. Drag the title bar to move, drag any edge or
  corner to resize, double-tap the title bar to maximise, long-press it for the window menu
  (pin, snap, transparency, minimise, close).
- Minimise turns a window into a small draggable pill; tap it to restore.
- Settings > Activator switches between a small handle and a full edge strip.

## Architecture

```
app/src/main/kotlin/com/youssef/floatingworkspace/
  Core.kt             Item / Group / Workspace / Settings models + Store (JSON in SharedPreferences)
  Ui.kt               Palette, view helpers, GlyphDrawable icon set, Apps (PackageManager index)
  Widgets.kt          Shared UI blocks (rows, sliders, switches, chips)
  Windows.kt          WindowEngine: floating windows, drag, 8-way resize, snap, z-order,
                      maximise/restore, transparency, minimise to mini window, saved layouts
  Sidebar.kt          Sidebar: edge activator, panel, search, tabs, grid, drag reorder, folders
  WorkspaceService.kt Foreground service hosting the sidebar and all windows
  Modules.kt          ModuleHost/WsModule contracts + Calculator, Notes, To-do, Calendar,
                      Clock, Timer, Files, Browser, Clipboard, Quick settings
  Modules2.kt         Search, App manager, Media, Notifications, Workspaces, Groups,
                      Split screen, Compatibility, Settings, Screenshot modules
  Compat.kt           Device/ROM diagnostics and permission deep links
  MainActivity.kt     In-app dashboard: status, setup checklist, tools, apps, spaces, settings, diagnostics
  PipActivity.kt      Real Android Picture-in-Picture host for the browser
  ShotActivity.kt     MediaProjection consent + one-shot screen capture
  NotifListener.kt    NotificationListenerService for notification history (in Modules2.kt)
  FileProviderLite.kt Minimal content provider for handing files to other apps
```

Three execution models, kept separate on purpose:

- **Native workspace modules** render inside the app's own floating windows (all 20 tools).
- **External apps** are launched through intents; split-screen uses the system multi-window
  flags and MIUI decides the result. External app UI is never embedded in a workspace window.
- **Overlay tools** are the sidebar, windows and mini windows drawn with
  `TYPE_APPLICATION_OVERLAY` under the `SYSTEM_ALERT_WINDOW` grant.

## Permissions and why

| Permission | Why |
| --- | --- |
| SYSTEM_ALERT_WINDOW | Draw the sidebar and windows over other apps |
| FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE | Keep the sidebar alive with a visible notice |
| POST_NOTIFICATIONS | Show that notice (Android 13+) |
| INTERNET | The browser module |
| REQUEST_IGNORE_BATTERY_OPTIMIZATIONS | Ask for the battery exemption |

No storage, location, contacts, camera or accessibility permissions are requested.

## Known limits (Android and Xiaomi, not bugs)

- Another app's UI cannot be shown inside a workspace window. Android has no supported API
  for that; external apps open through intents and split-screen.
- `FLAG_ACTIVITY_LAUNCH_ADJACENT` is a request. MIUI applies it only when the device is
  already in split mode, so the second app may open full screen.
- Clipboard contents can only be read while the app has focus (Android 10+).
- A screenshot needs the system consent dialog for every capture.
- Notification history needs notification access; it is not readable without it.
- Shared storage (`/sdcard`) is not browsable without broad storage permissions, so Files
  shows the app's own folders and hands off to the system file manager.
- The full-edge activator captures touches on that edge; the small handle does not.
- Any background service can be killed by the system. Autostart plus no battery restriction
  makes it reliable in practice, not permanent.

## Building

The app builds with Gradle (AGP 8.5.2, Kotlin 2.1.0, JDK 17, compileSdk 34):

```
./gradlew assembleRelease
```

Release builds are signed when `FW_KEYSTORE_PATH`, `FW_KEYSTORE_PASSWORD`, `FW_KEY_ALIAS` and
`FW_KEY_PASSWORD` are set in the environment; without them the build produces an unsigned APK.

GitHub Actions (`.github/workflows/android.yml`) builds the release APK, checks the permission
set and the signing certificate fingerprint, then runs an API 34 emulator smoke test that
installs the app, grants overlay, launches it, starts the workspace service and drives the
sidebar, the panel, floating windows (drag and resize), the compatibility checker and settings.
A release is published only when that smoke test passes.
