package com.akhilrashed.snapsift
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView

// Full screen image with two-finger zoom and drag to move around while zoomed
class ZoomView(c: Context) : ImageView(c) {
  private var zoom = 1f; private var ox = 0f; private var oy = 0f
  private val mat = Matrix()
  private val pinch = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
    override fun onScale(d: ScaleGestureDetector): Boolean {
      val next = (zoom * d.scaleFactor).coerceIn(1f, 8f); val f = next / zoom
      ox = d.focusX - (d.focusX - ox) * f; oy = d.focusY - (d.focusY - oy) * f; zoom = next
      update(); return true
    }
  }).apply { isQuickScaleEnabled = false }
  private val drag = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
    override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { ox -= dx; oy -= dy; update(); return true }
  })
  init { scaleType = ImageView.ScaleType.MATRIX }
  override fun setImageBitmap(bm: Bitmap?) { super.setImageBitmap(bm); zoom = 1f; update() }
  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); zoom = 1f; update() }
  private fun update() {
    val d = drawable ?: return
    if (width == 0 || d.intrinsicWidth <= 0) return
    val s = minOf(width.toFloat() / d.intrinsicWidth, height.toFloat() / d.intrinsicHeight) * zoom
    val w = d.intrinsicWidth * s; val h = d.intrinsicHeight * s
    ox = if (w <= width) (width - w) / 2 else ox.coerceIn(width - w, 0f)
    oy = if (h <= height) (height - h) / 2 else oy.coerceIn(height - h, 0f)
    mat.setScale(s, s); mat.postTranslate(ox, oy); imageMatrix = mat
  }
  override fun onTouchEvent(e: MotionEvent): Boolean { pinch.onTouchEvent(e); drag.onTouchEvent(e); return true }
}
