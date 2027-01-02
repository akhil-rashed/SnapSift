package com.akhilrashed.snapsift
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.sqrt

// Slider that follows the chosen navigation bar: stretching blob (Liquid), magnifying blob (Lens) or sliding pill (Classic)
class GlassSlider(c: Context, private val min: Int, private val max: Int, private var value: Int, private val style: String,
  private val accent: Int, private val card: Int, private val onChange: (Int) -> Unit) : View(c) {
  private val d = resources.displayMetrics.density
  private val slop = ViewConfiguration.get(c).scaledTouchSlop
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  private var at = -1f; private var speed = 0f; private var last = 0L
  private var downX = 0f; private var downY = 0f; private var dragging = false
  private val start get() = 34 * d
  private val span get() = width - 68 * d
  private fun target() = start + span * (value - min) / (max - min)
  override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (52 * d).toInt())
  private fun track(g: Canvas, x: Float) {
    val y = height / 2f
    paint.shader = null; paint.style = Paint.Style.FILL; paint.color = 0x55888888
    g.drawRoundRect(start, y - 3 * d, start + span, y + 3 * d, 3 * d, 3 * d, paint)
    paint.color = accent; g.drawRoundRect(start, y - 3 * d, x, y + 3 * d, 3 * d, 3 * d, paint)
    for (i in 0..8) g.drawCircle(start + span * i / 8, y + 11 * d, 1.5f * d, paint)
  }
  override fun onDraw(g: Canvas) {
    val now = System.nanoTime(); val dt = ((now - last) / 1e9f).coerceIn(0f, .032f); last = now
    val to = target()
    if (at < 0) at = to
    val k = if (style == "Classic") 260f else 420f; val damp = if (style == "Classic") 1.1f else 1.45f
    repeat(4) { speed += ((to - at) * k - speed * damp * sqrt(k)) * dt / 4; at += speed * dt / 4 }
    val y = height / 2f
    paint.shader = null; paint.style = Paint.Style.FILL; paint.color = card and 0x00FFFFFF or (0x99 shl 24)
    g.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), y, y, paint)
    paint.style = Paint.Style.STROKE; paint.strokeWidth = d; paint.color = 0x99FFFFFF.toInt()
    g.drawRoundRect(d / 2, d / 2, width - d / 2, height - d / 2, y, y, paint)
    track(g, at)
    val stretch = if (style == "Classic") 0f else minOf(abs(speed) * .02f, 20 * d)
    val half = 24 * d + stretch + (if (dragging && style != "Classic") 4 * d else 0f)
    val high = (if (dragging && style != "Classic") 22 else 19) * d - stretch * .2f
    val box = RectF(at - half, y - high, at + half, y + high)
    val shape = Path().apply { addRoundRect(box, high, high, Path.Direction.CW) }
    paint.style = Paint.Style.FILL; paint.color = card
    if (style == "Classic") { g.drawPath(shape, paint); paint.color = accent; g.drawCircle(at, y, 7 * d, paint) }
    else {
      g.save(); g.clipPath(shape)
      // opaque base, then the track again: magnified for the lens
      g.drawPath(shape, paint)
      if (style == "Lens") g.scale(1.35f, 2.4f, at, y)
      track(g, at); g.restore()
      paint.color = Color.BLACK
      paint.shader = LinearGradient(box.left, box.top, box.right, box.bottom, intArrayOf(0x80FFFFFF.toInt(), 0x10FFFFFF, 0x60FFFFFF), null, Shader.TileMode.CLAMP)
      g.drawPath(shape, paint)
      paint.style = Paint.Style.STROKE; paint.strokeWidth = (if (style == "Lens") 2.5f else 1.5f) * d
      paint.shader = LinearGradient(box.left, 0f, box.right, 0f, intArrayOf(0xAA44FFFF.toInt(), 0xEEFFFFFF.toInt(), 0xAAFF55AA.toInt()), null, Shader.TileMode.CLAMP)
      g.drawRoundRect(box, high, high, paint)
    }
    if (abs(to - at) > 1 || abs(speed) > 2) postInvalidateOnAnimation()
  }
  private fun set(x: Float) {
    value = (min + (x - start) / span * (max - min)).toInt().coerceIn(min, max); onChange(value); invalidate()
  }
  override fun onTouchEvent(e: MotionEvent): Boolean {
    when (e.actionMasked) {
      MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; dragging = false; last = System.nanoTime() }
      MotionEvent.ACTION_MOVE -> {
        if (!dragging && abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) { dragging = true; parent.requestDisallowInterceptTouchEvent(true) }
        if (dragging) set(e.x)
      }
      MotionEvent.ACTION_UP -> { if (!dragging) { set(e.x); performClick() }; dragging = false; invalidate() }
      MotionEvent.ACTION_CANCEL -> { dragging = false; invalidate() }
    }
    return true
  }
  override fun performClick(): Boolean { super.performClick(); return true }
}
