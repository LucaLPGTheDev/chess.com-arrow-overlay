
package com.chessarrow

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import java.util.concurrent.Executors

class ScreenService : Service() {

    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var wm: WindowManager? = null
    private var arrow: ArrowView? = null

    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private val tracker = GameTracker()
    private var prevRead: IntArray? = null
    private var lastKey = ""

    private val exec = Executors.newSingleThreadExecutor()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val nm = getSystemService(NotificationManager::class.java)

        nm.createNotificationChannel(
            NotificationChannel(
                "cap",
                "ChessArrow",
                NotificationManager.IMPORTANCE_LOW
            )
        )

        val n = Notification.Builder(this, "cap")
            .setContentTitle("ChessArrow running")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                1,
                n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(1, n)
        }

        val code = intent.getIntExtra("code", 0)

        @Suppress("DEPRECATION")
        val data = intent.getParcelableExtra<Intent>("data")

        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        PieceReader.load(this)

        val mpm =
            getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

        projection = mpm.getMediaProjection(code, data)

        projection!!.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    stopSelf()
                }
            },
            handler
        )

        // Bildschirmgröße ermitteln
        val dm = DisplayMetrics()

        @Suppress("DEPRECATION")
        getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
            .getRealMetrics(dm)

        val w = dm.widthPixels
        val h = dm.heightPixels

        // Bildschirmaufnahme erstellen
        reader = ImageReader.newInstance(
            w,
            h,
            PixelFormat.RGBA_8888,
            2
        )

        display = projection!!.createVirtualDisplay(
            "cap",
            w,
            h,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface,
            null,
            null
        )

        // Overlay erstellen
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        arrow = ArrowView(this)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        wm!!.addView(arrow, lp)

        arrow!!.label = "ChessArrow: looking for a board..."

        running = true
        handler.post(tick)

        return START_NOT_STICKY
    }

    // Overlay kurz ausblenden, damit es nicht selbst aufgenommen wird.
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return

            arrow?.alpha = 0f

            handler.postDelayed({
                grab()
            }, 150)
        }
    }

    private fun grab() {
        if (!running) return

        val img = reader?.acquireLatestImage()

        if (img != null) {
            try {
                val bmp = toBitmap(img)
                process(bmp)
                bmp.recycle()

            } catch (e: Exception) {
                arrow?.label =
                    "ChessArrow error: " + e.javaClass.simpleName

            } finally {
                img.close()
            }
        }

        arrow?.alpha = 1f
        arrow?.invalidate()

        handler.postDelayed(tick, 500)
    }

    private fun process(bmp: Bitmap) {

        val a = arrow ?: return

        // Schachbrett im Screenshot erkennen
        val rect = BoardDetector.detect(bmp)

        if (rect == null) {
            a.board = null
            a.show = false
            a.label = "ChessArrow: no board found"
            lastKey = ""
            return
        }

        /*
         * WICHTIG:
         * BoardDetector liefert Screenshot-Koordinaten.
         * ArrowView benötigt lokale Fensterkoordinaten.
         */

        val location = IntArray(2)
        a.getLocationOnScreen(location)

        val overlayRect = Rect(
            rect.left - location[0],
            rect.top - location[1],
            rect.right - location[0],
            rect.bottom - location[1]
        )

        // Rechteck für die Anzeige
        a.board = overlayRect

        // PieceReader verwendet weiterhin Screenshot-Koordinaten!
        val f = PieceReader.features(bmp, rect)

        val cal = PieceReader.tryCalibrate(f)

        if (cal != 0) {
            PieceReader.save(this)
            tracker.reset(cal == 1)
            prevRead = null
        }

        if (!PieceReader.ready()) {
            a.show = false
            a.label =
                "ChessArrow: start a NEW game so I can learn the pieces"
            return
        }

        if (!tracker.started) {
            tracker.whiteBottom = PieceReader.guessWhiteBottom(f)
        }

        val wb = tracker.whiteBottom

        val b = PieceReader.readBoard(f, wb)

        if (b == null) {
            a.show = false
            a.label = "ChessArrow: reading board..."
            lastKey = ""
            prevRead = null
            return
        }

        val prev = prevRead
        prevRead = b

        if (prev == null || !prev.contentEquals(b)) {
            a.show = false
            a.label = "ChessArrow: board changed..."
            lastKey = ""
            return
        }

        val pos = tracker.update(b)

        if (pos.white != wb) {
            a.show = false
            a.label = "ChessArrow: opponent's turn"
            lastKey = ""
            return
        }

        val key = b.joinToString(",") +
            pos.white +
            pos.castle +
            pos.ep

        if (key == lastKey) return

        lastKey = key

        a.show = false
        a.label = "ChessArrow: thinking..."

        val elo = getSharedPreferences(
            "cfg",
            MODE_PRIVATE
        ).getInt("elo", 1400)

        // Lokales Overlay-Rechteck für den Pfeil sichern
        val r = Rect(overlayRect)

        exec.execute {

            val m = Engine.choose(pos, elo)

            handler.post {

                if (!running || lastKey != key) {
                    return@post
                }

                val v = arrow ?: return@post

                if (m == null) {
                    v.label = "ChessArrow: game over"
                    v.invalidate()
                    return@post
                }

                val from = m and 63
                val to = (m shr 6) and 63

                fun cx(sq: Int): Float {
                    val file = sq and 7
                    val col = if (wb) file else 7 - file

                    return r.left +
                        (col + 0.5f) * r.width() / 8f
                }

                fun cy(sq: Int): Float {
                    val rank = sq shr 3
                    val row = if (wb) 7 - rank else rank

                    return r.top +
                        (row + 0.5f) * r.height() / 8f
                }

                v.fx = cx(from)
                v.fy = cy(from)

                v.tx = cx(to)
                v.ty = cy(to)

                v.show = true
                v.label = "ChessArrow: your move (Elo $elo)"

                v.invalidate()
            }
        }
    }

    private fun toBitmap(img: Image): Bitmap {

        val p = img.planes[0]

        val rowPad =
            p.rowStride - p.pixelStride * img.width

        val full = Bitmap.createBitmap(
            img.width + rowPad / p.pixelStride,
            img.height,
            Bitmap.Config.ARGB_8888
        )

        full.copyPixelsFromBuffer(p.buffer)

        val cropped = Bitmap.createBitmap(
            full,
            0,
            0,
            img.width,
            img.height
        )

        if (cropped !== full) {
            full.recycle()
        }

        return cropped
    }

    override fun onDestroy() {

        running = false

        handler.removeCallbacksAndMessages(null)

        exec.shutdownNow()

        try {
            arrow?.let {
                wm?.removeView(it)
            }
        } catch (_: Exception) {
        }

        display?.release()
        reader?.close()
        projection?.stop()

        super.onDestroy()
    }
}
