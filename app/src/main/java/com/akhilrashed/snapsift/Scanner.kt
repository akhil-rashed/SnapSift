package com.akhilrashed.snapsift
import android.content.*
import android.provider.MediaStore.Images.Media
import androidx.work.*
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.*
import java.io.File

object Scanner {
  private fun file(c: Context) = File(c.filesDir, "index4.json")
  fun chats(c: Context) = try { JSONObject(File(c.filesDir, "chats2.json").readText()) } catch (e: Exception) { JSONObject() }
  fun index(c: Context) = try { JSONObject(file(c).readText()) } catch (e: Exception) { JSONObject() }
  fun uri(id: Long) = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, id)

  // Returns [id, name, folder] of screenshots and app-saved images
  fun list(c: Context): JSONArray {
    val out = JSONArray()
    c.contentResolver.query(Media.EXTERNAL_CONTENT_URI, arrayOf(Media._ID, Media.DISPLAY_NAME, Media.RELATIVE_PATH),
      "${Media.RELATIVE_PATH} LIKE ? OR ${Media.DISPLAY_NAME} LIKE ? OR ${Media.RELATIVE_PATH} LIKE ?",
      arrayOf("%Screenshot%", "%Screenshot%", "Pictures/SnapSift/%"), "${Media.DATE_ADDED} DESC")?.use {
      while (it.moveToNext()) out.put(JSONArray().put(it.getLong(0)).put(it.getString(1)).put(it.getString(2)))
    }
    return out
  }

  // Header text is the person's name; bubbles hugging the right edge are yours
  private fun chatOf(res: com.google.mlkit.vision.text.Text, w: Int, h: Int): JSONObject {
    val blocks = res.textBlocks.filter { it.boundingBox != null }.sortedBy { it.boundingBox!!.top }
    if (Regex("requests|primary|search or ask meta ai", RegexOption.IGNORE_CASE).containsMatchIn(res.text)) return JSONObject().put("list", true)
    val head = blocks.firstOrNull { val b = it.boundingBox!!; val t = it.lines[0].text
      b.top > h * .035f && b.top < h * .16f && b.left < w * .6f && t.count { ch -> ch.isLetter() } >= 2 &&
      !Regex("^(active|online|last seen|typing|chats?$|messages?$|\\d)", RegexOption.IGNORE_CASE).containsMatchIn(t) }
    val name = head?.lines?.get(0)?.text?.trim() ?: ""
    val msgs = JSONArray()
    blocks.filter { val b = it.boundingBox!!; b.top > (head?.boundingBox?.bottom ?: (h * .08f).toInt()) && b.bottom < h * .92f }.forEach {
      val b = it.boundingBox!!
      if (!Regex("^(active|online|seen|delivered|sent|today|yesterday|\\d{1,2}:\\d{2})", RegexOption.IGNORE_CASE).containsMatchIn(it.text))
        msgs.put(JSONArray().put(b.right > w * .78f && b.left > w * .22f).put(it.text.replace("\n", " "))) }
    return JSONObject().put("name", name).put("msgs", msgs)
  }

  @Synchronized fun scan(c: Context, progress: (Int, Int) -> Unit) {
    val idx = index(c)
    val all = list(c)
    val fresh = (0 until all.length()).map { all.getJSONArray(it).getLong(0) }.filter { !idx.has("$it") }
    if (fresh.isEmpty()) { updateWidgets(c); return }
    val sides = chats(c)
    val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    progress(0, fresh.size); notifyScan(c, 0, fresh.size)
    fresh.forEachIndexed { i, id ->
      try {
        val bmp = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(c.contentResolver, uri(id))) { d, info, _ ->
          val k = minOf(1f, 3200f / maxOf(info.size.width, info.size.height))
          d.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt())
          d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE }
        val res = Tasks.await(ocr.process(InputImage.fromBitmap(bmp, 0)))
        idx.put("$id", res.text)
        sides.put("$id", chatOf(res, bmp.width, bmp.height))
      } catch (e: Exception) { }
      if (i % 10 == 9 || i == fresh.lastIndex) { file(c).writeText(idx.toString()); File(c.filesDir, "chats2.json").writeText(sides.toString()) }
      progress(i + 1, fresh.size); notifyScan(c, i + 1, fresh.size)
    }
    ocr.close(); updateWidgets(c)
  }
}

fun watch(c: Context, policy: ExistingWorkPolicy) {
  WorkManager.getInstance(c).enqueueUniqueWork("watch", policy, OneTimeWorkRequestBuilder<ScanWorker>().addTag("watch")
    .setConstraints(Constraints.Builder().addContentUriTrigger(Media.EXTERNAL_CONTENT_URI, true).build()).build())
}

class ScanWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
  override fun doWork(): Result {
    try { Scanner.scan(applicationContext) { _, _ -> } } catch (e: Exception) { return Result.retry() }
    // Re-arm the new-screenshot trigger, which fires only once
    if ("watch" in tags) watch(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
    return Result.success()
  }
}
