package com.akhilrashed.snapsift
import android.content.Context
import android.graphics.*
import android.view.*
import kotlin.math.hypot

// Four free corners give normal and perspective cropping
class CropView(c: Context, var bmp: Bitmap, accent: Int) : View(c) {
  private val original = bmp
  private var ratio = 0f
  private val d = resources.displayMetrics.density
  private val p = FloatArray(8) // corners in bitmap pixels: TL, TR, BR, BL
  private val img = RectF(); private var grab = listOf<Int>(); private var lx = 0f; private var ly = 0f
  private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; color = accent }
  private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
  private val shade = Paint().apply { color = 0x99000000.toInt() }
  init { corners() }
  private fun corners() { floatArrayOf(0f, 0f, bmp.width.toFloat(), 0f, bmp.width.toFloat(), bmp.height.toFloat(), 0f, bmp.height.toFloat()).copyInto(p) }
  private fun place() {
    val pad = 24 * d; val s = minOf((width - 2 * pad) / bmp.width, (height - 2 * pad) / bmp.height)
    val w = bmp.width * s; val h = bmp.height * s
    img.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
  }
  private fun sx(i: Int) = img.left + p[i * 2] * img.width() / bmp.width
  private fun sy(i: Int) = img.top + p[i * 2 + 1] * img.height() / bmp.height
  override fun onDraw(g: Canvas) {
    place(); g.drawBitmap(bmp, null, img, null)
    val q = Path().apply { moveTo(sx(0), sy(0)); for (i in 1..3) lineTo(sx(i), sy(i)); close() }
    g.drawPath(Path(q).apply { addRect(img, Path.Direction.CW); fillType = Path.FillType.EVEN_ODD }, shade)
    g.drawPath(q, line)
    for (i in 0..3) { val j = (i + 1) % 4; g.drawCircle(sx(i), sy(i), 9 * d, dot); g.drawCircle(sx(i), sy(i), 9 * d, line); g.drawCircle((sx(i) + sx(j)) / 2, (sy(i) + sy(j)) / 2, 5 * d, dot) }
  }
  private fun convex(a: FloatArray) = (0..3).all { i -> val j = (i + 1) % 4; val k = (i + 2) % 4
    (a[j * 2] - a[i * 2]) * (a[k * 2 + 1] - a[j * 2 + 1]) - (a[j * 2 + 1] - a[i * 2 + 1]) * (a[k * 2] - a[j * 2]) > 0 }
  override fun onTouchEvent(e: MotionEvent): Boolean {
    if (e.actionMasked == MotionEvent.ACTION_DOWN) {
      val near = 30 * d
      val corner = (0..3).minByOrNull { hypot(e.x - sx(it), e.y - sy(it)) }!!
      val edge = (0..3).minByOrNull { val j = (it + 1) % 4; hypot(e.x - (sx(it) + sx(j)) / 2, e.y - (sy(it) + sy(j)) / 2) }!!
      grab = if (hypot(e.x - sx(corner), e.y - sy(corner)) < near) listOf(corner)
        else if (hypot(e.x - (sx(edge) + sx((edge + 1) % 4)) / 2, e.y - (sy(edge) + sy((edge + 1) % 4)) / 2) < near) listOf(edge, (edge + 1) % 4)
        else listOf(0, 1, 2, 3)
    } else if (e.actionMasked == MotionEvent.ACTION_MOVE && ratio > 0 && grab.size < 4) {
      resize((e.x - img.left) * bmp.width / img.width(), (e.y - img.top) * bmp.height / img.height()); invalidate()
    } else if (e.actionMasked == MotionEvent.ACTION_MOVE) {
      var dx = (e.x - lx) * bmp.width / img.width(); var dy = (e.y - ly) * bmp.height / img.height()
      grab.forEach { dx = dx.coerceIn(-p[it * 2], bmp.width - p[it * 2]); dy = dy.coerceIn(-p[it * 2 + 1], bmp.height - p[it * 2 + 1]) }
      val next = p.copyOf(); grab.forEach { next[it * 2] += dx; next[it * 2 + 1] += dy }
      if (convex(next)) next.copyInto(p)
      invalidate()
    }
    lx = e.x; ly = e.y; return true
  }
  private fun len(a: Int, b: Int) = hypot(p[a * 2] - p[b * 2], p[a * 2 + 1] - p[b * 2 + 1])
  fun result(): Bitmap {
    val w = maxOf(len(0, 1), len(3, 2)).toInt().coerceIn(20, 4096); val h = maxOf(len(0, 3), len(1, 2)).toInt().coerceIn(20, 4096)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val m = Matrix().apply { setPolyToPoly(p, 0, floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat()), 0, 4) }
    Canvas(out).drawBitmap(bmp, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    return out
  }
  fun aspect(r: Float) {
    corners(); ratio = if (r < 0) bmp.width.toFloat() / bmp.height else r
    if (ratio > 0) { val w = minOf(bmp.width.toFloat(), bmp.height * ratio); box((bmp.width - w) / 2, (bmp.height - w / ratio) / 2, w, w / ratio) }
    invalidate()
  }
  private fun box(x: Float, y: Float, w: Float, h: Float) { floatArrayOf(x, y, x + w, y, x + w, y + h, x, y + h).copyInto(p) }
  // Resize with the ratio locked; the opposite corner or edge stays put
  private fun resize(x: Float, y: Float) {
    val bw = bmp.width.toFloat(); val bh = bmp.height.toFloat()
    if (grab.size == 1) {
      val i = grab[0]; val o = (i + 2) % 4; val ax = p[o * 2]; val ay = p[o * 2 + 1]
      val left = i == 0 || i == 3; val top = i < 2
      val room = minOf(if (left) ax else bw - ax, (if (top) ay else bh - ay) * ratio)
      val w = maxOf(if (left) ax - x else x - ax, (if (top) ay - y else y - ay) * ratio).coerceAtLeast(40f).coerceAtMost(room)
      box(if (left) ax - w else ax, if (top) ay - w / ratio else ay, w, w / ratio)
    } else {
      val cx = (p[0] + p[4]) / 2; val cy = (p[1] + p[5]) / 2
      if (grab[0] == 0 || grab[0] == 2) {
        val top = grab[0] == 0; val ay = if (top) p[5] else p[1]
        val room = minOf(if (top) ay else bh - ay, 2 * minOf(cx, bw - cx) / ratio)
        val h = (if (top) ay - y else y - ay).coerceAtLeast(40f).coerceAtMost(room)
        box(cx - h * ratio / 2, if (top) ay - h else ay, h * ratio, h)
      } else {
        val left = grab[0] == 3; val ax = if (left) p[4] else p[0]
        val room = minOf(if (left) ax else bw - ax, 2 * minOf(cy, bh - cy) * ratio)
        val w = (if (left) ax - x else x - ax).coerceAtLeast(40f).coerceAtMost(room)
        box(if (left) ax - w else ax, cy - w / ratio / 2, w, w / ratio)
      }
    }
  }
  fun crop() { bmp = result(); ratio = 0f; corners(); invalidate() }
  fun rotate() { ratio = 0f; bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(90f) }, true); corners(); invalidate() }
  fun reset() { ratio = 0f; bmp = original; corners(); invalidate() }
}
