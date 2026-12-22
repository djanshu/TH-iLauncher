package com.techhelperz.thilauncher

import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.Animation
import android.view.animation.RotateAnimation
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

sealed class HomeItem {
    data class AppItem(val app: AppEntry) : HomeItem()
    data class FolderItem(val folder: Folder) : HomeItem()
    object SettingsItem : HomeItem()
}

class MainActivity : AppCompatActivity() {

    private lateinit var root: FrameLayout
    private lateinit var pager: ViewPager2
    private lateinit var dotsRow: LinearLayout
    private lateinit var dockRow: LinearLayout
    private lateinit var spotlight: FrameLayout
    private lateinit var spotlightResults: LinearLayout
    private lateinit var spotlightSearch: EditText
    private lateinit var folderOverlay: FrameLayout
    private lateinit var doneButton: TextView

    private var apps: List<AppEntry> = emptyList()
    private var pages: List<List<HomeItem>> = emptyList()
    private var dockApps: List<AppEntry> = emptyList()
    private var editMode = false
    private var promptedDefault = false
    private var currentFolder: Folder? = null
    private val handler = Handler(Looper.getMainLooper())
    private val widgetTicker = object : Runnable {
        override fun run() {
            if (!editMode && ::pager.isInitialized) pager.adapter?.notifyItemChanged(0)
            handler.postDelayed(this, 60_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        root = FrameLayout(this)
        root.background = wallpaperDrawable(this)

        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        root.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        pager = ViewPager2(this)
        pager.offscreenPageLimit = 1
        content.addView(pager, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Page dots + Search pill
        val dotsWrap = LinearLayout(this)
        dotsWrap.orientation = LinearLayout.HORIZONTAL
        dotsWrap.gravity = Gravity.CENTER
        dotsRow = LinearLayout(this)
        dotsRow.orientation = LinearLayout.HORIZONTAL
        dotsRow.gravity = Gravity.CENTER
        dotsWrap.addView(dotsRow)
        val searchPill = TextView(this)
        searchPill.text = "⌕ Search"
        searchPill.setTextColor(Color.WHITE)
        searchPill.textSize = 12f
        searchPill.background = roundedBg(Color.argb(90, 60, 60, 70), dpF(this, 12f))
        searchPill.setPadding(dp(this, 10), dp(this, 3), dp(this, 10), dp(this, 3))
        val pillLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        pillLp.leftMargin = dp(this, 10)
        dotsWrap.addView(searchPill, pillLp)
        searchPill.setOnClickListener { openSpotlight() }
        content.addView(dotsWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(this, 28)))

        // Dock
        val dockWrap = FrameLayout(this)
        val dockLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(this, 56))
        dockLp.leftMargin = dp(this, 14); dockLp.rightMargin = dp(this, 14)
        dockLp.bottomMargin = dp(this, 10)
        dockWrap.background = roundedBg(Color.argb(105, 235, 235, 245), dpF(this, 28f))
        dockRow = LinearLayout(this)
        dockRow.orientation = LinearLayout.HORIZONTAL
        dockRow.gravity = Gravity.CENTER
        dockWrap.addView(dockRow, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        content.addView(dockWrap, dockLp)

        // Done button (edit mode)
        doneButton = TextView(this)
        doneButton.text = "Done"
        doneButton.setTextColor(Color.BLACK)
        doneButton.textSize = 15f
        doneButton.typeface = Typeface.DEFAULT_BOLD
        doneButton.background = roundedBg(Color.argb(220, 255, 255, 255), dpF(this, 16f))
        doneButton.setPadding(dp(this, 16), dp(this, 6), dp(this, 16), dp(this, 6))
        doneButton.visibility = View.GONE
        val doneLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        doneLp.gravity = Gravity.TOP or Gravity.END
        doneLp.topMargin = dp(this, 48); doneLp.rightMargin = dp(this, 18)
        root.addView(doneButton, doneLp)
        doneButton.setOnClickListener { setEditMode(false) }

        buildSpotlight()
        buildFolderOverlay()

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            content.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        setContentView(root)

        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) { buildDots(position) }
        })
        BadgeStore.onChange = {
            runOnUiThread { if (!editMode) pager.adapter?.notifyDataSetChanged(); buildDock() }
        }
    }

    override fun onResume() {
        super.onResume()
        // If the iOS lockscreen is armed and still locked, go back to it
        // (e.g. user pressed Home on the lock screen).
        if (Prefs.bool(this, Prefs.KEY_LOCK_ENABLED, false) &&
            Prefs.bool(this, Prefs.KEY_LOCKED, false)) {
            startActivity(Intent(this, LockActivity::class.java))
            return
        }
        if (Prefs.bool(this, Prefs.KEY_LOCK_ENABLED, false)) {
            LockService.start(this)
        }
        root.background = wallpaperDrawable(this)
        BadgeStore.onChange = {
            runOnUiThread { if (!editMode) pager.adapter?.notifyDataSetChanged(); buildDock() }
        }
        reload()
        handler.removeCallbacks(widgetTicker)
        handler.postDelayed(widgetTicker, 60_000)
        maybePromptDefaultLauncher()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(widgetTicker)
    }

    // ---------- data ----------

    private fun reload() {
        apps = AppRepository.loadApps(this)
        val byPkg = apps.associateBy { it.pkg }

        var dockPkgs = Prefs.dock(this).filter { byPkg.containsKey(it) }
        if (dockPkgs.isEmpty()) {
            dockPkgs = AppRepository.defaultDock(apps)
            Prefs.setDock(this, dockPkgs)
        }
        dockApps = dockPkgs.mapNotNull { byPkg[it] }

        val hidden = Prefs.hidden(this)
        val folders = Prefs.folders(this)
        val inFolder = HashSet<String>()
        for (f in folders) inFolder.addAll(f.pkgs)

        val items = ArrayList<HomeItem>()
        for (app in apps) {
            if (dockPkgs.contains(app.pkg)) continue
            if (hidden.contains(app.pkg)) continue
            if (inFolder.contains(app.pkg)) continue
            items.add(HomeItem.AppItem(app))
        }
        for (f in folders) {
            if (f.pkgs.any { byPkg.containsKey(it) }) items.add(HomeItem.FolderItem(f))
        }
        // Settings sits on the first page like iOS.
        val insertAt = minOf(7, items.size)
        items.add(insertAt, HomeItem.SettingsItem)

        val built = ArrayList<List<HomeItem>>()
        var idx = 0
        var first = true
        while (idx < items.size || built.isEmpty()) {
            val capacity = if (first) 16 else 24
            val end = minOf(idx + capacity, items.size)
            built.add(items.subList(idx, end).toList())
            idx = end
            first = false
            if (idx >= items.size) break
        }
        pages = built
        pager.adapter = PageAdapter()
        buildDots(pager.currentItem.coerceAtMost(pages.size))
        buildDock()
    }

    private fun buildDots(selected: Int) {
        if (!::dotsRow.isInitialized) return
        dotsRow.removeAllViews()
        val total = pages.size + 1 // + App Library
        for (i in 0 until total) {
            val dot = View(this)
            val size = dp(this, 7)
            val lp = LinearLayout.LayoutParams(size, size)
            lp.leftMargin = dp(this, 3); lp.rightMargin = dp(this, 3)
            dot.background = roundedBg(
                if (i == selected) Color.WHITE else Color.argb(110, 255, 255, 255),
                size / 2f)
            dotsRow.addView(dot, lp)
        }
    }

    private fun buildDock() {
        if (!::dockRow.isInitialized) return
        dockRow.removeAllViews()
        for (app in dockApps) {
            val cell = makeCell(HomeItem.AppItem(app), inDock = true)
            dockRow.addView(cell, LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
    }

    // ---------- pages ----------

    private inner class PageAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount(): Int = pages.size + 1
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val frame = FrameLayout(parent.context)
            frame.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            return object : RecyclerView.ViewHolder(frame) {}
        }
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val frame = holder.itemView as FrameLayout
            frame.removeAllViews()
            if (position >= pages.size) {
                frame.addView(buildLibraryPage(), FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            } else {
                frame.addView(buildHomePage(position), FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
        }
    }

    private fun buildHomePage(position: Int): View {
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(dp(this, 18), dp(this, 10), dp(this, 18), 0)
        if (position == 0) {
            page.addView(buildWidgets(), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(this, 138)))
            val spacer = View(this)
            page.addView(spacer, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(this, 14)))
        }
        val items = pages[position]
        var i = 0
        while (i < items.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (col in 0 until 4) {
                if (i < items.size) {
                    row.addView(makeCell(items[i], inDock = false),
                        LinearLayout.LayoutParams(0, dp(this, 92), 1f))
                    i++
                } else {
                    row.addView(View(this), LinearLayout.LayoutParams(0, dp(this, 92), 1f))
                }
            }
            page.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return page
    }

    private fun buildWidgets(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val dark = Prefs.bool(this, Prefs.KEY_DARK, false)
        fun card(): LinearLayout {
            val c = LinearLayout(this)
            c.orientation = LinearLayout.VERTICAL
            c.gravity = Gravity.CENTER
            c.background = roundedBg(
                if (dark) Color.argb(215, 28, 28, 30) else Color.argb(225, 255, 255, 255),
                dpF(this, 22f))
            c.setPadding(dp(this, 10), dp(this, 10), dp(this, 10), dp(this, 10))
            return c
        }
        fun cardLp(first: Boolean): LinearLayout.LayoutParams {
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            if (!first) lp.leftMargin = dp(this, 12)
            return lp
        }
        // Clock
        val clockCard = card()
        val clockImg = ImageView(this)
        clockImg.setImageBitmap(IconFactory.drawIosIcon(IosKind.CLOCK, dp(this, 64)))
        clockCard.addView(clockImg, LinearLayout.LayoutParams(dp(this, 64), dp(this, 64)))
        val timeText = TextView(this)
        timeText.text = SimpleDateFormat("h:mm a", Locale.getDefault())
            .format(Calendar.getInstance().time)
        timeText.textSize = 15f
        timeText.typeface = Typeface.DEFAULT_BOLD
        timeText.setTextColor(if (dark) Color.WHITE else Color.BLACK)
        clockCard.addView(timeText)
        clockCard.setOnClickListener {
            apps.firstOrNull { it.kind == IosKind.CLOCK }?.let { launch(it) }
        }
        row.addView(clockCard, cardLp(true))

        // Calendar
        val calCard = card()
        val cal = Calendar.getInstance()
        val weekday = TextView(this)
        weekday.text = SimpleDateFormat("EEEE", Locale.getDefault()).format(cal.time).uppercase()
        weekday.setTextColor(Color.rgb(255, 59, 48))
        weekday.textSize = 11f
        weekday.typeface = Typeface.DEFAULT_BOLD
        calCard.addView(weekday)
        val day = TextView(this)
        day.text = cal.get(Calendar.DAY_OF_MONTH).toString()
        day.textSize = 44f
        day.setTextColor(if (dark) Color.WHITE else Color.BLACK)
        calCard.addView(day)
        val month = TextView(this)
        month.text = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(cal.time)
        month.textSize = 12f
        month.setTextColor(Color.GRAY)
        calCard.addView(month)
        calCard.setOnClickListener {
            apps.firstOrNull { it.kind == IosKind.CALENDAR }?.let { launch(it) }
        }
        row.addView(calCard, cardLp(false))

        // Battery
        val battCard = card()
        val pct = batteryPercent()
        val battTitle = TextView(this)
        battTitle.text = "Battery"
        battTitle.textSize = 12f
        battTitle.setTextColor(Color.GRAY)
        battCard.addView(battTitle)
        val battPct = TextView(this)
        battPct.text = "$pct%"
        battPct.textSize = 34f
        battPct.typeface = Typeface.DEFAULT_BOLD
        battPct.setTextColor(if (dark) Color.WHITE else Color.BLACK)
        battCard.addView(battPct)
        val barTrack = LinearLayout(this)
        barTrack.orientation = LinearLayout.HORIZONTAL
        barTrack.background = roundedBg(Color.argb(60, 120, 120, 128), dpF(this, 6f))
        val fill = View(this)
        fill.background = roundedBg(
            if (pct <= 20) Color.rgb(255, 59, 48) else Color.rgb(52, 199, 89), dpF(this, 6f))
        barTrack.addView(fill, LinearLayout.LayoutParams(0, dp(this, 12), pct.coerceIn(1, 100).toFloat()))
        barTrack.addView(View(this), LinearLayout.LayoutParams(0, dp(this, 12),
            (100 - pct).coerceIn(0, 99).toFloat()))
        val barLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(this, 12))
        barLp.topMargin = dp(this, 8)
        battCard.addView(barTrack, barLp)
        battCard.setOnClickListener {
            try { startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
            catch (e: Exception) { }
        }
        row.addView(battCard, cardLp(false))
        return row
    }

    private fun batteryPercent(): Int {
        return try {
            val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) level * 100 / scale else 0
        } catch (e: Exception) { 0 }
    }

    // ---------- cells ----------

    private fun makeCell(item: HomeItem, inDock: Boolean): View {
        val frame = FrameLayout(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(0, dp(this, 6), 0, 0)

        val iconSize = dp(this, if (inDock) 58 else 60)
        val icon = ImageView(this)
        val labelText: String
        var badgeCount = 0
        when (item) {
            is HomeItem.AppItem -> {
                icon.setImageBitmap(IconFactory.iconFor(this, item.app, dp(this, 72)))
                labelText = item.app.label
                if (Prefs.bool(this, Prefs.KEY_BADGES, true)) {
                    badgeCount = BadgeStore.counts[item.app.pkg] ?: 0
                }
            }
            is HomeItem.FolderItem -> {
                val byPkg = apps.associateBy { it.pkg }
                val folderApps = item.folder.pkgs.mapNotNull { byPkg[it] }
                icon.setImageBitmap(IconFactory.folderIcon(this, folderApps, dp(this, 72)))
                labelText = item.folder.name
                if (Prefs.bool(this, Prefs.KEY_BADGES, true)) {
                    badgeCount = item.folder.pkgs.sumOf { BadgeStore.counts[it] ?: 0 }
                }
            }
            is HomeItem.SettingsItem -> {
                icon.setImageBitmap(IconFactory.settingsIcon(dp(this, 72)))
                labelText = "Settings"
            }
        }
        col.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize))

        if (!inDock && Prefs.bool(this, Prefs.KEY_LABELS, true)) {
            val label = TextView(this)
            label.text = labelText
            label.setTextColor(Color.WHITE)
            label.textSize = 11.5f
            label.maxLines = 1
            label.ellipsize = android.text.TextUtils.TruncateAt.END
            label.gravity = Gravity.CENTER
            label.setShadowLayer(4f, 0f, 1f, Color.argb(160, 0, 0, 0))
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(this, 4)
            col.addView(label, lp)
        }
        frame.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        if (badgeCount > 0) {
            val badge = TextView(this)
            badge.text = if (badgeCount > 99) "99+" else badgeCount.toString()
            badge.setTextColor(Color.WHITE)
            badge.textSize = 11f
            badge.typeface = Typeface.DEFAULT_BOLD
            badge.gravity = Gravity.CENTER
            badge.background = roundedBg(Color.rgb(255, 59, 48), dpF(this, 10f))
            badge.setPadding(dp(this, 6), dp(this, 1), dp(this, 6), dp(this, 1))
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.gravity = Gravity.TOP or Gravity.END
            lp.topMargin = dp(this, 2)
            lp.rightMargin = dp(this, 10)
            frame.addView(badge, lp)
        }

        if (editMode && !inDock) {
            val minus = TextView(this)
            minus.text = "−"
            minus.setTextColor(Color.BLACK)
            minus.textSize = 16f
            minus.typeface = Typeface.DEFAULT_BOLD
            minus.gravity = Gravity.CENTER
            minus.background = roundedBg(Color.argb(235, 240, 240, 245), dpF(this, 11f))
            val lp = FrameLayout.LayoutParams(dp(this, 22), dp(this, 22))
            lp.gravity = Gravity.TOP or Gravity.START
            lp.leftMargin = dp(this, 8)
            frame.addView(minus, lp)
            minus.setOnClickListener { removeItemFromHome(item) }
            startJiggle(icon)
        }

        frame.isClickable = true
        frame.setOnClickListener {
            if (editMode) return@setOnClickListener
            when (item) {
                is HomeItem.AppItem -> launch(item.app)
                is HomeItem.FolderItem -> openFolder(item.folder)
                is HomeItem.SettingsItem ->
                    startActivity(Intent(this, SettingsActivity::class.java))
            }
        }
        frame.setOnLongClickListener {
            if (!inDock) setEditMode(true)
            showItemMenu(item, inDock)
            true
        }
        return frame
    }

    private fun startJiggle(view: View) {
        val anim = RotateAnimation(-2f, 2f,
            Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f)
        anim.duration = 120L + (Math.random() * 60).toLong()
        anim.repeatMode = Animation.REVERSE
        anim.repeatCount = Animation.INFINITE
        view.startAnimation(anim)
    }

    private fun setEditMode(on: Boolean) {
        editMode = on
        doneButton.visibility = if (on) View.VISIBLE else View.GONE
        pager.adapter?.notifyDataSetChanged()
    }

    private fun launch(app: AppEntry) {
        try {
            startActivity(app.launchIntent())
        } catch (e: Exception) {
            Toast.makeText(this, "Could not open ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun removeItemFromHome(item: HomeItem) {
        when (item) {
            is HomeItem.AppItem -> {
                val hidden = Prefs.hidden(this)
                hidden.add(item.app.pkg)
                Prefs.setHidden(this, hidden)
                Toast.makeText(this,
                    "${item.app.label} removed. Find it in App Library.",
                    Toast.LENGTH_SHORT).show()
            }
            is HomeItem.FolderItem -> {
                val folders = Prefs.folders(this)
                folders.removeAll { it.name == item.folder.name && it.pkgs == item.folder.pkgs }
                Prefs.setFolders(this, folders)
            }
            is HomeItem.SettingsItem -> {
                Toast.makeText(this, "Settings stays on Home", Toast.LENGTH_SHORT).show()
                return
            }
        }
        reload()
        if (editMode) pager.adapter?.notifyDataSetChanged()
    }

    private fun showItemMenu(item: HomeItem, inDock: Boolean) {
        when (item) {
            is HomeItem.AppItem -> {
                val options = if (inDock) {
                    arrayOf("Change Dock App", "App Info", "Uninstall")
                } else {
                    arrayOf("Add to Folder", "Remove from Home", "App Info", "Uninstall")
                }
                AlertDialog.Builder(this)
                    .setTitle(item.app.label)
                    .setItems(options) { _, which ->
                        when (options[which]) {
                            "Add to Folder" -> chooseFolder(item.app)
                            "Remove from Home" -> removeItemFromHome(item)
                            "Change Dock App" -> changeDockApp(item.app)
                            "App Info" -> openAppInfo(item.app.pkg)
                            "Uninstall" -> uninstall(item.app.pkg)
                        }
                    }
                    .show()
            }
            is HomeItem.FolderItem -> {
                AlertDialog.Builder(this)
                    .setTitle(item.folder.name)
                    .setItems(arrayOf("Open", "Rename Folder", "Delete Folder")) { _, which ->
                        when (which) {
                            0 -> openFolder(item.folder)
                            1 -> renameFolder(item.folder)
                            2 -> removeItemFromHome(item)
                        }
                    }
                    .show()
            }
            is HomeItem.SettingsItem -> {
                AlertDialog.Builder(this)
                    .setTitle("Settings")
                    .setItems(arrayOf("Open Settings")) { _, _ ->
                        startActivity(Intent(this, SettingsActivity::class.java))
                    }
                    .show()
            }
        }
    }

    private fun chooseFolder(app: AppEntry) {
        val folders = Prefs.folders(this)
        val names = ArrayList<String>()
        names.add("New Folder…")
        for (f in folders) names.add(f.name)
        AlertDialog.Builder(this)
            .setTitle("Add ${app.label} to")
            .setItems(names.toTypedArray()) { _, which ->
                if (which == 0) {
                    val input = EditText(this)
                    input.hint = "Folder name"
                    AlertDialog.Builder(this)
                        .setTitle("New Folder")
                        .setView(input)
                        .setPositiveButton("Create") { _, _ ->
                            val name = input.text.toString().trim()
                                .ifEmpty { "Folder" }
                            val updated = Prefs.folders(this)
                            updated.add(Folder(name, mutableListOf(app.pkg)))
                            Prefs.setFolders(this, updated)
                            reload()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    val updated = Prefs.folders(this)
                    val target = updated[which - 1]
                    if (!target.pkgs.contains(app.pkg)) target.pkgs.add(app.pkg)
                    Prefs.setFolders(this, updated)
                    reload()
                }
            }
            .show()
    }

    private fun renameFolder(folder: Folder) {
        val input = EditText(this)
        input.setText(folder.name)
        AlertDialog.Builder(this)
            .setTitle("Rename Folder")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { folder.name }
                val folders = Prefs.folders(this)
                for (f in folders) {
                    if (f.pkgs == folder.pkgs && f.name == folder.name) {
                        folders[folders.indexOf(f)] = Folder(name, f.pkgs)
                        break
                    }
                }
                Prefs.setFolders(this, folders)
                reload()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun changeDockApp(current: AppEntry) {
        val sorted = apps.sortedBy { it.label.lowercase() }
        AlertDialog.Builder(this)
            .setTitle("Replace ${current.label} in Dock")
            .setItems(sorted.map { it.label }.toTypedArray()) { _, which ->
                val dock = Prefs.dock(this)
                val idx = dock.indexOf(current.pkg)
                val chosen = sorted[which].pkg
                val existing = dock.indexOf(chosen)
                if (idx >= 0 && existing >= 0 && existing != idx) {
                    dock[existing] = current.pkg
                    dock[idx] = chosen
                } else if (idx >= 0) {
                    dock[idx] = chosen
                }
                Prefs.setDock(this, dock)
                reload()
            }
            .show()
    }

    private fun openAppInfo(pkg: String) {
        try {
            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$pkg"))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) { }
    }

    private fun uninstall(pkg: String) {
        try {
            val i = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) { }
    }

    // ---------- Spotlight ----------

    private fun buildSpotlight() {
        spotlight = FrameLayout(this)
        spotlight.setBackgroundColor(Color.argb(165, 20, 20, 30))
        spotlight.visibility = View.GONE
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(this, 20), dp(this, 70), dp(this, 20), dp(this, 20))
        spotlightSearch = EditText(this)
        spotlightSearch.hint = "Search"
        spotlightSearch.setTextColor(Color.WHITE)
        spotlightSearch.setHintTextColor(Color.argb(180, 255, 255, 255))
        spotlightSearch.textSize = 17f
        spotlightSearch.background = roundedBg(Color.argb(90, 120, 120, 135), dpF(this, 12f))
        spotlightSearch.setPadding(dp(this, 14), dp(this, 10), dp(this, 14), dp(this, 10))
        spotlightSearch.isSingleLine = true
        col.addView(spotlightSearch, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val scroll = ScrollView(this)
        spotlightResults = LinearLayout(this)
        spotlightResults.orientation = LinearLayout.VERTICAL
        scroll.addView(spotlightResults)
        val scrollLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        scrollLp.topMargin = dp(this, 14)
        col.addView(scroll, scrollLp)
        spotlight.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        spotlight.setOnClickListener { closeSpotlight() }
        spotlightSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                fillSpotlight(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        root.addView(spotlight, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun openSpotlight() {
        spotlight.visibility = View.VISIBLE
        spotlightSearch.setText("")
        fillSpotlight("")
        spotlightSearch.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(spotlightSearch, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeSpotlight() {
        spotlight.visibility = View.GONE
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(spotlightSearch.windowToken, 0)
    }

    private fun fillSpotlight(query: String) {
        spotlightResults.removeAllViews()
        val q = query.trim().lowercase()
        val matches = apps.filter { q.isEmpty() || it.label.lowercase().contains(q) }
            .sortedBy { it.label.lowercase() }
            .take(30)
        for (app in matches) {
            spotlightResults.addView(appRow(app, dark = true) {
                closeSpotlight()
                launch(app)
            })
        }
        if (matches.isEmpty()) {
            val none = TextView(this)
            none.text = "No Results"
            none.setTextColor(Color.WHITE)
            none.gravity = Gravity.CENTER
            none.setPadding(0, dp(this, 30), 0, 0)
            spotlightResults.addView(none)
        }
    }

    private fun appRow(app: AppEntry, dark: Boolean, onClick: () -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(this, 8), dp(this, 7), dp(this, 8), dp(this, 7))
        val icon = ImageView(this)
        icon.setImageBitmap(IconFactory.iconFor(this, app, dp(this, 56)))
        row.addView(icon, LinearLayout.LayoutParams(dp(this, 44), dp(this, 44)))
        val label = TextView(this)
        label.text = app.label
        label.textSize = 16f
        label.setTextColor(if (dark) Color.WHITE else Color.BLACK)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.leftMargin = dp(this, 14)
        row.addView(label, lp)
        if (Prefs.bool(this, Prefs.KEY_BADGES, true)) {
            val count = BadgeStore.counts[app.pkg] ?: 0
            if (count > 0) {
                val badge = TextView(this)
                badge.text = count.toString()
                badge.setTextColor(Color.WHITE)
                badge.textSize = 12f
                badge.typeface = Typeface.DEFAULT_BOLD
                badge.gravity = Gravity.CENTER
                badge.background = roundedBg(Color.rgb(255, 59, 48), dpF(this, 10f))
                badge.setPadding(dp(this, 7), dp(this, 2), dp(this, 7), dp(this, 2))
                row.addView(badge)
            }
        }
        row.isClickable = true
        row.setOnClickListener { onClick() }
        return row
    }

    // ---------- App Library ----------

    private fun buildLibraryPage(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(this, 20), dp(this, 16), dp(this, 20), 0)
        val title = TextView(this)
        title.text = "App Library"
        title.setTextColor(Color.WHITE)
        title.textSize = 28f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setShadowLayer(5f, 0f, 1f, Color.argb(140, 0, 0, 0))
        col.addView(title)
        val search = EditText(this)
        search.hint = "⌕  App Library"
        search.setTextColor(Color.WHITE)
        search.setHintTextColor(Color.argb(200, 255, 255, 255))
        search.background = roundedBg(Color.argb(90, 80, 80, 95), dpF(this, 12f))
        search.setPadding(dp(this, 14), dp(this, 9), dp(this, 14), dp(this, 9))
        search.isSingleLine = true
        val searchLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        searchLp.topMargin = dp(this, 12)
        col.addView(search, searchLp)

        val scroll = ScrollView(this)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.background = roundedBg(Color.argb(150, 30, 30, 40), dpF(this, 22f))
        list.setPadding(dp(this, 10), dp(this, 8), dp(this, 10), dp(this, 8))
        scroll.addView(list)
        val scrollLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        scrollLp.topMargin = dp(this, 14)
        scrollLp.bottomMargin = dp(this, 10)
        col.addView(scroll, scrollLp)

        fun fill(query: String) {
            list.removeAllViews()
            val q = query.trim().lowercase()
            val sorted = apps.filter { q.isEmpty() || it.label.lowercase().contains(q) }
                .sortedBy { it.label.lowercase() }
            var lastLetter = ""
            for (app in sorted) {
                val letter = app.label.firstOrNull()?.uppercase() ?: "#"
                if (letter != lastLetter && q.isEmpty()) {
                    lastLetter = letter
                    val header = TextView(this)
                    header.text = letter
                    header.setTextColor(Color.argb(200, 255, 255, 255))
                    header.textSize = 13f
                    header.typeface = Typeface.DEFAULT_BOLD
                    header.setPadding(dp(this, 8), dp(this, 12), 0, dp(this, 2))
                    list.addView(header)
                }
                val row = appRow(app, dark = true) { launch(app) }
                row.setOnLongClickListener {
                    AlertDialog.Builder(this)
                        .setTitle(app.label)
                        .setItems(arrayOf("Add to Home", "App Info", "Uninstall")) { _, which ->
                            when (which) {
                                0 -> {
                                    val hidden = Prefs.hidden(this)
                                    hidden.remove(app.pkg)
                                    Prefs.setHidden(this, hidden)
                                    val folders = Prefs.folders(this)
                                    for (f in folders) f.pkgs.remove(app.pkg)
                                    Prefs.setFolders(this, folders)
                                    reload()
                                    Toast.makeText(this,
                                        "${app.label} added to Home",
                                        Toast.LENGTH_SHORT).show()
                                }
                                1 -> openAppInfo(app.pkg)
                                2 -> uninstall(app.pkg)
                            }
                        }
                        .show()
                    true
                }
                list.addView(row)
            }
        }
        fill("")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                fill(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        return col
    }

    // ---------- Folder overlay ----------

    private lateinit var folderTitle: TextView
    private lateinit var folderGrid: LinearLayout

    private fun buildFolderOverlay() {
        folderOverlay = FrameLayout(this)
        folderOverlay.setBackgroundColor(Color.argb(150, 25, 25, 35))
        folderOverlay.visibility = View.GONE
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = roundedBg(Color.argb(215, 235, 235, 242), dpF(this, 30f))
        card.setPadding(dp(this, 22), dp(this, 20), dp(this, 22), dp(this, 20))
        folderTitle = TextView(this)
        folderTitle.textSize = 24f
        folderTitle.typeface = Typeface.DEFAULT_BOLD
        folderTitle.setTextColor(Color.BLACK)
        card.addView(folderTitle)
        folderGrid = LinearLayout(this)
        folderGrid.orientation = LinearLayout.VERTICAL
        val gridLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        gridLp.topMargin = dp(this, 16)
        card.addView(folderGrid, gridLp)
        val cardLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        cardLp.gravity = Gravity.CENTER
        cardLp.leftMargin = dp(this, 28); cardLp.rightMargin = dp(this, 28)
        folderOverlay.addView(card, cardLp)
        folderOverlay.setOnClickListener { folderOverlay.visibility = View.GONE }
        card.setOnClickListener { /* keep open */ }
        folderTitle.setOnClickListener {
            currentFolder?.let { renameFolder(it); folderOverlay.visibility = View.GONE }
        }
        root.addView(folderOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun openFolder(folder: Folder) {
        currentFolder = folder
        folderTitle.text = folder.name
        folderGrid.removeAllViews()
        val byPkg = apps.associateBy { it.pkg }
        val folderApps = folder.pkgs.mapNotNull { byPkg[it] }
        var i = 0
        while (i < folderApps.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (col in 0 until 4) {
                if (i < folderApps.size) {
                    val app = folderApps[i]
                    val cell = folderCell(app, folder)
                    row.addView(cell, LinearLayout.LayoutParams(0, dp(this, 92), 1f))
                    i++
                } else {
                    row.addView(View(this), LinearLayout.LayoutParams(0, dp(this, 92), 1f))
                }
            }
            folderGrid.addView(row)
        }
        if (folderApps.isEmpty()) {
            val empty = TextView(this)
            empty.text = "No apps in this folder"
            empty.setTextColor(Color.GRAY)
            folderGrid.addView(empty)
        }
        folderOverlay.visibility = View.VISIBLE
    }

    private fun folderCell(app: AppEntry, folder: Folder): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        val icon = ImageView(this)
        icon.setImageBitmap(IconFactory.iconFor(this, app, dp(this, 72)))
        col.addView(icon, LinearLayout.LayoutParams(dp(this, 58), dp(this, 58)))
        val label = TextView(this)
        label.text = app.label
        label.textSize = 11.5f
        label.setTextColor(Color.BLACK)
        label.maxLines = 1
        label.gravity = Gravity.CENTER
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(this, 4)
        col.addView(label, lp)
        col.isClickable = true
        col.setOnClickListener {
            folderOverlay.visibility = View.GONE
            launch(app)
        }
        col.setOnLongClickListener {
            AlertDialog.Builder(this)
                .setTitle(app.label)
                .setItems(arrayOf("Remove from Folder", "App Info", "Uninstall")) { _, which ->
                    when (which) {
                        0 -> {
                            val folders = Prefs.folders(this)
                            for (f in folders) {
                                if (f.name == folder.name) f.pkgs.remove(app.pkg)
                            }
                            Prefs.setFolders(this, folders)
                            folderOverlay.visibility = View.GONE
                            reload()
                        }
                        1 -> openAppInfo(app.pkg)
                        2 -> uninstall(app.pkg)
                    }
                }
                .show()
            true
        }
        return col
    }

    // ---------- gestures / system ----------

    private var touchStartY = 0f
    private var touchStartX = 0f

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                touchStartY = ev.y
                touchStartX = ev.x
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.y - touchStartY
                val dx = ev.x - touchStartX
                if (spotlight.visibility != View.VISIBLE &&
                    folderOverlay.visibility != View.VISIBLE &&
                    pager.currentItem < pages.size &&
                    touchStartY < root.height * 0.35f &&
                    dy > dp(this, 130) && abs(dx) < dp(this, 70)) {
                    openSpotlight()
                    touchStartY = ev.y
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            spotlight.visibility == View.VISIBLE -> closeSpotlight()
            folderOverlay.visibility == View.VISIBLE -> folderOverlay.visibility = View.GONE
            editMode -> setEditMode(false)
            pager.currentItem != 0 -> pager.setCurrentItem(0, true)
            else -> { /* launcher: stay */ }
        }
    }

    private fun isDefaultLauncher(): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN)
            intent.addCategory(Intent.CATEGORY_HOME)
            val ri = packageManager.resolveActivity(intent, 0)
            ri?.activityInfo?.packageName == packageName
        } catch (e: Exception) { false }
    }

    private fun maybePromptDefaultLauncher() {
        if (promptedDefault || isDefaultLauncher()) return
        promptedDefault = true
        AlertDialog.Builder(this)
            .setTitle("Make TH iLauncher your Home app?")
            .setMessage("Set TH iLauncher as the default launcher so the Home button " +
                "opens this iOS-style home screen.")
            .setPositiveButton("Set as Default") { _, _ -> requestDefaultLauncher() }
            .setNegativeButton("Later", null)
            .show()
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
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e2: Exception) { }
        }
    }
}
