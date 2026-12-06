package com.youssef.floatingworkspace

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.DisplayMetrics
import java.io.File
import java.io.FileOutputStream

/** One-shot screen capture with the system MediaProjection consent dialog. */
class ShotActivity : Activity() {
    companion object {
        private const val REQ = 7001
        fun start(ctx: Context) {
            try {
                ctx.startActivity(Intent(ctx, ShotActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                Ui.toastShort(ctx, "Capture is unavailable")
            }
        }
    }

    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < 21) {
            Ui.toastShort(this, "Screen capture needs Android 5 or newer")
            finish()
            return
        }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ)
        } catch (e: Exception) {
            Ui.toastShort(this, "Capture dialog could not open")
            finish()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ) {
            finish()
            return
        }
        if (resultCode != RESULT_OK || data == null) {
            Ui.toastShort(this, "Capture cancelled")
            finish()
            return
        }
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = mpm.getMediaProjection(resultCode, data)
            Handler(Looper.getMainLooper()).postDelayed({ capture() }, 600)
        } catch (e: Exception) {
            Ui.toastShort(this, "Capture failed: " + (e.message ?: ""))
            finish()
        }
    }

    private fun capture() {
        val proj = projection
        if (proj == null) {
            finish()
            return
        }
        val dm = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(dm)
        val w = dm.widthPixels
        val h = dm.heightPixels
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = r
        display = proj.createVirtualDisplay(
            "ws-shot", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
        )
        r.setOnImageAvailableListener({ ir ->
            var bmp: Bitmap? = null
            try {
                val image = ir.acquireLatestImage()
                if (image != null) {
                    val plane = image.planes[0]
                    val rowPadding = plane.rowStride - plane.pixelStride * w
                    val b = Bitmap.createBitmap(w + rowPadding / plane.pixelStride, h, Bitmap.Config.ARGB_8888)
                    b.copyPixelsFromBuffer(plane.buffer)
                    bmp = Bitmap.createBitmap(b, 0, 0, w, h)
                    image.close()
                }
            } catch (e: Exception) {
            }
            if (bmp != null) save(bmp!!)
            Handler(Looper.getMainLooper()).post { cleanup() }
        }, Handler(Looper.getMainLooper()))
    }

    private fun save(bmp: Bitmap) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = android.content.ContentValues()
                values.put(MediaStore.Images.Media.DISPLAY_NAME, "ws-shot-" + System.currentTimeMillis() + ".png")
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FloatingWorkspace")
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    Ui.toastShort(this, "Saved to Pictures/FloatingWorkspace")
                    return
                }
            }
            val dir = File(getExternalFilesDir(null), "screenshots")
            dir.mkdirs()
            val f = File(dir, "ws-shot-" + System.currentTimeMillis() + ".png")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Ui.toastShort(this, "Saved to " + f.absolutePath)
        } catch (e: Exception) {
            Ui.toastShort(this, "Saving failed: " + (e.message ?: ""))
        }
    }

    private fun cleanup() {
        try {
            display?.release()
        } catch (e: Exception) {
        }
        try {
            reader?.close()
        } catch (e: Exception) {
        }
        try {
            projection?.stop()
        } catch (e: Exception) {
        }
        display = null
        reader = null
        projection = null
        finish()
    }

    override fun onDestroy() {
        try {
            projection?.stop()
        } catch (e: Exception) {
        }
        super.onDestroy()
    }
}
