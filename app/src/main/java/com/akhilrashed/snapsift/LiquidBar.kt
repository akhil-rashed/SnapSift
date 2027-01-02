package com.akhilrashed.snapsift
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.sqrt

// Tab/action bar with a glass blob that stretches between items and can be dragged.
// live = switch while dragging (tabs); otherwise the item runs when the finger lifts (actions).
class LiquidBar(c: Context, private val items: List<Pair<Int, String>>, private val vertical: Boolean, private var selected: Int,
  private val ink: Int, private val accent: Int, face: Typeface, private val live: Boolean, private val calm: Boolean,
  private val pick: (Int, Boolean) -> Unit) : View(c) {
  private val d = resources.displayMetrics.density
  private val icons = items.map { (res, _) -> if (res == 0) null else c.getDrawable(res)!!.mutate() }
  private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = (if (vertical) 15f else 11f) * resources.displayMetrics.scaledDensity }
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  // blob leading and trailing ends, each on its own spring
  private var a = 0f; private var av = 0f; private var b = 0f; private var bv = 0f
  private var finger: Float? = null; private var shown = 0f; private var last = 0L; private var placed = false; private var first = true
  var gap = 0f
  private val length get() = (if (vertical) height else width) - 12 * d
  private val cell get() = (length - gap) / items.size
  private fun center(i: Int) = cell * (i + .5f) + if (i == items.size - 1) gap else 0f

  init { contentDescription = items.joinToString { it.second } }
  fun choose(i: Int) { selected = i; invalidate() }

  override fun onMeasure(w: Int, h: Int) {
    val height = if (vertical) (items.size * 48 + 12) * d else 70 * d
    setMeasuredDimension(MeasureSpec.getSize(w), height.toInt())
  }
  private fun spring(x: Float, v: Float, to: Float, k: Float, dt: Float): Pair<Float, Float> {
    val nv = v + ((to - x) * k - v * 1.45f * sqrt(k)) * dt
    return Pair(x + nv * dt, nv)
  }
  private fun content(g: Canvas, color: Int) {
    text.color = color
    items.forEachIndexed { i, (_, name) ->
      val icon = icons[i]; icon?.setTint(color)
      val mid = 6 * d + center(i); val s = (11 * d).toInt()
      if (vertical) {
        val baseline = mid - (text.ascent() + text.descent()) / 2
        if (icon == null) { text.textAlign = Paint.Align.CENTER; g.drawText(name, width / 2f, baseline, text) }
        else { icon.setBounds((22 * d).toInt(), mid.toInt() - s, (22 * d).toInt() + 2 * s, mid.toInt() + s); icon.draw(g)
          text.textAlign = Paint.Align.LEFT; g.drawText(name, 58 * d, baseline, text) }
      } else {
        val half = (13 * d).toInt(); val y = height / 2
        icon?.setBounds(mid.toInt() - half, y - half, mid.toInt() + half, y + half); icon?.draw(g)
      }
    }
  }
  override fun onDraw(g: Canvas) {
    val now = System.nanoTime(); val dt = ((now - last) / 1e9f).coerceIn(0f, .032f); last = now
    val touch = finger; val active = touch != null || selected >= 0
    val target = touch ?: center(maxOf(selected, 0))
    if (!placed && active) { a = target - cell / 2; b = target + cell / 2; av = 0f; bv = 0f; placed = true; if (selected < 0) shown = .4f }
    if (calm) { a = target - cell / 2; b = target + cell / 2; shown = if (active) 1f else 0f }
    else {
      val forward = target > (a + b) / 2
      repeat(4) {
        spring(a, av, target - cell / 2, if (forward) 130f else 440f, dt / 4).let { a = it.first; av = it.second }
        spring(b, bv, target + cell / 2, if (forward) 440f else 130f, dt / 4).let { b = it.first; bv = it.second }
      }
      shown += ((if (active) 1f else 0f) - shown) * minOf(1f, dt * 12)
    }
    content(g, ink)
    if (shown > .02f) {
      val len = maxOf(b - a, cell * .7f); val stretch = maxOf(0f, len / cell - 1)
      val cross = (if (vertical) width else height).toFloat()
      val size = cross - 14 * d - minOf(stretch * 12, 14f) * d + (if (touch != null) 10 * d else 0f)
      val from = 6 * d + a; val side = (cross - size) / 2
      val box = if (vertical) RectF(side, from, side + size, from + len) else RectF(from, side, from + len, side + size)
      val r = minOf(box.width(), box.height()) / 2
      val alpha = (shown * 255).toInt().coerceIn(0, 255)
      val shape = Path().apply { addRoundRect(box, r, r, Path.Direction.CW) }
      paint.style = Paint.Style.FILL; paint.shader = null
      paint.color = accent and 0x00FFFFFF or ((alpha / 7) shl 24); paint.setShadowLayer(12 * d, 0f, 4 * d, (alpha / 6) shl 24)
      g.drawPath(shape, paint); paint.clearShadowLayer()
      paint.color = Color.BLACK; paint.alpha = alpha
      paint.shader = LinearGradient(box.left, box.top, box.right, box.bottom, intArrayOf(0x90FFFFFF.toInt(), 0x18FFFFFF, 0x10FFFFFF, 0x70FFFFFF), floatArrayOf(0f, .4f, .65f, 1f), Shader.TileMode.CLAMP)
      g.drawPath(shape, paint)
      g.save(); g.clipPath(shape); content(g, accent); g.restore()
      // coloured rim like light bending through a lens, then a highlight
      paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f * d
      paint.shader = LinearGradient(box.left, 0f, box.right, 0f, intArrayOf(0xAA44FFFF.toInt(), 0xEEFFFFFF.toInt(), 0xAAFF55AA.toInt()), null, Shader.TileMode.CLAMP)
      g.drawRoundRect(box, r, r, paint)
      paint.shader = null; paint.style = Paint.Style.FILL; paint.color = 0xFFFFFF or ((alpha / 2) shl 24)
      g.drawRoundRect(RectF(box.left + box.width() * .22f, box.top + 3 * d, box.right - box.width() * .45f, box.top + 7 * d), 4 * d, 4 * d, paint)
    }
    val moving = abs(av) > 2 || abs(bv) > 2 || abs((a + b) / 2 - target) > 1 || abs(shown - (if (active) 1f else 0f)) > .02f
    if (moving && !calm) postInvalidateOnAnimation()
    if (!active && shown <= .02f) placed = false
  }
  override fun onTouchEvent(e: MotionEvent): Boolean {
    val at = (if (vertical) e.y else e.x) - 6 * d
    val n = items.size
    val index = if (gap > 0 && at > cell * (n - 1) + gap / 2) n - 1 else (at / cell).toInt().coerceIn(0, if (gap > 0) n - 2 else n - 1)
    when (e.actionMasked) {
      MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { parent.requestDisallowInterceptTouchEvent(true); first = true; last = System.nanoTime() }
        finger = at.coerceIn(cell / 2, length - cell / 2)
        if (live && index != selected) { selected = index; pick(index, first); first = false }
      }
      MotionEvent.ACTION_UP -> {
        finger = null; invalidate()
        if (!live && e.x >= 0 && e.x <= width && e.y >= -20 * d && e.y <= height + 20 * d) { performClick(); pick(index, true) }
      }
      MotionEvent.ACTION_CANCEL -> finger = null
    }
    invalidate(); return true
  }
  override fun performClick(): Boolean { super.performClick(); return true }
}
