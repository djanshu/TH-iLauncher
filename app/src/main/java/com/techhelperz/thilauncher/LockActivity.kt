package com.techhelperz.thilauncher

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.TranslateAnimation
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * Full iOS-style lockscreen. This is a look-and-feel lock: it works best when
 * the Android screen lock is set to None/Swipe (see Settings guidance). If an
 * Android PIN/fingerprint is still set, Android's own unlock appears too.
 */
class LockActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout
    private lateinit var dateText: TextView
    private lateinit var timeText: TextView
    private lateinit var notifList: LinearLayout
    private lateinit var passcodeOverlay: FrameLayout
    private lateinit var dotsRow: LinearLayout
    private var entered = ""
    private var torchOn = false
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 10_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        )
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        try {
            getSystemService(NotificationManager::class.java)?.cancel(2)
        } catch (e: Exception) { }

        val root = FrameLayout(this)
        root.background = wallpaperDrawable(this)
        val dim = View(this)
        dim.setBackgroundColor(Color.argb(45, 0, 0, 0))
        root.addView(dim, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(this, 24), dp(this, 84), dp(this, 24), dp(this, 18))

        dateText = TextView(this)
        dateText.setTextColor(Color.WHITE)
        dateText.textSize = 20f
        dateText.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        dateText.gravity = Gravity.CENTER
        dateText.setShadowLayer(6f, 0f, 1f, Color.argb(120, 0, 0, 0))
        content.addView(dateText)

        timeText = TextView(this)
        timeText.setTextColor(Color.WHITE)
        timeText.textSize = 86f
        timeText.typeface = Typeface.create("sans-serif-light", Typeface.BOLD)
        timeText.gravity = Gravity.CENTER
        timeText.setShadowLayer(8f, 0f, 2f, Color.argb(120, 0, 0, 0))
        content.addView(timeText)

        val scroll = ScrollView(this)
        notifList = LinearLayout(this)
        notifList.orientation = LinearLayout.VERTICAL
        scroll.addView(notifList)
        val scrollLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        scrollLp.topMargin = dp(this, 26)
        content.addView(scroll, scrollLp)

        // Flashlight / Emergency / Camera
        val bottomRow = LinearLayout(this)
        bottomRow.orientation = LinearLayout.HORIZONTAL
        bottomRow.gravity = Gravity.CENTER_VERTICAL
        val flashBtn = roundButton("🔦")
        flashBtn.setOnClickListener { toggleTorch(flashBtn) }
        bottomRow.addView(flashBtn, LinearLayout.LayoutParams(dp(this, 52), dp(this, 52)))

        val emergency = TextView(this)
        emergency.text = "Emergency"
        emergency.setTextColor(Color.WHITE)
        emergency.textSize = 15f
        emergency.gravity = Gravity.CENTER
        emergency.setShadowLayer(5f, 0f, 1f, Color.argb(140, 0, 0, 0))
        emergency.isClickable = true
        emergency.setOnClickListener {
            try {
                val i = Intent(Intent.ACTION_DIAL)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(i)
            } catch (e: Exception) { }
        }
        bottomRow.addView(emergency, LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val cameraBtn = roundButton("📷")
        cameraBtn.setOnClickListener {
            try {
                startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
            } catch (e: Exception) {
                Toast.makeText(this, "No camera app found", Toast.LENGTH_SHORT).show()
            }
        }
        bottomRow.addView(cameraBtn, LinearLayout.LayoutParams(dp(this, 52), dp(this, 52)))
        content.addView(bottomRow)

        // Home bar
        val barWrap = LinearLayout(this)
        barWrap.gravity = Gravity.CENTER
        val bar = View(this)
        bar.background = roundedBg(Color.WHITE, dpF(this, 3f))
        val barLp = LinearLayout.LayoutParams(dp(this, 140), dp(this, 5))
        barLp.topMargin = dp(this, 18)
        barWrap.addView(bar, barLp)
        content.addView(barWrap)
        barWrap.isClickable = true
        barWrap.setOnClickListener { unlockAttempt() }

        root.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        buildPasscodeOverlay(root)
        setContentView(root)
        updateClock()
        fillNotifications()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 10_000)
        fillNotifications()
        BadgeStore.onChange = { runOnUiThread { fillNotifications() } }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun roundButton(glyph: String): TextView {
        val b = TextView(this)
        b.text = glyph
        b.textSize = 22f
        b.gravity = Gravity.CENTER
        b.background = roundedBg(Color.argb(110, 30, 30, 40), dpF(this, 26f))
        b.isClickable = true
        return b
    }

    private fun updateClock() {
        val now = Calendar.getInstance().time
        dateText.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
        timeText.text = SimpleDateFormat("h:mm", Locale.getDefault()).format(now)
    }

    private fun fillNotifications() {
        if (!::notifList.isInitialized) return
        notifList.removeAllViews()
        for (n in BadgeStore.notifs.take(6)) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.background = roundedBg(Color.argb(205, 245, 245, 250), dpF(this, 22f))
            card.setPadding(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 12))
            val appLine = TextView(this)
            appLine.text = n.appLabel.uppercase()
            appLine.textSize = 11f
            appLine.setTextColor(Color.rgb(110, 110, 120))
            appLine.typeface = Typeface.DEFAULT_BOLD
            card.addView(appLine)
            if (n.title.isNotEmpty()) {
                val t = TextView(this)
                t.text = n.title
                t.textSize = 15.5f
                t.typeface = Typeface.DEFAULT_BOLD
                t.setTextColor(Color.BLACK)
                t.maxLines = 1
                card.addView(t)
            }
            if (n.text.isNotEmpty()) {
                val body = TextView(this)
                body.text = n.text
                body.textSize = 14.5f
                body.setTextColor(Color.rgb(40, 40, 45))
                body.maxLines = 2
                card.addView(body)
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(this, 10)
            notifList.addView(card, lp)
        }
    }

    // ---------- swipe up ----------

    private var downY = 0f
    private var downX = 0f

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (passcodeOverlay.visibility == View.VISIBLE) {
            return super.dispatchTouchEvent(ev)
        }
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.y
                downX = ev.x
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.y - downY
                if (dy < 0 && abs(ev.x - downX) < dp(this, 90)) {
                    content.translationY = dy.coerceAtLeast(-dpF(this, 220f))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dy = ev.y - downY
                if (dy < -dp(this, 130)) {
                    content.animate().translationY(0f).setDuration(150).start()
                    unlockAttempt()
                    return true
                }
                content.animate().translationY(0f).setDuration(200).start()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun unlockAttempt() {
        if (Prefs.hasPasscode(this)) {
            entered = ""
            updateDots()
            passcodeOverlay.visibility = View.VISIBLE
        } else {
            finishUnlock()
        }
    }

    private fun finishUnlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) {
            // Android secure lock is still on: let Android prompt, then finish.
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    Prefs.setBool(this@LockActivity, Prefs.KEY_LOCKED, false)
                    finish()
                }
                override fun onDismissError() {
                    Toast.makeText(this@LockActivity,
                        "Unlock Android lock first, or set it to None for full iOS mode",
                        Toast.LENGTH_LONG).show()
                }
            })
        } else {
            Prefs.setBool(this, Prefs.KEY_LOCKED, false)
            finish()
        }
    }

    // ---------- passcode pad ----------

    private fun buildPasscodeOverlay(root: FrameLayout) {
        passcodeOverlay = FrameLayout(this)
        passcodeOverlay.setBackgroundColor(Color.argb(150, 15, 15, 25))
        passcodeOverlay.visibility = View.GONE

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(dp(this, 40), dp(this, 110), dp(this, 40), dp(this, 30))

        val title = TextView(this)
        title.text = "Enter Passcode"
        title.setTextColor(Color.WHITE)
        title.textSize = 20f
        title.gravity = Gravity.CENTER
        col.addView(title)

        dotsRow = LinearLayout(this)
        dotsRow.orientation = LinearLayout.HORIZONTAL
        dotsRow.gravity = Gravity.CENTER
        val dotsLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dotsLp.topMargin = dp(this, 22)
        dotsLp.bottomMargin = dp(this, 36)
        col.addView(dotsRow, dotsLp)

        val keys = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("", "0", "⌫")
        )
        for (rowKeys in keys) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER
            for (key in rowKeys) {
                if (key.isEmpty()) {
                    row.addView(View(this), keyLp())
                } else {
                    val btn = TextView(this)
                    btn.text = key
                    btn.setTextColor(Color.WHITE)
                    btn.textSize = 30f
                    btn.gravity = Gravity.CENTER
                    if (key != "⌫") {
                        btn.background = roundedBg(
                            Color.argb(70, 255, 255, 255), dpF(this, 38f))
                    }
                    btn.isClickable = true
                    btn.setOnClickListener { onKey(key) }
                    row.addView(btn, keyLp())
                }
            }
            col.addView(row)
        }

        val cancel = TextView(this)
        cancel.text = "Cancel"
        cancel.setTextColor(Color.WHITE)
        cancel.textSize = 17f
        cancel.gravity = Gravity.CENTER
        val cancelLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        cancelLp.topMargin = dp(this, 34)
        col.addView(cancel, cancelLp)
        cancel.isClickable = true
        cancel.setOnClickListener {
            entered = ""
            passcodeOverlay.visibility = View.GONE
        }

        passcodeOverlay.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(passcodeOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        updateDots()
    }

    private fun keyLp(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(dp(this, 76), dp(this, 76))
        lp.leftMargin = dp(this, 14)
        lp.rightMargin = dp(this, 14)
        lp.bottomMargin = dp(this, 18)
        return lp
    }

    private fun updateDots() {
        if (!::dotsRow.isInitialized) return
        dotsRow.removeAllViews()
        val total = maxOf(Prefs.passcodeLength(this), entered.length)
        for (i in 0 until total) {
            val dot = View(this)
            val filled = i < entered.length
            dot.background = roundedBg(
                if (filled) Color.WHITE else Color.argb(90, 255, 255, 255),
                dpF(this, 6f))
            val lp = LinearLayout.LayoutParams(dp(this, 12), dp(this, 12))
            lp.leftMargin = dp(this, 10)
            lp.rightMargin = dp(this, 10)
            dotsRow.addView(dot, lp)
        }
    }

    private fun onKey(key: String) {
        if (key == "⌫") {
            if (entered.isNotEmpty()) entered = entered.dropLast(1)
            updateDots()
            return
        }
        if (entered.length >= 6) return
        entered += key
        updateDots()
        if (entered.length >= Prefs.passcodeLength(this)) {
            if (Prefs.verifyPasscode(this, entered)) {
                passcodeOverlay.visibility = View.GONE
                entered = ""
                finishUnlock()
            } else {
                wrongCode()
            }
        }
    }

    private fun wrongCode() {
        val shake = TranslateAnimation(-24f, 24f, 0f, 0f)
        shake.duration = 55
        shake.repeatMode = TranslateAnimation.REVERSE
        shake.repeatCount = 5
        dotsRow.startAnimation(shake)
        try {
            val vibrator = getSystemService(Vibrator::class.java)
            vibrator?.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) { }
        entered = ""
        handler.postDelayed({ updateDots() }, 350)
    }

    // ---------- torch ----------

    private fun toggleTorch(button: TextView) {
        try {
            val cm = getSystemService(CameraManager::class.java) ?: return
            var torchId: String? = null
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                if (chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                    torchId = id
                    break
                }
            }
            if (torchId == null) {
                Toast.makeText(this, "No flashlight on this phone", Toast.LENGTH_SHORT).show()
                return
            }
            torchOn = !torchOn
            cm.setTorchMode(torchId, torchOn)
            button.background = roundedBg(
                if (torchOn) Color.WHITE else Color.argb(110, 30, 30, 40),
                dpF(this, 26f))
        } catch (e: Exception) {
            Toast.makeText(this, "Flashlight unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (passcodeOverlay.visibility == View.VISIBLE) {
            entered = ""
            passcodeOverlay.visibility = View.GONE
        }
        // Otherwise stay locked.
    }
}
