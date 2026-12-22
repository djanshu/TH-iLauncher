package com.techhelperz.thilauncher

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationManager
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.FileOutputStream

class SettingsActivity : AppCompatActivity() {

    private var page: String = "main"
    private var searchQuery: String = ""
    private val searchable = ArrayList<Pair<View, String>>()
    private val searchableCards = ArrayList<Pair<View, List<View>>>()
    private var profileCard: View? = null

    private val dark: Boolean get() = Prefs.bool(this, Prefs.KEY_DARK, false)
    private val bgColor: Int get() = if (dark) Color.BLACK else Color.rgb(242, 242, 247)
    private val cardColor: Int get() = if (dark) Color.rgb(28, 28, 30) else Color.WHITE
    private val textColor: Int get() = if (dark) Color.WHITE else Color.BLACK
    private val subColor: Int get() = Color.rgb(142, 142, 147)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = intent.getStringExtra("page") ?: "main"
    }

    override fun onResume() {
        super.onResume()
        buildUi()
    }

    private fun buildUi() {
        searchable.clear()
        searchableCards.clear()
        profileCard = null
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(bgColor)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(this, 16), dp(this, 54), dp(this, 16), dp(this, 40))
        scroll.addView(col)

        if (page != "main") {
            val back = TextView(this)
            back.text = "‹ Settings"
            back.setTextColor(Color.rgb(0, 122, 255))
            back.textSize = 17f
            back.setOnClickListener { finish() }
            col.addView(back)
        }

        val title = TextView(this)
        title.text = when (page) {
            "general" -> "General"
            "about" -> "About"
            "launcher" -> "TH iLauncher"
            "lockscreen" -> "Lockscreen"
            "wallpaper" -> "Wallpaper"
            else -> "Settings"
        }
        title.textSize = 34f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setTextColor(textColor)
        val titleLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        titleLp.topMargin = dp(this, 6)
        titleLp.bottomMargin = dp(this, 12)
        col.addView(title, titleLp)

        when (page) {
            "general" -> buildGeneral(col)
            "about" -> buildAbout(col)
            "launcher" -> buildLauncherSettings(col)
            "lockscreen" -> buildLockscreenSettings(col)
            "wallpaper" -> buildWallpaper(col)
            else -> buildMain(col)
        }
        setContentView(scroll)
    }

    // ---------- main page ----------

    private fun buildMain(col: LinearLayout) {
        val search = EditText(this)
        search.hint = "⌕  Search"
        search.setText(searchQuery)
        search.setTextColor(textColor)
        search.setHintTextColor(subColor)
        search.background = roundedBg(
            if (dark) Color.rgb(44, 44, 46) else Color.rgb(227, 227, 232), dpF(this, 10f))
        search.setPadding(dp(this, 12), dp(this, 8), dp(this, 12), dp(this, 8))
        search.isSingleLine = true
        col.addView(search, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                searchQuery = s?.toString() ?: ""
                applySearchFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Profile header, Apple-ID style
        val profile = LinearLayout(this)
        profile.orientation = LinearLayout.HORIZONTAL
        profile.gravity = Gravity.CENTER_VERTICAL
        profile.background = roundedBg(cardColor, dpF(this, 12f))
        profile.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12))
        val avatar = TextView(this)
        avatar.text = "T"
        avatar.setTextColor(Color.WHITE)
        avatar.textSize = 26f
        avatar.typeface = Typeface.DEFAULT_BOLD
        avatar.gravity = Gravity.CENTER
        avatar.background = roundedBg(Color.rgb(90, 200, 250), dpF(this, 30f))
        profile.addView(avatar, LinearLayout.LayoutParams(dp(this, 60), dp(this, 60)))
        val nameCol = LinearLayout(this)
        nameCol.orientation = LinearLayout.VERTICAL
        val name = TextView(this)
        name.text = "Techhelperz"
        name.textSize = 20f
        name.setTextColor(textColor)
        nameCol.addView(name)
        val sub = TextView(this)
        sub.text = "TH iLauncher Account, Media & Purchases"
        sub.textSize = 12.5f
        sub.setTextColor(subColor)
        nameCol.addView(sub)
        val nameLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        nameLp.leftMargin = dp(this, 14)
        profile.addView(nameCol, nameLp)
        profile.addView(chevron())
        profile.isClickable = true
        profile.setOnClickListener { openPage("about") }
        val profileLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        profileLp.topMargin = dp(this, 18)
        col.addView(profile, profileLp)
        profileCard = profile

        // Connectivity
        val wifiOn = wifiEnabled()
        val btOn = bluetoothEnabled()
        val airplaneOn = airplaneEnabled()
        addGroup(col, listOf(
            row(Color.rgb(255, 149, 0), "✈", "Airplane Mode",
                toggle = airplaneOn, toggleAutoFlip = false,
                onToggle = { openSystem(Settings.ACTION_AIRPLANE_MODE_SETTINGS) },
                onClick = { openSystem(Settings.ACTION_AIRPLANE_MODE_SETTINGS) }),
            row(Color.rgb(0, 122, 255), "≋", "Wi-Fi",
                value = if (wifiOn) "On" else "Off",
                toggle = wifiOn, toggleAutoFlip = false,
                onToggle = { openWifiPanel() },
                onClick = { openSystem(Settings.ACTION_WIFI_SETTINGS) }),
            row(Color.rgb(0, 122, 255), "ᛒ", "Bluetooth",
                value = if (btOn) "On" else "Off",
                toggle = btOn, toggleAutoFlip = false,
                onToggle = { toggleBluetooth(btOn) },
                onClick = { openSystem(Settings.ACTION_BLUETOOTH_SETTINGS) }),
            row(Color.rgb(52, 199, 89), "⇅", "Mobile Data",
                onClick = { openSystem(Settings.ACTION_DATA_ROAMING_SETTINGS) })
        ))

        // Notifications / sound / focus
        addGroup(col, listOf(
            row(Color.rgb(255, 59, 48), "🔔", "Notifications",
                onClick = { openSystem(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }),
            row(Color.rgb(255, 45, 85), "🔊", "Sounds & Haptics",
                onClick = { openSystem(Settings.ACTION_SOUND_SETTINGS) }),
            row(Color.rgb(88, 86, 214), "🌙", "Focus",
                value = "Do Not Disturb",
                onClick = { openSystem(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) }),
            row(Color.rgb(88, 86, 214), "⏳", "Screen Time",
                onClick = { openSystem(Settings.ACTION_USAGE_ACCESS_SETTINGS) })
        ))

        // General etc.
        addGroup(col, listOf(
            row(Color.rgb(142, 142, 147), "⚙", "General",
                onClick = { openPage("general") }),
            row(Color.rgb(0, 122, 255), "♿", "Accessibility",
                onClick = { openSystem(Settings.ACTION_ACCESSIBILITY_SETTINGS) }),
            row(Color.rgb(90, 200, 250), "🖼", "Wallpaper",
                onClick = { openPage("wallpaper") }),
            row(Color.rgb(0, 122, 255), "☀", "Display & Brightness",
                onClick = { openSystem(Settings.ACTION_DISPLAY_SETTINGS) })
        ))

        addGroup(col, listOf(
            row(Color.rgb(52, 199, 89), "🔋", "Battery",
                onClick = { openSystem(Settings.ACTION_BATTERY_SAVER_SETTINGS) }),
            row(Color.rgb(0, 122, 255), "✋", "Privacy & Security",
                onClick = { openSystem("android.settings.PRIVACY_SETTINGS") }),
            row(Color.rgb(142, 142, 147), "▦", "Apps",
                onClick = { openSystem(Settings.ACTION_APPLICATION_SETTINGS) })
        ))

        // Launcher's own settings
        addGroup(col, listOf(
            row(Color.rgb(10, 132, 255), "T", "TH iLauncher",
                value = "Home, Icons, Badges",
                onClick = { openPage("launcher") }),
            row(Color.rgb(28, 28, 30), "🔒", "Lockscreen",
                value = if (Prefs.bool(this, Prefs.KEY_LOCK_ENABLED, false)) "On" else "Off",
                onClick = { openPage("lockscreen") }),
            row(Color.rgb(142, 142, 147), "ℹ", "About",
                onClick = { openPage("about") })
        ))

        applySearchFilter()
    }

    private fun applySearchFilter() {
        val q = searchQuery.trim().lowercase()
        profileCard?.visibility = if (q.isEmpty()) View.VISIBLE else View.GONE
        for ((view, title) in searchable) {
            view.visibility =
                if (q.isEmpty() || title.lowercase().contains(q)) View.VISIBLE else View.GONE
        }
        for ((card, rows) in searchableCards) {
            card.visibility =
                if (rows.any { it.visibility == View.VISIBLE }) View.VISIBLE else View.GONE
        }
    }

    // ---------- sub pages ----------

    private fun buildGeneral(col: LinearLayout) {
        addGroup(col, listOf(
            row(Color.rgb(142, 142, 147), "ℹ", "About", onClick = { openPage("about") }),
            row(Color.rgb(142, 142, 147), "⚙", "Software Update",
                onClick = { openSystem("android.settings.SYSTEM_UPDATE_SETTINGS") }),
            row(Color.rgb(142, 142, 147), "▦", "Storage",
                onClick = { openSystem(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) })
        ))
        addGroup(col, listOf(
            row(Color.rgb(142, 142, 147), "🕐", "Date & Time",
                onClick = { openSystem(Settings.ACTION_DATE_SETTINGS) }),
            row(Color.rgb(142, 142, 147), "🌐", "Language & Region",
                onClick = { openSystem(Settings.ACTION_LOCALE_SETTINGS) }),
            row(Color.rgb(142, 142, 147), "⌨", "Keyboard",
                onClick = { openSystem(Settings.ACTION_INPUT_METHOD_SETTINGS) })
        ))
        addGroup(col, listOf(
            row(Color.rgb(0, 122, 255), "⚙", "All Android Settings",
                onClick = { openSystem(Settings.ACTION_SETTINGS) })
        ))
        addNote(col, "Some rows open the matching Android system page — " +
            "Android does not allow a launcher to change the inside of system Settings.")
    }

    private fun buildAbout(col: LinearLayout) {
        addGroup(col, listOf(
            row(Color.rgb(10, 132, 255), "T", "Name", value = "TH iLauncher"),
            row(Color.rgb(142, 142, 147), "ℹ", "Version", value = "1.0.0"),
            row(Color.rgb(142, 142, 147), "📱", "Device", value = Build.MODEL ?: "Android"),
            row(Color.rgb(142, 142, 147), "🤖", "Android", value = Build.VERSION.RELEASE ?: ""),
            row(Color.rgb(90, 200, 250), "T", "Made by", value = "Techhelperz")
        ))
        addNote(col, "TH iLauncher is an iOS 17-style home screen for Android. " +
            "Icons are drawn in-app; no Apple artwork is used.")
    }

    private fun buildLauncherSettings(col: LinearLayout) {
        addGroup(col, listOf(
            row(Color.rgb(0, 122, 255), "⌂", "Default Home App",
                value = if (isDefaultLauncher()) "TH iLauncher" else "Not set",
                onClick = { requestDefaultLauncher() }),
            row(Color.rgb(255, 59, 48), "🔔", "Notification Access (Badges)",
                value = if (notificationAccessGranted()) "On" else "Off",
                onClick = { openSystem(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) })
        ))
        addGroup(col, listOf(
            row(Color.rgb(52, 199, 89), "①", "Notification Badges",
                toggle = Prefs.bool(this, Prefs.KEY_BADGES, true),
                onToggle = { Prefs.setBool(this, Prefs.KEY_BADGES, it) }),
            row(Color.rgb(88, 86, 214), "Aa", "Icon Labels",
                toggle = Prefs.bool(this, Prefs.KEY_LABELS, true),
                onToggle = { Prefs.setBool(this, Prefs.KEY_LABELS, it) }),
            row(Color.rgb(28, 28, 30), "🌙", "Dark Mode",
                toggle = dark,
                onToggle = {
                    Prefs.setBool(this, Prefs.KEY_DARK, it)
                    buildUi()
                })
        ))
        addGroup(col, listOf(
            row(Color.rgb(90, 200, 250), "🖼", "Wallpaper", onClick = { openPage("wallpaper") }),
            row(Color.rgb(28, 28, 30), "🔒", "Lockscreen", onClick = { openPage("lockscreen") })
        ))
        addGroup(col, listOf(
            row(Color.rgb(255, 149, 0), "↺", "Restore Hidden Apps",
                onClick = {
                    Prefs.setHidden(this, emptySet())
                    Toast.makeText(this, "Hidden apps restored to Home",
                        Toast.LENGTH_SHORT).show()
                }),
            row(Color.rgb(255, 59, 48), "✕", "Delete All Folders",
                onClick = {
                    AlertDialog.Builder(this)
                        .setTitle("Delete all folders?")
                        .setMessage("Apps inside folders will return to the Home screen.")
                        .setPositiveButton("Delete") { _, _ ->
                            Prefs.setFolders(this, emptyList())
                            Toast.makeText(this, "Folders deleted", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                })
        ))
    }

    private fun buildLockscreenSettings(col: LinearLayout) {
        val enabled = Prefs.bool(this, Prefs.KEY_LOCK_ENABLED, false)
        addGroup(col, listOf(
            row(Color.rgb(28, 28, 30), "🔒", "iOS Lockscreen",
                toggle = enabled,
                onToggle = { setLockscreenEnabled(it) }),
            row(Color.rgb(142, 142, 147), "①", "Passcode",
                value = if (Prefs.hasPasscode(this)) "On" else "Off",
                onClick = { passcodeDialog() }),
            row(Color.rgb(0, 122, 255), "▶", "Lock Now (Test)",
                onClick = {
                    if (!Prefs.bool(this, Prefs.KEY_LOCK_ENABLED, false)) {
                        Toast.makeText(this, "Turn on iOS Lockscreen first",
                            Toast.LENGTH_SHORT).show()
                    } else {
                        Prefs.setBool(this, Prefs.KEY_LOCKED, true)
                        startActivity(Intent(this, LockActivity::class.java))
                    }
                })
        ))
        if (Build.VERSION.SDK_INT >= 34) {
            val nm = getSystemService(NotificationManager::class.java)
            val canFull = nm?.canUseFullScreenIntent() ?: true
            addGroup(col, listOf(
                row(Color.rgb(255, 149, 0), "⛶", "Full-Screen Alerts",
                    value = if (canFull) "Allowed" else "Not allowed",
                    onClick = {
                        try {
                            val i = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                Uri.parse("package:$packageName"))
                            startActivity(i)
                        } catch (e: Exception) { }
                    })
            ))
        }
        addNote(col,
            "FULL iOS MODE SETUP\n\n" +
            "1. Turn on iOS Lockscreen above and set a passcode.\n" +
            "2. In Android Settings > Security, set Screen lock to None or Swipe. " +
            "If you keep an Android PIN/fingerprint, you will unlock twice.\n" +
            "3. Allow Notification Access (TH iLauncher > Notification Access) " +
            "to see notifications on the lockscreen.\n\n" +
            "⚠ SECURITY WARNING: with Android lock set to None, this lockscreen " +
            "is a look-and-feel lock, not Android's secure lock. Fingerprint " +
            "unlock will not work on it, and some banking apps may warn that " +
            "the phone has no secure lock. Anyone with the phone could try to " +
            "bypass it (for example via Recents or Safe Mode).\n\n" +
            "TO TURN IT OFF / RECOVER: open Settings here and turn off " +
            "iOS Lockscreen, or clear TH iLauncher app data in Android " +
            "Settings > Apps. Emergency calling stays available from the " +
            "lockscreen's Emergency button.")
    }

    private fun buildWallpaper(col: LinearLayout) {
        addGroup(col, listOf(
            row(Color.rgb(90, 200, 250), "🖼", "Choose Photo…",
                onClick = { pickWallpaperPhoto() })
        ))
        val label = TextView(this)
        label.text = "iOS-STYLE GRADIENTS"
        label.textSize = 13f
        label.setTextColor(subColor)
        val labelLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        labelLp.topMargin = dp(this, 22)
        labelLp.bottomMargin = dp(this, 8)
        labelLp.leftMargin = dp(this, 14)
        col.addView(label, labelLp)

        val gradients = listOf(
            intArrayOf(Color.rgb(48, 32, 110), Color.rgb(10, 90, 200), Color.rgb(200, 60, 140)),
            intArrayOf(Color.rgb(10, 40, 90), Color.rgb(0, 150, 200), Color.rgb(90, 220, 200)),
            intArrayOf(Color.rgb(90, 20, 60), Color.rgb(220, 70, 90), Color.rgb(255, 170, 80)),
            intArrayOf(Color.rgb(8, 8, 20), Color.rgb(40, 40, 90), Color.rgb(90, 60, 180))
        )
        val rowView = LinearLayout(this)
        rowView.orientation = LinearLayout.HORIZONTAL
        for ((idx, colors) in gradients.withIndex()) {
            val swatch = View(this)
            val g = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, colors)
            g.cornerRadius = dpF(this, 16f)
            swatch.background = g
            val lp = LinearLayout.LayoutParams(0, dp(this, 150), 1f)
            if (idx > 0) lp.leftMargin = dp(this, 12)
            rowView.addView(swatch, lp)
            swatch.isClickable = true
            swatch.setOnClickListener {
                val bmp = gradientWallpaperBitmap(1080, 1920, colors)
                applyWallpaper(bmp)
            }
        }
        col.addView(rowView)
        addNote(col, "Wallpaper applies to the Home screen and the iOS lockscreen, " +
            "and is also set as the Android system wallpaper.")
    }

    // ---------- row/group builders ----------

    private fun chevron(): TextView {
        val c = TextView(this)
        c.text = "›"
        c.textSize = 20f
        c.setTextColor(Color.rgb(199, 199, 204))
        return c
    }

    private fun row(
        iconColor: Int,
        glyph: String,
        title: String,
        value: String? = null,
        toggle: Boolean? = null,
        toggleAutoFlip: Boolean = true,
        onToggle: ((Boolean) -> Unit)? = null,
        onClick: (() -> Unit)? = null
    ): View {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(this, 14), dp(this, 9), dp(this, 14), dp(this, 9))

        val icon = TextView(this)
        icon.text = glyph
        icon.setTextColor(Color.WHITE)
        icon.textSize = 15f
        icon.typeface = Typeface.DEFAULT_BOLD
        icon.gravity = Gravity.CENTER
        icon.background = roundedBg(iconColor, dpF(this, 7f))
        r.addView(icon, LinearLayout.LayoutParams(dp(this, 29), dp(this, 29)))

        val titleView = TextView(this)
        titleView.text = title
        titleView.textSize = 16.5f
        titleView.setTextColor(textColor)
        val titleLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        titleLp.leftMargin = dp(this, 13)
        r.addView(titleView, titleLp)

        if (toggle != null) {
            if (value != null) {
                val v = TextView(this)
                v.text = value
                v.textSize = 16f
                v.setTextColor(subColor)
                val vLp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                vLp.rightMargin = dp(this, 10)
                r.addView(v, vLp)
            }
            val t = ToggleView(this)
            t.checked = toggle
            t.autoFlip = toggleAutoFlip
            t.onToggle = { onToggle?.invoke(it) }
            r.addView(t)
        } else {
            if (value != null) {
                val v = TextView(this)
                v.text = value
                v.textSize = 16f
                v.setTextColor(subColor)
                r.addView(v)
            }
            if (onClick != null) {
                val c = chevron()
                val cLp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                cLp.leftMargin = dp(this, 6)
                r.addView(c, cLp)
            }
        }
        if (onClick != null) {
            r.isClickable = true
            r.setOnClickListener { onClick() }
        }
        searchable.add(Pair(r, title))
        return r
    }

    private fun addGroup(col: LinearLayout, rows: List<View>) {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = roundedBg(cardColor, dpF(this, 12f))
        for ((idx, r) in rows.withIndex()) {
            card.addView(r, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            if (idx < rows.size - 1) {
                val sep = View(this)
                sep.setBackgroundColor(if (dark) Color.rgb(56, 56, 58) else Color.rgb(229, 229, 234))
                val sepLp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(this, 1).coerceAtLeast(1))
                sepLp.leftMargin = dp(this, 56)
                card.addView(sep, sepLp)
            }
        }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(this, 22)
        col.addView(card, lp)
        searchableCards.add(Pair(card, rows))
    }

    private fun addNote(col: LinearLayout, text: String) {
        val note = TextView(this)
        note.text = text
        note.textSize = 13f
        note.setTextColor(subColor)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(this, 18)
        lp.leftMargin = dp(this, 14)
        lp.rightMargin = dp(this, 14)
        col.addView(note, lp)
    }

    // ---------- actions ----------

    private fun openPage(p: String) {
        val i = Intent(this, SettingsActivity::class.java)
        i.putExtra("page", p)
        startActivity(i)
    }

    private fun openSystem(action: String) {
        try {
            startActivity(Intent(action))
        } catch (e: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e2: Exception) { }
        }
    }

    private fun openWifiPanel() {
        try {
            startActivity(Intent(Settings.Panel.ACTION_WIFI))
        } catch (e: Exception) {
            openSystem(Settings.ACTION_WIFI_SETTINGS)
        }
    }

    private fun wifiEnabled(): Boolean {
        return try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wm.isWifiEnabled
        } catch (e: Exception) { false }
    }

    private fun bluetoothEnabled(): Boolean {
        return try {
            @Suppress("DEPRECATION")
            BluetoothAdapter.getDefaultAdapter()?.isEnabled ?: false
        } catch (e: Exception) { false }
    }

    private fun toggleBluetooth(currentlyOn: Boolean) {
        try {
            if (!currentlyOn) {
                startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } else {
                openSystem(Settings.ACTION_BLUETOOTH_SETTINGS)
            }
        } catch (e: Exception) {
            openSystem(Settings.ACTION_BLUETOOTH_SETTINGS)
        }
    }

    private fun airplaneEnabled(): Boolean {
        return try {
            Settings.Global.getInt(contentResolver,
                Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        } catch (e: Exception) { false }
    }

    private fun notificationAccessGranted(): Boolean {
        return try {
            val enabled = Settings.Secure.getString(contentResolver,
                "enabled_notification_listeners") ?: ""
            enabled.contains(packageName)
        } catch (e: Exception) { false }
    }

    private fun isDefaultLauncher(): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN)
            intent.addCategory(Intent.CATEGORY_HOME)
            packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName == packageName
        } catch (e: Exception) { false }
    }

    private fun requestDefaultLauncher() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) &&
                    !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    @Suppress("DEPRECATION")
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 42)
                    return
                }
            }
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (e: Exception) {
            openSystem(Settings.ACTION_SETTINGS)
        }
    }

    private fun setLockscreenEnabled(on: Boolean) {
        Prefs.setBool(this, Prefs.KEY_LOCK_ENABLED, on)
        if (on) {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
            }
            LockService.start(this)
            AlertDialog.Builder(this)
                .setTitle("Full iOS Lockscreen")
                .setMessage("For the full iPhone feel, set Android Screen lock to " +
                    "None or Swipe (Android Settings > Security). Keeping an Android " +
                    "PIN means unlocking twice.\n\nSecurity is lower in full mode — " +
                    "see the warning on this page.")
                .setPositiveButton("OK", null)
                .setNeutralButton("Open Security Settings") { _, _ ->
                    openSystem(Settings.ACTION_SECURITY_SETTINGS)
                }
                .show()
        } else {
            Prefs.setBool(this, Prefs.KEY_LOCKED, false)
            LockService.stop(this)
        }
    }

    private fun passcodeDialog() {
        val options = if (Prefs.hasPasscode(this)) {
            arrayOf("Change Passcode", "Turn Passcode Off")
        } else {
            arrayOf("Turn Passcode On")
        }
        AlertDialog.Builder(this)
            .setTitle("Passcode")
            .setItems(options) { _, which ->
                if (options[which] == "Turn Passcode Off") {
                    Prefs.setPasscode(this, null)
                    Toast.makeText(this, "Passcode off — swipe up to unlock",
                        Toast.LENGTH_SHORT).show()
                    buildUi()
                } else {
                    setPasscodeDialog()
                }
            }
            .show()
    }

    private fun setPasscodeDialog() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(this, 20), dp(this, 10), dp(this, 20), 0)
        fun pinField(hint: String): EditText {
            val e = EditText(this)
            e.hint = hint
            e.inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_VARIATION_PASSWORD
            e.isSingleLine = true
            col.addView(e)
            return e
        }
        val first = pinField("New passcode (4–6 digits)")
        val second = pinField("Re-enter passcode")
        AlertDialog.Builder(this)
            .setTitle("Set Passcode")
            .setView(col)
            .setPositiveButton("Save") { _, _ ->
                val a = first.text.toString()
                val b = second.text.toString()
                when {
                    a.length !in 4..6 || !a.all { it.isDigit() } ->
                        Toast.makeText(this, "Use 4–6 digits", Toast.LENGTH_SHORT).show()
                    a != b ->
                        Toast.makeText(this, "Passcodes do not match",
                            Toast.LENGTH_SHORT).show()
                    else -> {
                        Prefs.setPasscode(this, a)
                        Toast.makeText(this, "Passcode saved", Toast.LENGTH_SHORT).show()
                        buildUi()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickWallpaperPhoto() {
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "image/*"
            @Suppress("DEPRECATION")
            startActivityForResult(i, 77)
        } catch (e: Exception) {
            Toast.makeText(this, "No photo picker found", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 77 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                // Downsample big photos so wallpaper setting cannot OOM.
                val bounds = BitmapFactory.Options()
                bounds.inJustDecodeBounds = true
                var input = contentResolver.openInputStream(uri)
                BitmapFactory.decodeStream(input, null, bounds)
                input?.close()
                var sample = 1
                while (bounds.outWidth / sample > 1440 || bounds.outHeight / sample > 2560) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options()
                opts.inSampleSize = sample
                input = contentResolver.openInputStream(uri)
                val bmp = BitmapFactory.decodeStream(input, null, opts)
                input?.close()
                if (bmp != null) applyWallpaper(bmp)
                else Toast.makeText(this, "Could not read that image",
                    Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Could not read that image",
                    Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun applyWallpaper(bmp: Bitmap) {
        try {
            val out = FileOutputStream(Prefs.wallpaperFile(this))
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.close()
        } catch (e: Exception) { }
        try {
            WallpaperManager.getInstance(this).setBitmap(bmp)
        } catch (e: Exception) { }
        Toast.makeText(this, "Wallpaper set", Toast.LENGTH_SHORT).show()
    }
}
