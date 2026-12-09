package com.jaipur.deployment

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.MediaController
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import java.io.File

class VideoPlayerActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        setContentView(R.layout.activity_video)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val path = intent.getStringExtra("path")
        val file = path?.let { File(it) }
        if (file == null || !file.exists()) {
            finish()
            return
        }

        findViewById<TextView>(R.id.video_title).text = intent.getStringExtra("title") ?: "Briefing"
        findViewById<Button>(R.id.video_close).setOnClickListener { finish() }

        val spinner = findViewById<ProgressBar>(R.id.spinner)
        val video = findViewById<VideoView>(R.id.video)
        video.setMediaController(MediaController(this).also { it.setAnchorView(video) })
        video.setVideoPath(file.absolutePath)
        video.setOnPreparedListener {
            spinner.visibility = ProgressBar.GONE
            it.isLooping = false
            video.start()
        }
        video.setOnErrorListener { _, _, _ ->
            Toast.makeText(this, "This video could not play.", Toast.LENGTH_SHORT).show()
            finish()
            true
        }
    }
}
