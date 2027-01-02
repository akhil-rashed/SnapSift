package com.akhilrashed.snapsift
import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout

// Frosted glass: redraws whatever is behind it, blurred, under a light tint
class GlassBox(c: Context, private val behind: View, private val base: Int, private val radius: Float) : FrameLayout(c) {
  private val lens = c.getSharedPreferences("s", 0).getString("nav", "Lens") == "Lens"
  var lensTint = 0x40 // menus use a stronger tint so their names stay readable
  private val blur = Build.VERSION.SDK_INT >= 31 && c.getSharedPreferences("s", 0).getBoolean("blur", true)
  private val node = if (blur) RenderNode("glass") else null
  private val scrolled = ViewTreeObserver.OnScrollChangedListener { invalidate() }
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val laidOut = ViewTreeObserver.OnGlobalLayoutListener { invalidate() }
  init { setWillNotDraw(false) }
  override fun onAttachedToWindow() { super.onAttachedToWindow(); if (blur) { viewTreeObserver.addOnScrollChangedListener(scrolled); viewTreeObserver.addOnGlobalLayoutListener(laidOut) } }
  override fun onDetachedFromWindow() { viewTreeObserver.removeOnScrollChangedListener(scrolled); viewTreeObserver.removeOnGlobalLayoutListener(laidOut); super.onDetachedFromWindow() }
  // Lens: light blur, stronger colour, and the background bent by smooth noise
  private fun bend(): RenderEffect {
    val density = resources.displayMetrics.density
    val shader = RuntimeShader("""
      uniform shader content; uniform float2 size; uniform float d;
      float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }
      float noise(float2 p) { float2 i = floor(p); float2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
        return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y); }
      half4 main(float2 p) {
        float2 q = p / d * float2(0.016, 0.04);
        float2 o = float2(noise(q), noise(q + float2(19.7, 7.3))) - 0.5;
        return content.eval(clamp(p + o * 34.0 * d, float2(0.0), size - 1.0));
      }""")
    shader.setFloatUniform("size", width.toFloat(), height.toFloat()); shader.setFloatUniform("d", density)
    val rich = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(2f) }),
      RenderEffect.createBlurEffect(3f * density, 3f * density, Shader.TileMode.CLAMP))
    return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), rich)
  }
  override fun onDraw(g: Canvas) {
    val box = RectF(0f, 0f, width.toFloat(), height.toFloat())
    g.save(); g.clipPath(Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) })
    var alpha = 0xEC
    if (Build.VERSION.SDK_INT >= 31 && node != null && g.isHardwareAccelerated) {
      val me = IntArray(2); val there = IntArray(2); getLocationOnScreen(me); behind.getLocationOnScreen(there)
      node.setPosition(0, 0, width, height)
      val r = node.beginRecording()
      r.drawColor(base); r.translate((there[0] - me[0]).toFloat(), (there[1] - me[1]).toFloat()); behind.draw(r)
      node.endRecording()
      if (lens && Build.VERSION.SDK_INT >= 33) {
        node.setRenderEffect(bend()); alpha = lensTint
      } else {
        node.setRenderEffect(RenderEffect.createBlurEffect(36f, 36f, Shader.TileMode.CLAMP)); alpha = 0x99
      }
      g.drawRenderNode(node)
    }
    g.drawColor(base and 0x00FFFFFF or (alpha shl 24))
    paint.style = Paint.Style.FILL
    paint.shader = LinearGradient(0f, 0f, 0f, box.bottom, 0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP); g.drawRect(box, paint)
    g.restore()
    paint.shader = null; paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f * resources.displayMetrics.density; paint.color = 0x99FFFFFF.toInt()
    box.inset(paint.strokeWidth / 2, paint.strokeWidth / 2); g.drawRoundRect(box, radius, radius, paint)
  }
}
