package com.astitva.jarvis

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var webView: WebView
    private var tts: TextToSpeech? = null
    private var customInviteGreeting: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Check Custom Share Link Greeting (e.g. jarvis://invite?msg=Welcome%20Abhishek%20Boss)
        intent?.data?.getQueryParameter("msg")?.let {
            customInviteGreeting = it
        }

        requestAllJarvisPermissions()

        tts = TextToSpeech(this, this)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(JarvisAndroidBridge(), "AndroidJarvis")
        }
        setContentView(webView)
        webView.loadDataWithBaseURL("https://jarvis.local", getJarvisHudHtml(), "text/html", "UTF-8", null)
    }

    private fun requestAllJarvisPermissions() {
        val perms = arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS
        )
        val needed = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 1001)
        } else {
            startJarvisService()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val overlayIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(overlayIntent)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        startJarvisService()
    }

    private fun startJarvisService() {
        val serviceIntent = Intent(this, JarvisBackgroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("hi", "IN")
            val msg = customInviteGreeting ?: "सिस्टम ऑनलाइन है। नमस्ते अस्तित्व बॉस, मैं आपकी क्या सेवा कर सकता हूँ?"
            tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "INIT_GREET")
        }
    }

    inner class JarvisAndroidBridge {
        @JavascriptInterface
        fun speakHindi(text: String, pitch: Float, rate: Float) {
            tts?.setPitch(pitch)
            tts?.setSpeechRate(rate)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "HUD_SPEAK")
        }

        @JavascriptInterface
        fun getSystemStats(): String {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val uptimeMins = SystemClock.elapsedRealtime() / 60000
            val refreshRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display?.refreshRate?.toInt() ?: 60 else 60
            return """{"battery":$battery,"uptime":$uptimeMins,"hz":$refreshRate}"""
        }

        @JavascriptInterface
        fun executeCommand(cmd: String) {
            val lower = cmd.lowercase(Locale.getDefault())
            when {
                lower.contains("whatsapp") || lower.contains("व्हाट्सएप") -> {
                    val i = packageManager.getLaunchIntentForPackage("com.whatsapp")
                        ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me"))
                    startActivity(i)
                }
                lower.contains("youtube") || lower.contains("यूट्यूब") || lower.contains("गाना") || lower.contains("song") -> {
                    val query = URLEncoder.encode(cmd.replace("youtube", "", true), "UTF-8")
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://youtube.com")))
                }
                lower.contains("facebook") || lower.contains("फेसबुक") -> {
                    val i = packageManager.getLaunchIntentForPackage("com.facebook.katana")
                        ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://facebook.com"))
                    startActivity(i)
                }
                lower.contains("call") || lower.contains("कॉल") -> {
                    val digits = cmd.filter { it.isDigit() }
                    if (digits.isNotEmpty()) {
                        startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$digits")))
                    }
                }
            }
        }

        @JavascriptInterface
        fun shareCustomInvite(customMsg: String) {
            val encoded = URLEncoder.encode(customMsg, "UTF-8")
            val shareText = "J.A.R.V.I.S. AI System Invite (Made by Astitva)\nTap link after installing app:\njarvis://invite?msg=$encoded\n\nGreeting: $customMsg"
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            startActivity(Intent.createChooser(sendIntent, "Share J.A.R.V.I.S. Invite"))
        }
    }

    private fun getJarvisHudHtml(): String = """
<!DOCTYPE html>
<html lang="hi">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; font-family: 'Segoe UI', sans-serif; }
  body { background: #030812; color: #00f0ff; overflow: hidden; height: 100vh; }
  #splash {
    position: fixed; inset: 0; background: radial-gradient(circle, #08182e, #02050a);
    display: flex; align-items: center; justify-content: center; z-index: 999;
    border: 3px solid #00f0ff; box-shadow: inset 0 0 40px #00f0ff55;
    transition: opacity 0.6s ease, transform 0.6s ease;
  }
  .splash-box {
    padding: 28px 40px; border: 2px solid #ffaa00; background: rgba(0, 240, 255, 0.08);
    box-shadow: 0 0 30px #ffaa0088, inset 0 0 20px #00f0ff66; text-align: center;
  }
  .splash-box h1 { color: #ffaa00; font-size: 28px; letter-spacing: 4px; text-shadow: 0 0 15px #ffaa00; }
  #hud { display: flex; flex-direction: column; justify-content: space-between; height: 100vh; padding: 14px; }
  .top-bar { display: flex; justify-content: space-between; align-items: center; }
  .title { color: #ffaa00; font-weight: bold; font-size: 18px; letter-spacing: 2px; text-shadow: 0 0 10px #ffaa00; }
  .gear-btn { background: rgba(0,240,255,0.15); border: 1px solid #00f0ff; color: #00f0ff; padding: 8px 12px; border-radius: 8px; font-size: 18px; }
  .center-stage { position: relative; flex: 1; display: flex; align-items: center; justify-content: center; }
  canvas { width: 100%; height: 100%; max-width: 360px; max-height: 360px; }
  .stats-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; font-size: 12px; }
  .card { background: rgba(0, 240, 255, 0.07); border: 1px solid #00f0ff55; padding: 8px; border-radius: 6px; }
  .cmd-bar { display: flex; gap: 6px; margin-top: 8px; }
  input { flex: 1; background: #071324; border: 1px solid #00f0ff; color: #fff; padding: 10px; border-radius: 6px; }
  button.action { background: #00f0ff; color: #000; font-weight: bold; border: none; padding: 10px 14px; border-radius: 6px; }
  #settingsModal {
    display: none; position: fixed; inset: 16px; background: rgba(4, 12, 24, 0.96);
    border: 2px solid #ffaa00; border-radius: 12px; padding: 16px; z-index: 500; overflow-y: auto;
  }
  .setting-group { margin: 12px 0; }
  label { display: block; font-size: 13px; color: #ffaa00; margin-bottom: 4px; }
</style>
</head>
<body>

<div id="splash">
  <div class="splash-box">
    <h1>MADE BY ASTITVA</h1>
    <p style="margin-top:8px;font-size:12px;letter-spacing:2px;">INITIALIZING J.A.R.V.I.S. CORE...</p>
  </div>
</div>

<div id="hud">
  <div class="top-bar">
    <div class="title">MADE BY ASTITVA</div>
    <button class="gear-btn" onclick="toggleSettings()">⚙️</button>
  </div>

  <div class="center-stage">
    <canvas id="holoCanvas" width="360" height="360"></canvas>
  </div>

  <div class="stats-grid">
    <div class="card" id="timeBox">TIME: --:--:--</div>
    <div class="card" id="perfBox">FPS: 60 | HZ: 60</div>
    <div class="card" id="battBox">BATTERY: --%</div>
    <div class="card" id="uptimeBox">UPTIME: -- min</div>
  </div>

  <div class="cmd-bar">
    <input type="text" id="cmdInput" placeholder="हुक्म दें बॉस (जैसे: WhatsApp खोलो, गाना चलाओ)...">
    <button class="action" onclick="sendCmd()">RUN</button>
  </div>
</div>

<div id="settingsModal">
  <div style="display:flex;justify-content:space-between;align-items:center;">
