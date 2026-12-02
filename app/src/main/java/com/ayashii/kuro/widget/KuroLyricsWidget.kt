package com.ayashii.kuro.widget

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ayashii.kuro.MainActivity
import com.ayashii.kuro.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val LW_PREFS = "kuro_lyrics_widget"
private const val LW_DEFAULT_ACCENT = 0xFF2A2B33.toInt()
private val lwScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Mode latar: 0 transparan, 1 hitam, 2 putih, 3 ikut warna sampul. */
internal fun lyricsWidgetBgMode(context: Context, id: Int): Int =
    context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).getInt("bg_$id", 0)

internal fun setLyricsWidgetBgMode(context: Context, id: Int, mode: Int) {
    context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).edit().putInt("bg_$id", mode).apply()
}

/** Dipanggil saat baris lirik aktif berganti: simpan 3 baris lalu gambar ulang semua widget lirik. */
fun pushLyricsWidget(context: Context, trackId: String?, thumbUrl: String?, prev: String, cur: String, next: String) {
    val app = context.applicationContext
    val p = app.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE)
    val trackChanged = p.getString("track", null) != trackId
    val edit = p.edit()
        .putString("track", trackId)
        .putString("prev", prev)
        .putString("cur", cur)
        .putString("next", next)
    if (trackChanged) edit.remove("accent")
    edit.apply()
    if (trackChanged) loadLyricsAccent(app, trackId, thumbUrl)
    renderAllLyricsWidgets(app)
}

private fun loadLyricsAccent(app: Context, trackId: String?, url: String?) {
    if (trackId == null || url.isNullOrBlank()) return
    lwScope.launch {
        try {
            val request = ImageRequest.Builder(app).data(url).allowHardware(false).size(128).build()
            val result = Coil.imageLoader(app).execute(request)
            val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return@launch
            val palette = Palette.from(bitmap).maximumColorCount(16).generate()
            val base = palette.getDarkMutedColor(palette.getMutedColor(palette.getDominantColor(LW_DEFAULT_ACCENT)))
            val accent = ColorUtils.blendARGB(base, Color.BLACK, 0.2f) or (0xFF shl 24)
            val p = app.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE)
            if (p.getString("track", null) == trackId) {
                p.edit().putInt("accent", accent).apply()
                renderAllLyricsWidgets(app)
            }
        } catch (_: Exception) {
        }
    }
}

internal fun renderAllLyricsWidgets(context: Context) {
    try {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, KuroLyricsWidgetProvider::class.java))
        ids.forEach { renderLyricsWidget(context, manager, it) }
    } catch (_: Exception) {
    }
}

internal fun renderLyricsWidget(context: Context, manager: AppWidgetManager, id: Int) {
    val p = context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE)
    val mode = p.getInt("bg_$id", 0)
    val accent = p.getInt("accent", LW_DEFAULT_ACCENT)
    val bgColor: Int
    val bgAlpha: Int
    when (mode) {
        1 -> { bgColor = Color.BLACK; bgAlpha = 240 }
        2 -> { bgColor = Color.WHITE; bgAlpha = 240 }
        3 -> { bgColor = accent; bgAlpha = 240 }
        else -> { bgColor = Color.WHITE; bgAlpha = 0 }
    }
    val lightBg = mode == 2
    val mainColor = if (lightBg) 0xFF1B1B1F.toInt() else Color.WHITE
    val dimColor = if (lightBg) 0x991B1B1F.toInt() else 0x99FFFFFF.toInt()

    var prev = p.getString("prev", "") ?: ""
    var cur = p.getString("cur", "") ?: ""
    var next = p.getString("next", "") ?: ""
    if (prev.isBlank() && cur.isBlank() && next.isBlank()) {
        cur = "Lirik akan tampil di sini"
        next = "saat lagu diputar"
    }

    val views = RemoteViews(context.packageName, R.layout.widget_kuro_lyrics)
    views.setTextViewText(R.id.lw_prev, if (prev.isBlank()) " " else prev)
    views.setTextViewText(R.id.lw_cur, if (cur.isBlank()) " " else cur)
    views.setTextViewText(R.id.lw_next, if (next.isBlank()) " " else next)
    views.setTextColor(R.id.lw_prev, dimColor)
    views.setTextColor(R.id.lw_cur, mainColor)
    views.setTextColor(R.id.lw_next, dimColor)
    views.setInt(R.id.lw_bg, "setColorFilter", bgColor)
    views.setInt(R.id.lw_bg, "setImageAlpha", bgAlpha)

    val open = Intent(context, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra(MainActivity.EXTRA_EXPAND_PLAYER, true)
    }
    views.setOnClickPendingIntent(
        R.id.lw_root,
        PendingIntent.getActivity(context, 2, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    )
    manager.updateAppWidget(id, views)
}

class KuroLyricsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { renderLyricsWidget(context, appWidgetManager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        renderLyricsWidget(context, appWidgetManager, appWidgetId)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val edit = context.getSharedPreferences(LW_PREFS, Context.MODE_PRIVATE).edit()
        appWidgetIds.forEach { edit.remove("bg_$it") }
        edit.apply()
    }
}

/** Layar pengaturan widget lirik: pilih latar. Bisa dibuka lagi lewat tekan-lama widget (Android 12+). */
class KuroLyricsWidgetConfigActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val items = arrayOf("Transparan", "Hitam", "Putih", "Ikut warna sampul")
        AlertDialog.Builder(this)
            .setTitle("Latar widget lirik")
            .setSingleChoiceItems(items, lyricsWidgetBgMode(this, widgetId)) { dialog, which ->
                setLyricsWidgetBgMode(this, widgetId, which)
                renderLyricsWidget(this, AppWidgetManager.getInstance(this), widgetId)
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                dialog.dismiss()
            }
            .setOnDismissListener { finish() }
            .show()
    }
}
