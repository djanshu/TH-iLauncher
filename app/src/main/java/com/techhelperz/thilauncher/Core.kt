package com.techhelperz.thilauncher

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Telephony
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
fun dpF(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

fun roundedBg(color: Int, radiusPx: Float): GradientDrawable {
    val d = GradientDrawable()
    d.shape = GradientDrawable.RECTANGLE
    d.cornerRadius = radiusPx
    d.setColor(color)
    return d
}

/** iOS-style green toggle. Caller decides whether a tap flips it (system toggles don't). */
class ToggleView(ctx: Context) : View(ctx) {
    var checked: Boolean = false
        set(value) { field = value; invalidate() }
    var autoFlip: Boolean = true
    var onToggle: ((Boolean) -> Unit)? = null

    init {
        isClickable = true
        setOnClickListener {
            if (autoFlip) checked = !checked
            onToggle?.invoke(checked)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(dp(context, 51), dp(context, 31))
    }

    override fun onDraw(canvas: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = if (checked) Color.rgb(52, 199, 89) else Color.rgb(233, 233, 235)
        val r = height / 2f
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, p)
        val knobR = r - dpF(context, 2f)
        val cx = if (checked) width - r else r
        p.color = Color.WHITE
        p.setShadowLayer(dpF(context, 2f), 0f, dpF(context, 1f), Color.argb(60, 0, 0, 0))
        canvas.drawCircle(cx, r, knobR, p)
    }
}

enum class IosKind { PHONE, MESSAGES, CAMERA, SETTINGS, CLOCK, PHOTOS, CALENDAR, MAPS, MUSIC, WEATHER, NOTES, FILES, BROWSER, NONE }

data class AppEntry(
    val pkg: String,
    val activity: String,
    val label: String,
    val kind: IosKind
) {
    fun launchIntent(): Intent {
        val i = Intent(Intent.ACTION_MAIN)
        i.addCategory(Intent.CATEGORY_LAUNCHER)
        i.component = ComponentName(pkg, activity)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return i
    }
}

data class Folder(val name: String, val pkgs: MutableList<String>)

object Prefs {
    private fun p(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("thilauncher", Context.MODE_PRIVATE)

    fun hidden(ctx: Context): MutableSet<String> =
        HashSet(p(ctx).getStringSet("hidden", emptySet()) ?: emptySet())

    fun setHidden(ctx: Context, s: Set<String>) {
        p(ctx).edit().putStringSet("hidden", HashSet(s)).apply()
    }

    fun folders(ctx: Context): MutableList<Folder> {
        val out = ArrayList<Folder>()
        try {
            val arr = JSONArray(p(ctx).getString("folders", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pkgs = ArrayList<String>()
                val pa = o.optJSONArray("pkgs") ?: JSONArray()
                for (j in 0 until pa.length()) pkgs.add(pa.getString(j))
                out.add(Folder(o.optString("name", "Folder"), pkgs))
            }
        } catch (e: Exception) { /* corrupted prefs -> start clean */ }
        return out
    }

    fun setFolders(ctx: Context, folders: List<Folder>) {
        val arr = JSONArray()
        for (f in folders) {
            val o = JSONObject()
            o.put("name", f.name)
            o.put("pkgs", JSONArray(f.pkgs))
            arr.put(o)
        }
        p(ctx).edit().putString("folders", arr.toString()).apply()
    }

    fun dock(ctx: Context): MutableList<String> {
        val out = ArrayList<String>()
        try {
            val arr = JSONArray(p(ctx).getString("dock", "[]"))
            for (i in 0 until arr.length()) out.add(arr.getString(i))
        } catch (e: Exception) { }
        return out
    }

    fun setDock(ctx: Context, pkgs: List<String>) {
        p(ctx).edit().putString("dock", JSONArray(pkgs).toString()).apply()
    }

    fun bool(ctx: Context, key: String, def: Boolean): Boolean = p(ctx).getBoolean(key, def)
    fun setBool(ctx: Context, key: String, v: Boolean) { p(ctx).edit().putBoolean(key, v).apply() }

    const val KEY_LABELS = "showLabels"
    const val KEY_DARK = "darkMode"
    const val KEY_BADGES = "badges"
    const val KEY_LOCK_ENABLED = "lockEnabled"
    const val KEY_LOCKED = "lockedNow"

    fun hasPasscode(ctx: Context): Boolean = p(ctx).getString("passHash", null) != null

    fun setPasscode(ctx: Context, code: String?) {
        if (code == null) {
            p(ctx).edit().remove("passHash").remove("passSalt").remove("passLen").apply()
            return
        }
        val salt = (System.nanoTime() xor (Math.random() * Long.MAX_VALUE).toLong()).toString()
        p(ctx).edit()
            .putString("passSalt", salt)
            .putString("passHash", hash(salt, code))
            .putInt("passLen", code.length)
            .apply()
    }

    fun passcodeLength(ctx: Context): Int = p(ctx).getInt("passLen", 4)

    fun verifyPasscode(ctx: Context, code: String): Boolean {
        val salt = p(ctx).getString("passSalt", null) ?: return false
        val stored = p(ctx).getString("passHash", null) ?: return false
        return hash(salt, code) == stored
    }

    private fun hash(salt: String, code: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest((salt + ":" + code).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun wallpaperFile(ctx: Context): File = File(ctx.filesDir, "wallpaper.jpg")
}

/** Notification counts + recent notifications, filled by BadgeNotificationListener. */
object BadgeStore {
    @Volatile var counts: Map<String, Int> = emptyMap()
    data class NotifInfo(val pkg: String, val appLabel: String, val title: String, val text: String, val time: Long)
    @Volatile var notifs: List<NotifInfo> = emptyList()
    @Volatile var onChange: (() -> Unit)? = null
}

object AppRepository {
    private fun resolvePkg(ctx: Context, intent: Intent): String? {
        return try {
            val ri = ctx.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            val pkg = ri?.activityInfo?.packageName
            if (pkg == null || pkg == "android") null else pkg
        } catch (e: Exception) { null }
    }

    fun kindMap(ctx: Context): Map<String, IosKind> {
        val m = HashMap<String, IosKind>()
        fun put(pkg: String?, kind: IosKind) {
            if (pkg != null && !m.containsKey(pkg)) m[pkg] = kind
        }
        put(resolvePkg(ctx, Intent(Intent.ACTION_DIAL)), IosKind.PHONE)
        var smsPkg: String? = null
        try { smsPkg = Telephony.Sms.getDefaultSmsPackage(ctx) } catch (e: Exception) { }
        put(smsPkg, IosKind.MESSAGES)
        put(resolvePkg(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("sms:"))), IosKind.MESSAGES)
        put(resolvePkg(ctx, Intent(MediaStore.ACTION_IMAGE_CAPTURE)), IosKind.CAMERA)
        put(resolvePkg(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"))), IosKind.BROWSER)
        put(resolvePkg(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))), IosKind.MAPS)
        put(resolvePkg(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)), IosKind.CLOCK)
        val music = Intent(Intent.ACTION_MAIN); music.addCategory(Intent.CATEGORY_APP_MUSIC)
        put(resolvePkg(ctx, music), IosKind.MUSIC)
        val pick = Intent(Intent.ACTION_PICK); pick.type = "image/*"
        put(resolvePkg(ctx, pick), IosKind.PHOTOS)
        return m
    }

    private fun heuristicKind(pkg: String): IosKind {
        val s = pkg.lowercase()
        return when {
            s.contains("deskclock") || s.endsWith(".clock") -> IosKind.CLOCK
            s.contains("calendar") -> IosKind.CALENDAR
            s.contains("gallery") || s.contains("photos") -> IosKind.PHOTOS
            s.contains("weather") -> IosKind.WEATHER
            s.contains("notes") || s.contains(".note") || s.contains("keep") -> IosKind.NOTES
            s.contains("filemanager") || s.contains("documentsui") || s.contains(".files") -> IosKind.FILES
            s.contains("maps") -> IosKind.MAPS
            s.contains("music") -> IosKind.MUSIC
            else -> IosKind.NONE
        }
    }

    private fun iosLabel(kind: IosKind, original: String): String = when (kind) {
        IosKind.PHONE -> "Phone"
        IosKind.MESSAGES -> "Messages"
        IosKind.CAMERA -> "Camera"
        IosKind.SETTINGS -> "Settings"
        IosKind.CLOCK -> "Clock"
        IosKind.PHOTOS -> "Photos"
        IosKind.CALENDAR -> "Calendar"
        IosKind.MAPS -> "Maps"
        IosKind.MUSIC -> "Music"
        IosKind.WEATHER -> "Weather"
        IosKind.NOTES -> "Notes"
        IosKind.FILES -> "Files"
        IosKind.BROWSER -> "Safari"
        IosKind.NONE -> original
    }

    private fun priority(kind: IosKind): Int = when (kind) {
        IosKind.CALENDAR -> 0; IosKind.PHOTOS -> 1; IosKind.CAMERA -> 2
        IosKind.CLOCK -> 3; IosKind.MAPS -> 4; IosKind.WEATHER -> 5
        IosKind.NOTES -> 6; IosKind.MUSIC -> 7; IosKind.FILES -> 8
        IosKind.BROWSER -> 9; IosKind.PHONE -> 10; IosKind.MESSAGES -> 11
        IosKind.SETTINGS -> 12; IosKind.NONE -> 100
    }

    /** All launchable apps, own package and Android Settings removed, iOS order first. */
    fun loadApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val kinds = kindMap(ctx)
        val intent = Intent(Intent.ACTION_MAIN)
        intent.addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(intent, 0)
        } catch (e: Exception) { emptyList() }
        val seen = HashSet<String>()
        val out = ArrayList<AppEntry>()
        for (ri in resolved) {
            val pkg = ri.activityInfo.packageName
            if (pkg == ctx.packageName) continue
            if (pkg == "com.android.settings") continue
            if (!seen.add(pkg)) continue
            var kind = kinds[pkg] ?: IosKind.NONE
            if (kind == IosKind.NONE) kind = heuristicKind(pkg)
            val label = iosLabel(kind, ri.loadLabel(pm).toString())
            out.add(AppEntry(pkg, ri.activityInfo.name, label, kind))
        }
        out.sortWith(compareBy<AppEntry> { priority(it.kind) }.thenBy { it.label.lowercase() })
        return out
    }

    fun defaultDock(apps: List<AppEntry>): List<String> {
        val wanted = listOf(IosKind.PHONE, IosKind.MESSAGES, IosKind.BROWSER, IosKind.CAMERA)
        val out = ArrayList<String>()
        for (k in wanted) {
            val app = apps.firstOrNull { it.kind == k }
            if (app != null) out.add(app.pkg)
        }
        var i = 0
        while (out.size < 4 && i < apps.size) {
            if (!out.contains(apps[i].pkg)) out.add(apps[i].pkg)
            i++
        }
        return out.take(4)
    }
}

object IconFactory {
    private val cache = HashMap<String, Bitmap>()

    fun iconFor(ctx: Context, app: AppEntry, sizePx: Int): Bitmap {
        val key = app.pkg + "@" + sizePx
        cache[key]?.let { return it }
        val bmp = if (app.kind != IosKind.NONE) {
            drawIosIcon(app.kind, sizePx)
        } else {
            try {
                val d = ctx.packageManager.getApplicationIcon(app.pkg)
                drawableToSquircle(d, sizePx)
            } catch (e: Exception) {
                letterIcon(app.label, sizePx)
            }
        }
        cache[key] = bmp
        return bmp
    }

    fun settingsIcon(sizePx: Int): Bitmap = drawIosIcon(IosKind.SETTINGS, sizePx)

    fun folderIcon(ctx: Context, apps: List<AppEntry>, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(110, 40, 40, 50)
        val r = sizePx * 0.22f
        canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), r, r, p)
        val cell = sizePx / 3f
        val mini = (cell * 0.72f).toInt()
        val pad = (cell - mini) / 2f
        for ((idx, app) in apps.take(9).withIndex()) {
            val col = idx % 3
            val row = idx / 3
            val icon = iconFor(ctx, app, mini)
            canvas.drawBitmap(icon, col * cell + pad, row * cell + pad, Paint(Paint.ANTI_ALIAS_FLAG))
        }
        return bmp
    }

    private fun drawableToSquircle(d: Drawable, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val path = squirclePath(sizePx.toFloat())
        canvas.clipPath(path)
        // White backing so transparent icons still look like iOS tiles.
        canvas.drawColor(Color.WHITE)
        d.setBounds(0, 0, sizePx, sizePx)
        d.draw(canvas)
        return bmp
    }

    private fun letterIcon(label: String, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.clipPath(squirclePath(sizePx.toFloat()))
        canvas.drawColor(Color.rgb(0, 122, 255))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.WHITE
        p.textSize = sizePx * 0.5f
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        val ch = if (label.isEmpty()) "?" else label.substring(0, 1).uppercase()
        canvas.drawText(ch, sizePx / 2f, sizePx / 2f - (p.descent() + p.ascent()) / 2f, p)
        return bmp
    }

    fun squirclePath(size: Float): Path {
        val r = size * 0.2237f // close to iOS continuous corner look
        val path = Path()
        path.addRoundRect(RectF(0f, 0f, size, size), r, r, Path.Direction.CW)
        return path
    }

    /** Programmatically drawn iOS-style icons. No Apple assets are used. */
    fun drawIosIcon(kind: IosKind, sizePx: Int): Bitmap {
        val s = sizePx.toFloat()
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.clipPath(squirclePath(s))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        fun gradient(top: Int, bottom: Int) {
            p.shader = LinearGradient(0f, 0f, 0f, s, top, bottom, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, s, s, p)
            p.shader = null
        }
        fun glyph(text: String, color: Int, frac: Float) {
            p.color = color
            p.textSize = s * frac
            p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = Paint.Align.CENTER
            c.drawText(text, s / 2f, s / 2f - (p.descent() + p.ascent()) / 2f, p)
        }

        when (kind) {
            IosKind.PHONE -> {
                gradient(Color.rgb(101, 212, 110), Color.rgb(30, 190, 60))
                glyph("☎", Color.WHITE, 0.62f)
            }
            IosKind.MESSAGES -> {
                gradient(Color.rgb(101, 212, 110), Color.rgb(20, 180, 55))
                p.color = Color.WHITE
                c.drawRoundRect(RectF(s * 0.16f, s * 0.20f, s * 0.84f, s * 0.68f), s * 0.24f, s * 0.24f, p)
                val tail = Path()
                tail.moveTo(s * 0.30f, s * 0.62f)
                tail.lineTo(s * 0.26f, s * 0.84f)
                tail.lineTo(s * 0.52f, s * 0.66f)
                tail.close()
                c.drawPath(tail, p)
            }
            IosKind.CAMERA -> {
                gradient(Color.rgb(245, 245, 247), Color.rgb(180, 182, 190))
                p.color = Color.rgb(60, 60, 67)
                c.drawRoundRect(RectF(s * 0.14f, s * 0.30f, s * 0.86f, s * 0.74f), s * 0.08f, s * 0.08f, p)
                c.drawRoundRect(RectF(s * 0.38f, s * 0.22f, s * 0.62f, s * 0.32f), s * 0.04f, s * 0.04f, p)
                p.color = Color.rgb(20, 20, 25)
                c.drawCircle(s / 2f, s * 0.52f, s * 0.17f, p)
                p.color = Color.rgb(90, 140, 220)
                c.drawCircle(s / 2f, s * 0.52f, s * 0.10f, p)
                p.color = Color.WHITE
                c.drawCircle(s * 0.54f, s * 0.47f, s * 0.035f, p)
            }
            IosKind.SETTINGS -> {
                gradient(Color.rgb(230, 230, 235), Color.rgb(165, 168, 178))
                p.color = Color.rgb(110, 112, 122)
                for (i in 0 until 8) {
                    c.save()
                    c.rotate(i * 45f, s / 2f, s / 2f)
                    c.drawRoundRect(
                        RectF(s * 0.44f, s * 0.10f, s * 0.56f, s * 0.30f),
                        s * 0.04f, s * 0.04f, p
                    )
                    c.restore()
                }
                c.drawCircle(s / 2f, s / 2f, s * 0.30f, p)
                p.color = Color.rgb(215, 217, 224)
                c.drawCircle(s / 2f, s / 2f, s * 0.15f, p)
            }
            IosKind.CLOCK -> {
                c.drawColor(Color.BLACK)
                p.color = Color.WHITE
                c.drawCircle(s / 2f, s / 2f, s * 0.42f, p)
                p.color = Color.BLACK
                p.strokeWidth = s * 0.025f
                p.style = Paint.Style.STROKE
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0)
                    val r1 = s * 0.34f
                    val r2 = s * 0.39f
                    c.drawLine(
                        s / 2f + (sin(a) * r1).toFloat(), s / 2f - (cos(a) * r1).toFloat(),
                        s / 2f + (sin(a) * r2).toFloat(), s / 2f - (cos(a) * r2).toFloat(), p
                    )
                }
                val cal = Calendar.getInstance()
                val hour = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f
                val minute = cal.get(Calendar.MINUTE).toFloat()
                p.strokeCap = Paint.Cap.ROUND
                p.strokeWidth = s * 0.045f
                var a = Math.toRadians(hour * 30.0)
                c.drawLine(s / 2f, s / 2f,
                    s / 2f + (sin(a) * s * 0.22f).toFloat(),
                    s / 2f - (cos(a) * s * 0.22f).toFloat(), p)
                p.strokeWidth = s * 0.035f
                a = Math.toRadians(minute * 6.0)
                c.drawLine(s / 2f, s / 2f,
                    s / 2f + (sin(a) * s * 0.32f).toFloat(),
                    s / 2f - (cos(a) * s * 0.32f).toFloat(), p)
                p.style = Paint.Style.FILL
                p.color = Color.rgb(255, 149, 0)
                c.drawCircle(s / 2f, s / 2f, s * 0.035f, p)
            }
            IosKind.PHOTOS -> {
                c.drawColor(Color.WHITE)
                val colors = intArrayOf(
                    Color.rgb(255, 204, 0), Color.rgb(255, 149, 0), Color.rgb(255, 59, 48),
                    Color.rgb(255, 45, 146), Color.rgb(175, 82, 222), Color.rgb(0, 122, 255),
                    Color.rgb(90, 200, 250), Color.rgb(52, 199, 89)
                )
                for (i in colors.indices) {
                    c.save()
                    c.translate(s / 2f, s / 2f)
                    c.rotate(i * 45f)
                    p.color = colors[i]
                    p.alpha = 200
                    c.drawOval(RectF(-s * 0.09f, -s * 0.38f, s * 0.09f, -s * 0.06f), p)
                    c.restore()
                }
                p.alpha = 255
            }
            IosKind.CALENDAR -> {
                c.drawColor(Color.WHITE)
                val cal = Calendar.getInstance()
                val days = arrayOf("SUNDAY", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY")
                p.color = Color.rgb(255, 59, 48)
                p.textSize = s * 0.15f
                p.typeface = Typeface.DEFAULT_BOLD
                p.textAlign = Paint.Align.CENTER
                c.drawText(days[cal.get(Calendar.DAY_OF_WEEK) - 1], s / 2f, s * 0.30f, p)
                p.color = Color.BLACK
                p.textSize = s * 0.52f
                p.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                c.drawText(cal.get(Calendar.DAY_OF_MONTH).toString(), s / 2f, s * 0.86f, p)
            }
            IosKind.MAPS -> {
                gradient(Color.rgb(190, 235, 170), Color.rgb(140, 220, 160))
                p.color = Color.rgb(120, 200, 250)
                val river = Path()
                river.moveTo(0f, s * 0.75f)
                river.cubicTo(s * 0.3f, s * 0.55f, s * 0.55f, s * 0.9f, s, s * 0.65f)
                river.lineTo(s, s)
                river.lineTo(0f, s)
                river.close()
                c.drawPath(river, p)
                p.color = Color.WHITE
                p.style = Paint.Style.STROKE
                p.strokeWidth = s * 0.09f
                c.drawLine(s * 0.1f, 0f, s * 0.55f, s, p)
                c.drawLine(0f, s * 0.45f, s, s * 0.30f, p)
                p.style = Paint.Style.FILL
                p.color = Color.rgb(255, 59, 48)
                c.drawCircle(s * 0.62f, s * 0.38f, s * 0.14f, p)
                val pin = Path()
                pin.moveTo(s * 0.52f, s * 0.46f)
                pin.lineTo(s * 0.72f, s * 0.46f)
                pin.lineTo(s * 0.62f, s * 0.66f)
                pin.close()
                c.drawPath(pin, p)
                p.color = Color.WHITE
                c.drawCircle(s * 0.62f, s * 0.38f, s * 0.06f, p)
            }
            IosKind.MUSIC -> {
                c.drawColor(Color.WHITE)
                glyph("♪", Color.rgb(252, 60, 68), 0.72f)
            }
            IosKind.WEATHER -> {
                gradient(Color.rgb(60, 140, 250), Color.rgb(30, 90, 220))
                p.color = Color.rgb(255, 204, 0)
                c.drawCircle(s * 0.38f, s * 0.36f, s * 0.17f, p)
                p.color = Color.WHITE
                c.drawCircle(s * 0.42f, s * 0.62f, s * 0.17f, p)
                c.drawCircle(s * 0.62f, s * 0.56f, s * 0.21f, p)
                c.drawRoundRect(RectF(s * 0.28f, s * 0.58f, s * 0.82f, s * 0.78f), s * 0.10f, s * 0.10f, p)
            }
            IosKind.NOTES -> {
                c.drawColor(Color.WHITE)
                p.color = Color.rgb(255, 204, 0)
                c.drawRect(0f, 0f, s, s * 0.30f, p)
                p.color = Color.rgb(200, 200, 205)
                for (i in 0 until 3) {
                    val y = s * (0.48f + i * 0.17f)
                    c.drawRoundRect(RectF(s * 0.18f, y, s * 0.82f, y + s * 0.045f), s * 0.02f, s * 0.02f, p)
                }
            }
            IosKind.FILES -> {
                c.drawColor(Color.WHITE)
                p.color = Color.rgb(0, 122, 255)
                val folder = Path()
                folder.moveTo(s * 0.14f, s * 0.30f)
                folder.lineTo(s * 0.42f, s * 0.30f)
                folder.lineTo(s * 0.52f, s * 0.42f)
                folder.lineTo(s * 0.86f, s * 0.42f)
                folder.lineTo(s * 0.86f, s * 0.76f)
                folder.lineTo(s * 0.14f, s * 0.76f)
                folder.close()
                c.drawPath(folder, p)
                p.color = Color.rgb(90, 170, 255)
                c.drawRoundRect(RectF(s * 0.14f, s * 0.46f, s * 0.86f, s * 0.76f), s * 0.03f, s * 0.03f, p)
            }
            IosKind.BROWSER -> {
                c.drawColor(Color.WHITE)
                p.color = Color.rgb(0, 122, 255)
                p.style = Paint.Style.STROKE
                p.strokeWidth = s * 0.045f
                c.drawCircle(s / 2f, s / 2f, s * 0.36f, p)
                p.style = Paint.Style.FILL
                val needle1 = Path()
                needle1.moveTo(s * 0.66f, s * 0.34f)
                needle1.lineTo(s * 0.56f, s * 0.56f)
                needle1.lineTo(s * 0.44f, s * 0.44f)
                needle1.close()
                p.color = Color.rgb(255, 59, 48)
                c.drawPath(needle1, p)
                val needle2 = Path()
                needle2.moveTo(s * 0.34f, s * 0.66f)
                needle2.lineTo(s * 0.44f, s * 0.44f)
                needle2.lineTo(s * 0.56f, s * 0.56f)
                needle2.close()
                p.color = Color.rgb(200, 200, 205)
                c.drawPath(needle2, p)
            }
            IosKind.NONE -> {
                gradient(Color.rgb(0, 122, 255), Color.rgb(90, 200, 250))
            }
        }
        return bmp
    }
}

/** Saved wallpaper if the user picked one, else system wallpaper, else a gradient. */
fun wallpaperDrawable(ctx: Context): Drawable {
    val file = Prefs.wallpaperFile(ctx)
    if (file.exists()) {
        try {
            val bmp = BitmapFactory.decodeFile(file.absolutePath)
            if (bmp != null) return BitmapDrawable(ctx.resources, bmp)
        } catch (e: Exception) { }
    }
    try {
        val sys = WallpaperManager.getInstance(ctx).drawable
        if (sys != null) return sys
    } catch (e: Exception) { }
    val g = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(48, 32, 110), Color.rgb(10, 90, 200), Color.rgb(200, 60, 140))
    )
    return g
}

fun gradientWallpaperBitmap(w: Int, h: Int, colors: IntArray): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint()
    p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), colors, null, Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    // Soft glow circles for an iOS-wallpaper feel (original artwork).
    val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    glow.color = Color.argb(70, 255, 255, 255)
    c.drawCircle(w * 0.25f, h * 0.28f, min(w, h) * 0.45f, glow)
    glow.color = Color.argb(50, 255, 180, 220)
    c.drawCircle(w * 0.85f, h * 0.72f, min(w, h) * 0.5f, glow)
    return bmp
}
