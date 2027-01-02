package com.akhilrashed.snapsift
import android.app.*
import android.appwidget.*
import android.content.*
import android.graphics.*
import android.provider.MediaStore.Images.Media
import android.util.Size
import android.widget.RemoteViews
import androidx.work.*

private val rules = linkedMapOf(
  "Receipts" to "receipt|invoice|total|paid|amount|trxid|txnid|৳",
  "OTPs" to "\\botp\\b|verification code|one.?time|security code",
  "Calls" to "incoming|calling|ringing|decline|missed call|video call|voice call",
  "Chats" to "active now|type a message|\\bmessage\\.\\.\\.|\\bseen\\b|\\btyping\\b|messenger|whatsapp",
  "Memes" to "\\bpov\\b|nobody:|\\blol\\b|meme",
  "Links" to "https?://|www\\.")
val TAGS = rules.keys.toList() + "Notes"
fun tagsOf(s: String) = rules.filter { Regex(it.value, RegexOption.IGNORE_CASE).containsMatchIn(s) }.keys.toList().ifEmpty { listOf("Notes") }
private fun lines(s: String) = s.lines().map { it.trim() }.filter { l -> l.count { it.isLetter() } >= 3 }
private fun has(s: String, p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(s)
private fun find(s: String, p: String) = Regex(p, RegexOption.IGNORE_CASE).findAll(s).map { it.value.trim() }.distinct().take(5).joinToString(", ")
private const val PHONE = "\\+?\\d[\\d \\-]{8,}\\d"
private fun who(s: String) = lines(s).firstOrNull { it.length in 2..40 && it.none { ch -> ch.isDigit() } &&
  !has(it, "call|ringing|incoming|decline|accept|message|active|whatsapp|messenger|video|voice|mobile|swipe|encrypted|today|seen") }
fun detailTags(s: String): List<String> = (tagsOf(s).map { it.lowercase() } + linkedMapOf("video" to "video", "incoming" to "incoming", "missed" to "missed",
  "messenger" to "messenger|active now", "whatsapp" to "whatsapp", "instagram" to "instagram|followers|reels", "facebook" to "facebook",
  "youtube" to "youtube|subscribe", "contact" to PHONE, "bangladesh" to "\\+880|৳|bkash|nagad", "banglish" to "\\b(ami|tumi|kno|korte|koi|bhai|accha|ki)\\b")
  .filter { has(s, it.value) }.keys).distinct()
private fun callType(s: String) = (if (has(s, "missed")) "Missed " else if (has(s, "incoming|decline|ringing")) "Incoming " else "") + (if (has(s, "video")) "video call" else "voice call")
fun titleOf(s: String, chat: org.json.JSONObject?): String {
  val t = tagsOf(s); val name = who(s)
  return when {
    "Calls" in t -> callType(s).replaceFirstChar { it.uppercase() } + (name?.let { " from $it" } ?: "")
    "Chats" in t && chat?.optBoolean("list") == true -> "Chat list"
    "Chats" in t -> chat?.optString("name")?.takeIf { it.isNotEmpty() }?.let { "Conversation with $it" } ?: "Conversation"
    "OTPs" in t -> "Verification code"
    "Receipts" in t -> "Receipt" + (name?.let { " · $it" } ?: "")
    else -> lines(s).firstOrNull { it.length in 6..50 } ?: "Screenshot"
  }
}
fun describe(s: String): String {
  if (s.isBlank()) return "No readable text found in this screenshot."
  val t = tagsOf(s); val out = StringBuilder()
  fun add(k: String, v: String) { if (v.isNotEmpty()) out.append("$k: $v\n") }
  if ("Calls" in t) { out.append("This screen shows a ${callType(s).lowercase()}.\n"); add("Caller", who(s) ?: ""); add("Options on screen", find(s, "decline|accept|answer|message|mute|speaker")) }
  if ("OTPs" in t) add("Code", otp(s) ?: "")
  if ("Receipts" in t) add("Transaction ID", find(s, "(trxid|txnid)\\W*\\w+"))
  add("Phone numbers", find(s, PHONE)); add("Amounts", find(s, "(৳|tk\\.?|\\$) ?\\d[\\d,.]*"))
  add("Times on screen", find(s, "\\b\\d{1,2}:\\d{2}( ?[ap]m)?")); add("Links", find(s, "(https?://|www\\.)\\S+"))
  return out.toString().trim()
}
fun otp(s: String) = Regex("\\b\\d{4,8}\\b").findAll(s).map { it.value }.firstOrNull { !Regex("20[2-3]\\d").matches(it) }
fun dateOf(c: Context, id: Long): String = c.contentResolver.query(Scanner.uri(id), arrayOf(Media.DATE_ADDED), null, null, null)?.use {
  if (it.moveToFirst()) java.text.SimpleDateFormat("MMM d, yyyy • hh:mm a", java.util.Locale.US).format(java.util.Date(it.getLong(0) * 1000)) else "" } ?: ""

private fun open(c: Context, go: String, code: Int) = PendingIntent.getActivity(c, code,
  Intent(c, MainActivity::class.java).putExtra("go", go).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
  PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

fun notifyScan(c: Context, done: Int, total: Int) {
  if (!c.getSharedPreferences("s", 0).getBoolean("notify", true)) return
  val m = c.getSystemService(NotificationManager::class.java)
  m.createNotificationChannel(NotificationChannel("progress", "Analyzing", NotificationManager.IMPORTANCE_LOW))
  m.createNotificationChannel(NotificationChannel("done", "Analysis complete", NotificationManager.IMPORTANCE_DEFAULT))
  val end = done == total
  val n = Notification.Builder(c, if (end) "done" else "progress").setSmallIcon(R.drawable.logo)
    .setContentTitle(if (end) "Screenshots Analyzed" else "Analyzing Screenshots")
    .setContentText(if (end) "Screenshot analysis complete. Click here to search and find your screenshots quickly." else "$done of $total screenshots analyzed")
    .setContentIntent(open(c, "search", 1)).setAutoCancel(end).setOngoing(!end).setOnlyAlertOnce(true)
  if (end) { m.cancel(1); n.setStyle(Notification.BigTextStyle().bigText("Screenshot analysis complete. Click here to search and find your screenshots quickly.")) }
  else n.setProgress(total, done, false).setTimeoutAfter(120000)
  m.notify(if (end) 2 else 1, n.build())
}

private val widgets get() = listOf(RecentWidget::class.java, ScanWidget::class.java, HomeWidget::class.java, OtpWidget::class.java, TagsWidget::class.java, ShareWidget::class.java,
  LatestWidget::class.java, SearchWidget::class.java, StatsWidget::class.java, NoteWidget::class.java)
// Same fanned three-card stack as the home banner
private fun stack(c: Context, ids: List<Long>): Bitmap {
  val out = Bitmap.createBitmap(348, 348, Bitmap.Config.ARGB_8888); val g = Canvas(out); val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
  for (k in ids.indices.reversed()) {
    val t = try { c.contentResolver.loadThumbnail(Scanner.uri(ids[k]), Size(300, 500), null) } catch (e: Exception) { continue }
    val r = RectF((48 - k * 22) * 3f, 33f, (48 - k * 22) * 3f + 168, 315f)
    g.save(); g.rotate(10f - k * 11f, r.centerX(), r.centerY())
    paint.color = Color.WHITE; paint.setShadowLayer(12f, 0f, 6f, 0x55000000); g.drawRoundRect(r, 36f, 36f, paint); paint.clearShadowLayer()
    r.inset(6f, 6f); g.save(); g.clipPath(Path().apply { addRoundRect(r, 30f, 30f, Path.Direction.CW) })
    val s = maxOf(r.width() / t.width, r.height() / t.height)
    g.drawBitmap(t, null, RectF(r.centerX() - t.width * s / 2, r.centerY() - t.height * s / 2, r.centerX() + t.width * s / 2, r.centerY() + t.height * s / 2), paint)
    g.restore(); g.restore()
  }
  return out
}
private fun send(c: Context, type: Class<*>, action: String) = PendingIntent.getBroadcast(c, 0, Intent(c, type).setAction(action), PendingIntent.FLAG_IMMUTABLE)
private fun latestOtp(c: Context): String? { val a = Scanner.list(c); val idx = Scanner.index(c)
  return (0 until a.length()).map { idx.optString("${a.getJSONArray(it).getLong(0)}") }.filter { "OTPs" in tagsOf(it) }.firstNotNullOfOrNull { otp(it) } }
private fun recentCount(c: Context, ids: List<Long>, since: Long): Int {
  val known = ids.toHashSet(); var n = 0
  c.contentResolver.query(Media.EXTERNAL_CONTENT_URI, arrayOf(Media._ID), "${Media.DATE_ADDED} > ?", arrayOf("$since"), null)?.use { while (it.moveToNext()) if (it.getLong(0) in known) n++ }
  return n
}
private fun render(c: Context, type: Class<*>): RemoteViews {
  val layout = when (type) { RecentWidget::class.java -> R.layout.w_recent; ScanWidget::class.java -> R.layout.w_scan; OtpWidget::class.java -> R.layout.w_otp
    TagsWidget::class.java -> R.layout.w_tags; ShareWidget::class.java -> R.layout.w_share
    LatestWidget::class.java -> R.layout.w_latest; SearchWidget::class.java -> R.layout.w_search; StatsWidget::class.java -> R.layout.w_stats; NoteWidget::class.java -> R.layout.w_note; else -> R.layout.w_home }
  val v = RemoteViews(c.packageName, layout)
  try {
    val a = Scanner.list(c); val idx = Scanner.index(c)
    val ids = (0 until a.length()).map { a.getJSONArray(it).getLong(0) }
    when (type) {
      SearchWidget::class.java -> v.setOnClickPendingIntent(R.id.root, open(c, "search", 1))
      LatestWidget::class.java -> { ids.firstOrNull()?.let { v.setImageViewBitmap(R.id.shot, c.contentResolver.loadThumbnail(Scanner.uri(it), Size(400, 700), null)) }
        v.setOnClickPendingIntent(R.id.root, open(c, "latest", 3)) }
      StatsWidget::class.java -> { val day = System.currentTimeMillis() / 1000 - 86400
        v.setTextViewText(R.id.total, "${ids.size}")
        v.setTextViewText(R.id.more, "${recentCount(c, ids, day)} in last 24 hours\n${ids.count { idx.has("$it") }} analyzed")
        v.setOnClickPendingIntent(R.id.root, open(c, "home", 0)) }
      NoteWidget::class.java -> { val notes = c.getSharedPreferences("notes", 0); val id = ids.firstOrNull { !notes.getString("$it", "").isNullOrEmpty() }
        v.setTextViewText(R.id.note, id?.let { notes.getString("$it", "") } ?: "No personal notes yet")
        v.setOnClickPendingIntent(R.id.root, open(c, id?.let { "view:$it" } ?: "home", 4)) }
      ScanWidget::class.java -> v.setOnClickPendingIntent(R.id.root, send(c, type, "scan"))
      OtpWidget::class.java -> { v.setTextViewText(R.id.code, latestOtp(c) ?: "No code"); v.setOnClickPendingIntent(R.id.root, send(c, type, "copy")) }
      ShareWidget::class.java -> v.setOnClickPendingIntent(R.id.root, open(c, "share", 2))
      TagsWidget::class.java -> listOf("Receipts", "OTPs", "Calls", "Chats").forEachIndexed { i, t ->
        val id = listOf(R.id.t0, R.id.t1, R.id.t2, R.id.t3)[i]
        v.setTextViewText(id, "$t\n${ids.count { idx.has("$it") && t in tagsOf(idx.optString("$it")) }}")
        v.setOnClickPendingIntent(id, open(c, "tag:${t.lowercase()}", 10 + i)) }
      else -> {
        val read = ids.count { idx.has("$it") }
        v.setTextViewText(R.id.count, "${ids.size} screenshots")
        v.setTextViewText(R.id.status, if (read == ids.size) "All read and ready to search" else "$read of ${ids.size} analyzed")
        v.setImageViewBitmap(R.id.stack, stack(c, ids.take(3)))
        v.setOnClickPendingIntent(R.id.root, open(c, "home", 0))
        if (type == RecentWidget::class.java) v.setOnClickPendingIntent(R.id.search, open(c, "search", 1))
      }
    }
  } catch (e: Exception) { }
  return v
}
fun updateWidgets(c: Context) {
  val m = AppWidgetManager.getInstance(c)
  widgets.forEach { t -> val ids = m.getAppWidgetIds(ComponentName(c, t)); if (ids.isNotEmpty()) m.updateAppWidget(ids, render(c, t)) }
}
open class Widget : AppWidgetProvider() {
  override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { m.updateAppWidget(ids, render(c, javaClass)) }
  override fun onReceive(c: Context, i: Intent) {
    if (i.action == "scan") { WorkManager.getInstance(c).enqueueUniqueWork("now", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<ScanWorker>().build())
      android.widget.Toast.makeText(c, "Scanning for new screenshots", 0).show() }
    else if (i.action == "copy") latestOtp(c)?.let { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Code", it))
      android.widget.Toast.makeText(c, "Code copied", 0).show() }
    else super.onReceive(c, i)
  }
}
class RecentWidget : Widget()
class ScanWidget : Widget()
class HomeWidget : Widget()
class OtpWidget : Widget()
class TagsWidget : Widget()
class ShareWidget : Widget()
class LatestWidget : Widget()
class SearchWidget : Widget()
class StatsWidget : Widget()
class NoteWidget : Widget()
