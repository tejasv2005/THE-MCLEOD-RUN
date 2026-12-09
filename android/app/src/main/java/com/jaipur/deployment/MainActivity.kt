package com.jaipur.deployment

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Environment
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import java.io.BufferedInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.io.File
import java.util.concurrent.Executor

class MainActivity : FragmentActivity() {

    private lateinit var webView: WebView
    private lateinit var lockView: View
    private lateinit var offlineView: View
    private lateinit var fullscreenView: FrameLayout
    private lateinit var lockNote: TextView
    private lateinit var lockError: TextView

    private val prefs by lazy { getSharedPreferences(Reminders.PREFS, Context.MODE_PRIVATE) }
    private var customView: View? = null
    private var fileCallback: android.webkit.ValueCallback<Array<Uri>>? = null
    private var pendingNotification: PendingNotification = PendingNotification.NONE
    private var locked = false
    private var promptShowing = false
    private var started = false
    private var backgroundedAt = 0L
    private var swChecked = false

    private val videoTitles = listOf(
        "Frequent flyer's travel EDC",
        "Travel EDC · 100 hours a year",
        "Premium travel kit & EDC",
        "Unique travel kit",
        "51 tiny essentials"
    )

    private enum class PendingNotification { NONE, SCHEDULE, TEST }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val action = pendingNotification
            pendingNotification = PendingNotification.NONE
            if (granted) {
                Reminders.schedule(this)
                if (action == PendingNotification.TEST) {
                    Reminders.notify(this, 990, "Reminders are live", "You will get exam, train and wedding alerts.")
                }
                notifyResult(true)
            } else {
                notifyResult(false)
                toast("Notification permission is off.")
            }
        }

    private val filePicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            fileCallback?.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            )
            fileCallback = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webview)
        lockView = findViewById(R.id.lock)
        offlineView = findViewById(R.id.offline)
        fullscreenView = findViewById(R.id.fullscreen)
        lockNote = findViewById(R.id.lock_note)
        lockError = findViewById(R.id.lock_error)

        applyInsets()
        configureWebView()

        findViewById<Button>(R.id.unlock).setOnClickListener { promptForApp() }
        findViewById<Button>(R.id.retry).setOnClickListener {
            offlineView.visibility = View.GONE
            webView.loadUrl("$SITE_URL?v=$ASSET_VERSION")
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    webView.webChromeClient?.onHideCustomView()
                    return
                }
                if (locked) {
                    finish()
                    return
                }
                webView.evaluateJavascript(
                    "(function(){try{return !!(window.handleAndroidBack&&window.handleAndroidBack())}catch(e){return false}})()"
                ) { handled ->
                    if (handled != "true") finish()
                }
            }
        })

        if (prefs.getBoolean("biometric", true)) lockApp() else showApp()
        started = true
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        if (!started) return
        if (!locked && prefs.getBoolean("biometric", true)) {
            if (backgroundedAt > 0 && System.currentTimeMillis() - backgroundedAt > 5 * 60 * 1000) {
                lockApp()
            }
        }
    }

    override fun onPause() {
        webView.onPause()
        backgroundedAt = System.currentTimeMillis()
        super.onPause()
    }

    private fun applyInsets() {
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(0, bars.top, 0, maxOf(bars.bottom, ime.bottom))
            insets
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        webView.setBackgroundColor(Color.parseColor("#0E0E0C"))
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        webView.isVerticalScrollBarEnabled = false
        webView.isHapticFeedbackEnabled = true
        if (prefs.getInt("assetVersion", 0) < ASSET_VERSION) {
            webView.clearCache(true)
            prefs.edit().putInt("assetVersion", ASSET_VERSION).apply()
        }
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
            useWideViewPort = true
            loadWithOverviewMode = false
            textZoom = 100
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            userAgentString = "$userAgentString JaipurApp/2.0"
        }
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        webView.addJavascriptInterface(Bridge(), "JaipurNative")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                if (uri.host == SITE_HOST) return false
                openExternal(uri)
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (url.startsWith("http")) offlineView.visibility = View.GONE
                view.evaluateJavascript("document.documentElement.classList.add('native-app');", null)
                if (swChecked) return
                swChecked = true
                view.evaluateJavascript(
                    "(function(){if(!navigator.serviceWorker)return;navigator.serviceWorker.getRegistrations()" +
                        ".then(function(rs){if(rs.length){Promise.all(rs.map(function(r){return r.unregister()}))" +
                        ".then(function(){location.reload()})}})})()",
                    null
                )
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    webView.visibility = View.INVISIBLE
                    offlineView.visibility = View.VISIBLE
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                customView = view
                fullscreenView.addView(view)
                fullscreenView.visibility = View.VISIBLE
                webView.visibility = View.INVISIBLE
            }

            override fun onHideCustomView() {
                fullscreenView.removeAllViews()
                fullscreenView.visibility = View.GONE
                customView = null
                if (!locked) webView.visibility = View.VISIBLE
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: android.webkit.ValueCallback<Array<Uri>>,
                params: WebChromeClient.FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                return try {
                    filePicker.launch(Intent.createChooser(intent, "Import backup"))
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }

            override fun onConsoleMessage(message: android.webkit.ConsoleMessage?): Boolean {
                android.util.Log.d("JaipurWeb", "${message?.message()} @ ${message?.lineNumber()}")
                return true
            }
        }

        webView.setDownloadListener { url, _, _, _, _ ->
            if (!url.startsWith("blob:")) openExternal(Uri.parse(url))
        }

        if (networkAvailable()) webView.loadUrl("$SITE_URL?v=$ASSET_VERSION") else {
            offlineView.visibility = View.VISIBLE
        }
    }

    private fun networkAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        return cm.activeNetwork != null
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            toast("No app can open that link.")
        }
    }

    private fun showApp() {
        locked = false
        lockView.visibility = View.GONE
        webView.visibility = View.VISIBLE
    }

    private fun lockApp() {
        locked = true
        lockError.text = ""
        lockNote.text = "Fingerprint required to open Jaipur Deployment."
        lockView.visibility = View.VISIBLE
        webView.visibility = View.INVISIBLE
        lockView.postDelayed({ promptForApp() }, 280)
    }

    private val authenticators: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }

    private fun canAuthenticate(): Boolean =
        BiometricManager.from(this).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    private fun promptForApp() {
        if (!locked || promptShowing) return
        if (!canAuthenticate()) {
            showApp()
            return
        }
        authenticate("app") { ok ->
            if (ok) showApp() else lockError.text = "Tap UNLOCK to try again."
        }
    }

    private fun authenticate(reason: String, onResult: (Boolean) -> Unit) {
        val manager = BiometricManager.from(this)
        if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            onResult(false)
            return
        }

        val executor: Executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                promptShowing = false
                onResult(true)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                promptShowing = false
                onResult(false)
            }

            override fun onAuthenticationFailed() {
                lockError.text = "Fingerprint not recognised."
            }
        })

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Jaipur Deployment")
            .setSubtitle(if (reason == "finance") "Unlock finances" else "Unlock the app")
            .setAllowedAuthenticators(authenticators)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            info.setNegativeButtonText("Cancel")
        }

        try {
            promptShowing = true
            prompt.authenticate(info.build())
        } catch (e: Exception) {
            promptShowing = false
            onResult(false)
        }
    }

    private fun notifyResult(ok: Boolean) {
        webView.evaluateJavascript(
            "window.JaipurNotifyResult&&window.JaipurNotifyResult($ok)", null
        )
    }

    private fun requestNotifications(action: PendingNotification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotification = action
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        Reminders.schedule(this)
        if (action == PendingNotification.TEST) {
            Reminders.notify(this, 990, "Reminders are live", "You will get exam, train and wedding alerts.")
        }
        notifyResult(true)
    }

    private fun haptic(kind: String) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (!vibrator.hasVibrator()) return
        val (duration, amplitude) = when (kind) {
            "medium" -> 28L to 120
            "heavy" -> 45L to 190
            else -> 14L to 55
        }
        vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
    }

    private fun toast(message: String) {
        runOnUiThread { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
    }

    inner class Bridge {
        @JavascriptInterface
        fun haptic(kind: String) = this@MainActivity.haptic(kind)

        @JavascriptInterface
        fun authenticate(reason: String) {
            runOnUiThread {
                this@MainActivity.authenticate(reason) { ok ->
                    webView.evaluateJavascript(
                        "window.JaipurAuthResult&&window.JaipurAuthResult('$reason',$ok)", null
                    )
                }
            }
        }

        @JavascriptInterface
        fun lock() {
            runOnUiThread { lockApp() }
        }

        @JavascriptInterface
        fun setBiometricEnabled(enabled: Boolean) {
            prefs.edit().putBoolean("biometric", enabled).apply()
        }

        @JavascriptInterface
        fun isNotificationsEnabled(): Boolean = prefs.getBoolean(Reminders.KEY_ENABLED, false)

        @JavascriptInterface
        fun scheduleReminders() {
            runOnUiThread { requestNotifications(PendingNotification.SCHEDULE) }
        }

        @JavascriptInterface
        fun testNotification() {
            runOnUiThread { requestNotifications(PendingNotification.TEST) }
        }

        @JavascriptInterface
        fun playVideo(index: Int) {
            if (index !in 0..4) return
            Thread {
                val file = videoFile(index)
                if (file.length() < 1024) {
                    toast("Downloading briefing ${index + 1}…")
                    try {
                        downloadVideo(index, file)
                    } catch (e: Exception) {
                        toast("Download failed: ${e.message}")
                        return@Thread
                    }
                }
                runOnUiThread {
                    startActivity(
                        Intent(this@MainActivity, VideoPlayerActivity::class.java)
                            .putExtra("path", file.absolutePath)
                            .putExtra("title", videoTitles[index])
                    )
                }
            }.start()
        }

        @JavascriptInterface
        fun downloadVideos() {
            Thread {
                var ready = 0
                for (index in 0..4) {
                    val file = videoFile(index)
                    if (file.length() < 1024) {
                        try {
                            downloadVideo(index, file)
                        } catch (e: Exception) {
                            toast("Briefing ${index + 1} failed: ${e.message}")
                            continue
                        }
                    }
                    ready++
                    progressNotification(ready, 5)
                }
                Reminders.notify(
                    this@MainActivity,
                    992,
                    "Briefings ready",
                    "$ready of 5 videos are stored on this phone."
                )
            }.start()
            toast("Downloading all briefings…")
        }

        @JavascriptInterface
        fun saveBackup(name: String, json: String) {
            Thread {
                val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                            put(MediaStore.Downloads.MIME_TYPE, "application/json")
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }
                        val uri = contentResolver.insert(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                        ) ?: throw IllegalStateException("No download target")
                        contentResolver.openOutputStream(uri)?.use {
                            it.write(json.toByteArray())
                        }
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        contentResolver.update(uri, values, null, null)
                        toast("Backup saved to Downloads/$safeName")
                    } else {
                        val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir
                        File(dir, safeName).writeText(json)
                        toast("Backup saved to ${dir.path}/$safeName")
                    }
                } catch (e: Exception) {
                    toast("Backup failed: ${e.message}")
                }
            }.start()
        }
    }

    private fun videoDir(): File {
        val dir = File(filesDir, "videos")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun videoFile(index: Int) = File(videoDir(), "edc-${index + 1}.mp4")

    private fun downloadVideo(index: Int, target: File) {
        val connection = URL("${SITE_URL}videos/edc-${index + 1}.mp4").openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 60000
        connection.setRequestProperty("User-Agent", "JaipurApp/2.0")
        val part = File(target.parentFile, target.name + ".part")
        try {
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(part).use { output -> input.copyTo(output) }
            }
            if (part.length() < 1024) throw IllegalStateException("empty file")
            if (!part.renameTo(target)) throw IllegalStateException("could not save file")
        } finally {
            connection.disconnect()
            if (part.exists()) part.delete()
        }
    }

    private fun progressNotification(done: Int, total: Int) {
        val notification = androidx.core.app.NotificationCompat.Builder(this, "jaipur-downloads")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Saving briefings")
            .setContentText("$done of $total stored on this phone")
            .setProgress(total, done, false)
            .setOngoing(done < total)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
            .build()
        androidx.core.app.NotificationManagerCompat.from(this).notify(993, notification)
    }

    companion object {
        private const val SITE_HOST = "tejasv2005.github.io"
        private const val SITE_URL = "https://tejasv2005.github.io/THE-MCLEOD-RUN/"
        private const val ASSET_VERSION = 3
    }
}
