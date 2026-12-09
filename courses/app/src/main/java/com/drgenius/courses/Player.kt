package com.drgenius.courses

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.google.firebase.storage.StreamDownloadTask
import java.io.File
import kotlin.random.Random

/** Opens a lesson: downloads it into the encrypted vault first if needed, then plays it. */
fun Base.openLesson(l: Lesson, onDownloaded: () -> Unit) {
    if (Vault.has(this, l)) {
        playLesson(l)
        return
    }
    var task: StreamDownloadTask? = null
    val (box, set) = progress("جاري تنزيل الدرس…") { task?.cancel() }
    val (t, tmp) = Repo.download(this, l)
    task = t
    t.addOnProgressListener(this) { s ->
        val total = if (s.totalByteCount > 0) s.totalByteCount else l.size
        if (total > 0) set("جاري تنزيل الدرس… ${100 * s.bytesTransferred / total}%")
    }
    t.addOnSuccessListener(this) {
        box.dismiss()
        onDownloaded()
        playLesson(l)
    }
    t.addOnFailureListener(this) { e ->
        tmp.delete()
        box.dismiss()
        toast(friendly(e))
    }
}

fun Context.playLesson(l: Lesson) {
    startActivity(
        Intent(this, PlayerActivity::class.java)
            .putExtra("file", Vault.file(this, l).path)
            .putExtra("id", l.id)
    )
}

@OptIn(UnstableApi::class)
class PlayerActivity : Base() {
    private var player: ExoPlayer? = null
    private var id = ""
    private val dm by lazy { getSystemService(DisplayManager::class.java) }
    private val displays = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = checkDisplays()
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) = checkDisplays()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        id = intent.getStringExtra("id") ?: ""
        val file = File(intent.getStringExtra("file") ?: "")
        if (!file.exists()) {
            toast("الدرس مش متنزّل")
            finish()
            return
        }
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        val view = PlayerView(this)
        root.addView(view, FrameLayout.LayoutParams(M, M))
        val mark = Store.watermark(this).ifEmpty { Repo.auth.currentUser?.email ?: "" }
        root.addView(Watermark(this, mark), FrameLayout.LayoutParams(M, M))
        setContentView(root)

        val key = Vault.key(this)
        val source = ProgressiveMediaSource.Factory(DataSource.Factory { VaultDataSource(key) })
            .createMediaSource(MediaItem.fromUri(Uri.fromFile(file)))
        val p = ExoPlayer.Builder(this).build()
        p.setMediaSource(source)
        p.prepare()
        val saved = Store.pos(this, id)
        if (saved > 0) p.seekTo(saved)
        p.playWhenReady = true
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    Store.setWatched(this@PlayerActivity, id)
                    Store.setPos(this@PlayerActivity, id, 0)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                toast("مش قادر أشغّل الفيديو. امسحه من القائمة (ضغطة طويلة) ونزّله تاني")
            }
        })
        view.player = p
        player = p
    }

    override fun onStart() {
        super.onStart()
        dm.registerDisplayListener(displays, Handler(Looper.getMainLooper()))
        checkDisplays()
    }

    override fun onStop() {
        super.onStop()
        dm.unregisterDisplayListener(displays)
        player?.pause()
        savePos()
    }

    override fun onDestroy() {
        super.onDestroy()
        player?.release()
        player = null
    }

    private fun savePos() {
        val p = player ?: return
        val d = p.duration
        val pos = p.currentPosition
        if (d > 0 && pos > d * 0.9) Store.setWatched(this, id)
        if (p.playbackState != Player.STATE_ENDED) Store.setPos(this, id, pos)
    }

    /** Stops playback if the screen is being mirrored or cast to another display. */
    private fun checkDisplays() {
        if (dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).isNotEmpty()) {
            player?.pause()
            toast("اقفل عرض الشاشة على جهاز تاني عشان تكمّل الفيديو")
            finish()
        }
    }
}

/** The student's name and phone floating over the video, so any filmed copy points back to them. */
class Watermark(c: Context, private val text: String) : View(c) {
    private val main = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99FFFFFF.toInt()
        textSize = 15f * c.resources.displayMetrics.scaledDensity
        setShadowLayer(3f, 1f, 1f, 0x88000000.toInt())
    }
    private val faint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x16FFFFFF
        textSize = 13f * c.resources.displayMetrics.scaledDensity
    }
    private var px = 0.1f
    private var py = 0.2f
    private val h = Handler(Looper.getMainLooper())
    private val move = object : Runnable {
        override fun run() {
            px = Random.nextFloat() * 0.6f + 0.05f
            py = Random.nextFloat() * 0.8f + 0.1f
            invalidate()
            h.postDelayed(this, 4000)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        h.post(move)
    }

    override fun onDetachedFromWindow() {
        h.removeCallbacks(move)
        super.onDetachedFromWindow()
    }

    override fun onDraw(cv: Canvas) {
        if (text.isEmpty()) return
        val w = width.toFloat()
        val hh = height.toFloat()
        cv.save()
        cv.rotate(-25f, w / 2, hh / 2)
        val step = faint.measureText(text) + 120f
        var y = -hh
        var row = 0
        while (y < hh * 2) {
            var x = -w + (row % 2) * step / 2
            while (x < w * 2) {
                cv.drawText(text, x, y, faint)
                x += step
            }
            y += 170f
            row++
        }
        cv.restore()
        cv.drawText(text, px * w, py * hh, main)
    }
}
