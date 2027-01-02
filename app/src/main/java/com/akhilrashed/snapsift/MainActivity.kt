package com.akhilrashed.snapsift
import android.Manifest
import android.animation.ObjectAnimator
import android.app.*
import android.content.*
import android.content.res.*
import android.graphics.*
import android.graphics.drawable.*
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.provider.Settings
import android.text.*
import android.util.LruCache
import android.util.Size
import android.util.Log
import android.content.res.Configuration
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.recyclerview.widget.*
import androidx.viewpager2.widget.ViewPager2
import androidx.work.*
import org.json.JSONObject
import java.io.File
import java.util.concurrent.*

data class Shot(val id: Long, val folder: String)

class MainActivity : Activity() {
  private val io = Executors.newSingleThreadExecutor()
  private val pool = Executors.newFixedThreadPool(4)
  private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 5).toInt()) { override fun sizeOf(k: String, v: Bitmap) = v.allocationByteCount }
  private val pulses = java.util.WeakHashMap<View, ObjectAnimator>(); private var rerun: (() -> Unit)? = null
  private var shots = listOf<Shot>(); private var text = JSONObject()
  private var page = 0; private var cat = "All"; private var query = ""; private var folder: String? = null
  private lateinit var root: FrameLayout; private lateinit var body: FrameLayout
  private var search: View? = null; private var progress: TextView? = null
  private val prefs by lazy { getSharedPreferences("s", 0) }
  private val dir get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "SnapSift")
  private val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
  private val themes = listOf("FFF9EE A1E2FF", "F3F6E8 C5DC9B", "F6F1FA D4C2F0", "FFF3EC FFC6A8", "EFF8F6 9FD8CB", "FFFBE6 FFE27A", "FBF0EF F0B7B3", "EEF2FF AFC1FF", "F5F9EF D6F08A", "F5F1EA D9C3A5", "FFF1F4 FFB3C4", "F0FAFD B5EAF7")
  private var bg = 0; private var card = 0; private var ink = 0
  private var accent = 0; private var accent2 = 0; private var selColor = 0
  // Full app themes: dark, background, card, text, accent, accent 2, selected chip
  private val skinNames = listOf("Classic", "Midnight", "Ocean", "Forest", "Sakura", "Sunset")
  private val skins = listOf("1 000000 1A1625 EDE9FF 8B5CF6 C084FC C4B5FD", "1 07182B 143556 E6F4FF 0EA5E9 38BDF8 7DD3FC",
    "1 0E1A14 21382B ECF7EE 22A06B 4ADE80 BEF264", "0 FFF3F6 FFD6E0 3A1F29 E8487F FF8FB1 FFB3C9", "1 1F1027 43204F FFEFE4 FF6B6B FFB347 FFD166")

  private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
  private fun hex(s: String) = Color.parseColor("#$s")
  private fun mix(a: Int, b: Int, t: Float) = android.animation.ArgbEvaluator().evaluate(t, a, b) as Int
  private fun shape(c: Int, r: Int = 24) = GradientDrawable().apply { val a = minOf(Color.alpha(c), 0xD6) shl 24
    orientation = GradientDrawable.Orientation.TL_BR; colors = intArrayOf(mix(c, Color.WHITE, .3f) and 0x00FFFFFF or a, c and 0x00FFFFFF or a, c and 0x00FFFFFF or a)
    cornerRadius = dp(r).toFloat(); setStroke(dp(1), if (Color.alpha(c) == 0) 0x33FFFFFF else 0x88FFFFFF.toInt()) }
  private fun press(c: Int, r: Int = 24) = RippleDrawable(ColorStateList.valueOf(hex("9FD8CB")), shape(c, r), null)
  private fun glass() = shape(mix(bg, Color.WHITE, .35f) and 0x00FFFFFF or (0xC8 shl 24), 34)
  private fun label(s: String, size: Float = 15f, bold: Boolean = false) = TextView(this).apply {
    text = s; textSize = size; setTextColor(ink); setPadding(dp(4), dp(6), dp(4), dp(6))
    typeface = face(bold) }
  private var navBar: LiquidBar? = null; private var navGlass = listOf<View>(); private var classic: ((Int) -> Unit)? = null
  private fun liquid(items: List<Pair<Int, String>>, vertical: Boolean, color: Int, selected: Int = -1, live: Boolean = false, pick: (Int, Boolean) -> Unit) =
    LiquidBar(this, items, vertical, selected, color, accent, face(true), live, !anim(), pick)
  private fun face(bold: Boolean = false) = Typeface.create(prefs.getString("font", "sans-serif").let { if (it == "monospace") "sans-serif" else it }, if (bold) Typeface.BOLD else Typeface.NORMAL)
  private fun button(s: String, c: Int = accent, fn: () -> Unit) = label(s, 14f, true).apply {
    gravity = Gravity.CENTER; background = press(c); setTextColor(if (c == accent) Color.WHITE else ink)
    setPadding(dp(14), dp(12), dp(14), dp(12)); setOnClickListener { fn() }; spring(this) }
  private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
  private fun lp(w: Int = -1, h: Int = -2, m: Int = 4) = LinearLayout.LayoutParams(w, h).apply { setMargins(dp(m), dp(m), dp(m), dp(m)) }
  private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
  private fun granted() = checkSelfPermission(perm) == 0

  private var ready = false; private var pending: String? = null
  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    window.setDecorFitsSystemWindows(false)
    val go = intent.getStringExtra("go"); if (go == "search") page = 1
    try { build(); ready = true } catch (e: Throwable) {
      setContentView(ScrollView(this).apply { addView(TextView(context).apply { setPadding(40, 120, 40, 40); setTextIsSelectable(true)
        text = "SnapSift could not start. Screenshot this and send it.\n\n" + Log.getStackTraceString(e) }) })
      return }
    val need = mutableListOf<String>()
    if (!granted() && !prefs.getBoolean("asked", false)) need.add(perm)
    if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("askedN", false) && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0) need.add(Manifest.permission.POST_NOTIFICATIONS)
    if (need.isNotEmpty()) { prefs.edit().putBoolean("asked", true).putBoolean("askedN", true).apply(); requestPermissions(need.toTypedArray(), 1) }
    pending = go
    if (go == "search") root.postDelayed({ search?.let { it.requestFocus(); getSystemService(InputMethodManager::class.java).showSoftInput(it, 0) } }, 350)
    root.post { schedule() }
  }
  private fun schedule() {
    val wm = WorkManager.getInstance(this)
    if (prefs.getBoolean("bg", true)) { wm.enqueueUniquePeriodicWork("scan", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ScanWorker>(15, TimeUnit.MINUTES).build()); watch(this, ExistingWorkPolicy.KEEP) }
    else { wm.cancelUniqueWork("scan"); wm.cancelUniqueWork("watch") }
  }
  override fun onResume() { super.onResume(); load() }
  override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); if (ready) { build(); root.requestApplyInsets() } }
  override fun onRequestPermissionsResult(c: Int, p: Array<String>, r: IntArray) { load() }

  private fun load(scan: Boolean = true, force: Boolean = false) {
    if (!ready) return
    pool.execute {
      val a = if (granted()) Scanner.list(this) else org.json.JSONArray()
      val list = (0 until a.length()).map { a.getJSONArray(it).let { j -> Shot(j.getLong(0), j.getString(2)) } }
      val t = Scanner.index(this)
      val sorted = if (prefs.getString("sort", "Newest") == "Oldest") list.asReversed() else list
      runOnUiThread {
        val changed = sorted != shots || t.length() != text.length()
        shots = sorted; text = t
        if (changed || list.isEmpty()) { val r = rerun; keepScroll { if (r != null) r() else show(page, false) } }
        val g = pending; pending = null
        if (g != null && g.startsWith("tag:")) tagPage(g.drop(4))
        if (g == "latest" && list.isNotEmpty()) viewer(shots, shots.indexOf(list[0]))
        if (g != null && g.startsWith("view:")) viewer(shots, shots.indexOfFirst { "view:${it.id}" == g })
        if (g == "share" && list.isNotEmpty()) share(list[0].id)
        if (scan && granted() && (force || prefs.getBoolean("onOpen", true))) io.execute {
          try { Scanner.scan(this) { d, n -> runOnUiThread {
            progress?.text = "$d of $n screenshots analyzed"; progress?.visibility = if (d < n) View.VISIBLE else View.GONE
            if (d == n) load(false) } } } catch (e: Exception) { runOnUiThread { toast("Scan failed. Reopen the app to retry.") } }
        }
      }
    }
  }

  private fun moveBlob(i: Int) { navBar?.choose(i); classic?.invoke(i); navGlass.forEach { it.postInvalidateDelayed(380) } }
  private fun slide(from: Int, to: Int) { if (!anim()) return
    val v = body.getChildAt(0) ?: return; v.alpha = 0f; v.translationX = dp(if (to >= from) 56 else -56).toFloat(); v.scaleX = .97f; v.scaleY = .97f
    v.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f).setDuration(340).setInterpolator(DecelerateInterpolator(2.2f)).start() }

  // Fixed chrome: built once, never animated
  private fun build() {
    val k = skinNames.indexOf(prefs.getString("skin", "Classic")) - 1
    val skin = if (k >= 0) skins[k].split(" ") else null
    val dark = if (skin != null) skin[0] == "1" else when (prefs.getString("mode", "auto")) { "dark" -> true; "light" -> false
      else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
    val t = themes[prefs.getInt("theme", 0)].split(" ")
    ink = hex(skin?.get(3) ?: if (dark) "F7F2E9" else "1D1A17")
    accent = hex(skin?.get(4) ?: "FF5A00"); accent2 = hex(skin?.get(5) ?: "FF9A5C"); selColor = hex(skin?.get(6) ?: "C6F432")
    bg = if (skin != null) hex(skin[1]) else if (dark) mix(hex("141311"), hex(t[0]), .07f) else hex(t[0])
    card = if (skin != null) hex(skin[2]) else if (dark) mix(hex("141311"), hex(t[1]), .35f) else hex(t[1])
    window.statusBarColor = bg; window.navigationBarColor = bg
    root = FrameLayout(this); body = FrameLayout(this)
    root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(mix(bg, card, .45f), bg, mix(bg, accent, .12f)))
    listOf(card, accent, if (skin != null) accent2 else hex("9FD8CB")).forEachIndexed { n, c ->
      val orb = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; gradientType = GradientDrawable.RADIAL_GRADIENT; gradientRadius = dp(170).toFloat(); colors = intArrayOf(c and 0x00FFFFFF or (0x77 shl 24), c and 0x00FFFFFF) } }
      root.addView(orb, FrameLayout.LayoutParams(dp(340), dp(340)).apply { leftMargin = dp(if (n == 1) 140 else -100); topMargin = dp(n * 250 - 60) })
      ObjectAnimator.ofFloat(orb, "translationX", 0f, dp(if (n == 1) -90 else 90).toFloat()).apply { duration = 7000L + n * 1500; repeatCount = -1; repeatMode = 2; start() } }
    root.addView(body)
    val logo = ImageView(this).apply { setImageResource(R.drawable.logo); setColorFilter(accent); background = glass(); scaleType = ImageView.ScaleType.CENTER }
    root.addView(logo, FrameLayout.LayoutParams(dp(46), dp(46)).apply { setMargins(dp(14), dp(10), 0, 0) })
    val name = label("SnapSift", 15f, true).apply { typeface = Typeface.DEFAULT_BOLD; background = glass(); setPadding(dp(18), dp(12), dp(18), dp(12)) }
    root.addView(name, FrameLayout.LayoutParams(-2, -2, Gravity.END).apply { setMargins(0, dp(10), dp(14), 0) })
    val w = minOf(resources.displayMetrics.widthPixels - dp(32), dp(370)); val gap = dp(12); val cell = (w - gap) / 4
    fun x(i: Int) = (i * cell + if (i == 3) gap else 0).toFloat()
    val style = prefs.getString("nav", "Lens")
    navBar = null; navGlass = listOf(); classic = null
    if (style == "Classic") {
      val nav = FrameLayout(this)
      nav.addView(View(this).apply { background = glass(); elevation = dp(4).toFloat() }, FrameLayout.LayoutParams(cell * 3, -1))
      nav.addView(View(this).apply { background = glass(); elevation = dp(4).toFloat() }, FrameLayout.LayoutParams(cell, -1).apply { leftMargin = cell * 3 + gap })
      val blob = View(this).apply { background = shape(card, 30); elevation = dp(5).toFloat(); translationX = x(page) }
      nav.addView(blob, FrameLayout.LayoutParams(cell - dp(12), dp(54), Gravity.CENTER_VERTICAL).apply { leftMargin = dp(6) })
      val icons = listOf(R.drawable.n0, R.drawable.n1, R.drawable.n2, R.drawable.n3).mapIndexed { i, r ->
        ImageView(this).apply { setImageResource(r); setColorFilter(ink); scaleType = ImageView.ScaleType.CENTER; elevation = dp(6).toFloat(); outlineProvider = null
          contentDescription = listOf("Home", "Search", "Collections", "Settings")[i] }.also { nav.addView(it, FrameLayout.LayoutParams(cell, -1).apply { leftMargin = x(i).toInt() }) } }
      classic = { i ->
        icons.forEachIndexed { n, v -> v.setColorFilter(if (n == i) accent else ink); v.animate().scaleX(if (n == i) 1.18f else 1f).scaleY(if (n == i) 1.18f else 1f).setDuration(if (anim()) 320 else 0).setInterpolator(OvershootInterpolator(2f)).start() }
        if (!anim()) blob.translationX = x(i) else {
          blob.animate().translationX(x(i)).setDuration(420).setInterpolator(OvershootInterpolator(1.1f)).start()
          ObjectAnimator.ofFloat(blob, "scaleX", 1f, 1.3f, 1f).setDuration(420).start() }
        Unit }
      classic?.invoke(page)
      nav.setOnTouchListener { _, e ->
        val i = (0..3).firstOrNull { e.x >= x(it) && e.x < x(it) + cell }
        if (i != null && i != page && e.y >= 0 && e.y <= nav.height) { remember(); folder = null; show(i, true); moveBlob(i) }
        true }
      root.addView(nav, FrameLayout.LayoutParams(w, dp(68), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(14) })
    } else {
      // Home, Search and Collections share one pill; Settings has its own
      val tabs = liquid(listOf(R.drawable.n0 to "Home", R.drawable.n1 to "Search", R.drawable.n2 to "Collections", R.drawable.n3 to "Settings"), false, ink, page, true) { i, first ->
        if (i != page) { if (first) remember(); folder = null; show(i, true); moveBlob(i) } }
      tabs.gap = dp(24).toFloat(); tabs.elevation = dp(7).toFloat(); tabs.outlineProvider = null
      val one = (w - dp(36)) / 4
      fun pill() = GlassBox(this, body, mix(bg, Color.WHITE, .2f), dp(35).toFloat()).apply { outlineProvider = null }
      val main = pill(); val last = pill()
      val holder = FrameLayout(this).apply { elevation = dp(6).toFloat()
        addView(main, FrameLayout.LayoutParams(one * 3 + dp(12), dp(70))); addView(last, FrameLayout.LayoutParams(one + dp(12), dp(70), Gravity.RIGHT)); addView(tabs, FrameLayout.LayoutParams(-1, dp(70))) }
      navBar = tabs; navGlass = listOf(main, last)
      root.addView(holder, FrameLayout.LayoutParams(w, dp(70), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(14) })
    }
    root.setOnApplyWindowInsetsListener { v, i ->
      val bars = i.getInsets(WindowInsets.Type.systemBars()); val ime = i.getInsets(WindowInsets.Type.ime()).bottom
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
      search?.translationY = -maxOf(0, ime - bars.bottom - dp(86)).toFloat(); i }
    setContentView(root); layers.clear(); selected.clear(); menu = null; menuAt = null; window.insetsController?.show(WindowInsets.Type.systemBars())
    window.insetsController?.setSystemBarsAppearance(if (dark) 0 else 24, 24)
    show(page, false)
  }

  private fun show(i: Int, animate: Boolean) {
    val from = page; page = i; progress = null
    getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
    clearSelection(); search = null; rerun = null; body.removeAllViews()
    val v = column().apply { setPadding(dp(14), dp(66), dp(14), 0) }
    v.addView(label(listOf("Your screenshots", "Search", "Collections", "Settings")[i], 32f, true))
    body.addView(v)
    when (i) { 0 -> home(v); 1 -> searchPage(v); 2 -> collections(v); else -> settings(v) }
    if (animate) slide(from, i)
  }

  private fun spring(v: View) = v.setOnTouchListener { x, e ->
    if (e.action == 0 || e.action == 1 || e.action == 3) { val k = if (e.action == 0) .94f else 1f; x.animate().setStartDelay(0).scaleX(k).scaleY(k).setDuration(140).start() }
    false }
  // Decodes from the original file, never from the system's small thumbnail
  private val hq get() = prefs.getBoolean("hq", false)
  private fun decode(id: Long, width: Int, soft: Boolean = false): Bitmap? = try {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, Scanner.uri(id))) { d, info, _ ->
      val w = info.size.width; val h = info.size.height
      val k = minOf(1f, if (width > 0) width.toFloat() / w else 1f, (if (hq) 8192f else 4096f) / maxOf(w, h))
      d.setTargetSize(maxOf(1, (w * k).toInt()), maxOf(1, (h * k).toInt()))
      if (soft || hq) d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }.also { if (hq) it.setHasMipMap(true) }
  } catch (e: Throwable) { null }
  private fun thumb(v: ImageView, id: Long, width: Int) {
    val size = if (hq) width * 2 else width; val key = "$id:$size"; v.tag = key; pulses.remove(v)?.cancel(); v.alpha = 1f; v.setImageBitmap(cache.get(key))
    if (cache.get(key) != null) return
    pulses[v] = ObjectAnimator.ofFloat(v, "alpha", 1f, .35f).apply { duration = 600; repeatCount = -1; repeatMode = 2; start() }
    pool.execute { val b = decode(id, size); if (b != null) cache.put(key, b)
      runOnUiThread { if (v.tag == key) { pulses.remove(v)?.cancel(); v.alpha = 0f
        if (b != null) v.setImageBitmap(b) else v.setImageResource(R.drawable.logo)
        v.animate().setStartDelay(0).alpha(1f).setDuration(220).start() } } }
  }
  private fun grid(list: List<Shot>, sizeKey: String) = RecyclerView(this).apply {
    val total = resources.displayMetrics.widthPixels - dp(28)
    val span = maxOf(1, total / dp(prefs.getInt(sizeKey, 150))); val cell = total / span
    var seen = -1
    layoutManager = GridLayoutManager(context, span); clipToPadding = false; setPadding(0, dp(4), 0, dp(170)); setItemViewCacheSize(12)
    adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
      override fun getItemCount() = list.size
      override fun onCreateViewHolder(p: ViewGroup, t: Int) = object : RecyclerView.ViewHolder(ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP; background = shape(card, 24); clipToOutline = true; elevation = dp(5).toFloat(); foreground = press(0, 24); spring(this)
        layoutParams = RecyclerView.LayoutParams(-1, cell * 16 / 9).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) } }) {}
      override fun onBindViewHolder(h: RecyclerView.ViewHolder, n: Int) {
        val v = h.itemView as ImageView; val id = list[n].id; thumb(v, id, cell)
        v.foreground = if (id in selected) GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setStroke(dp(4), accent); setColor(accent and 0x00FFFFFF or 0x40000000) } else press(0, 24)
        v.setOnClickListener { if (selected.isEmpty()) viewer(list, h.bindingAdapterPosition) else select(this@apply, v, id) }
        v.setOnLongClickListener { if (id !in selected) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); select(this@apply, v, id) }; true }
        if (n > seen) { seen = n; v.translationY = dp(50).toFloat(); v.animate().translationY(0f).setStartDelay(minOf(n, 6) * 40L).setDuration(360).start() } }
    }
  }
  private val selected = LinkedHashSet<Long>(); private var menu: View? = null; private var menuAt: FrameLayout.LayoutParams? = null; private var selGrid: RecyclerView? = null
  private fun select(g: RecyclerView, v: View, id: Long) {
    getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
    val fresh = selected.isEmpty(); if (!selected.remove(id)) selected.add(id)
    selGrid = g; menu?.let { root.removeView(it) }; menu = null
    g.adapter?.notifyDataSetChanged()
    if (selected.isEmpty()) { menuAt = null; return }
    val one = selected.size == 1; val first = selected.first()
    val entries = ArrayList<Triple<Int, String, () -> Unit>>()
    fun item(name: String, res: Int, fn: () -> Unit) { entries.add(Triple(res, name, fn)) }
    if (one) {
      item("Crop", R.drawable.crop) { clearSelection(); edit(first, false) }
      item("More", R.drawable.more) { clearSelection(); edit(first, true) }
      item("Save", R.drawable.save) { clearSelection(); decode(first, 0, true)?.let { save(it) } }
    }
    item("Share", R.drawable.send) { val ids = selected.toList(); clearSelection(); if (ids.size == 1) share(ids[0]) else shareAll(ids) }
    item("Delete", R.drawable.del) { delete(selected.toList()) }
    val m: View = if (!classicStyle) liquid(entries.map { it.first to it.second }, true, ink) { i, _ -> entries[i].third() }
      else column().apply { setPadding(dp(6), dp(6), dp(6), dp(6))
        entries.forEach { (res, name, fn) -> addView(icon(label(name, 15f, true), res).apply {
          gravity = Gravity.CENTER_VERTICAL; background = press(0, 18); compoundDrawablePadding = dp(14); setPadding(dp(16), dp(12), dp(16), dp(12))
          setOnClickListener { fn() } }, LinearLayout.LayoutParams(-1, -2)) } }
    val params = menuAt ?: run {
      // Beside the pressed image, on whichever side has room
      val at = IntArray(2); v.getLocationInWindow(at); val base = IntArray(2); root.getLocationInWindow(base)
      val w = dp(180); val x = at[0] - base[0]; val y = at[1] - base[1]
      val left = if (x + v.width / 2 < root.width / 2) x + v.width - dp(12) else x - w + dp(12)
      FrameLayout.LayoutParams(w, -2, Gravity.TOP or Gravity.LEFT).apply {
        leftMargin = left.coerceIn(dp(8), maxOf(dp(8), root.width - w - dp(8))) - root.paddingLeft
        topMargin = (y - root.paddingTop).coerceIn(dp(8), maxOf(dp(8), root.height - dp(380))) }
    }
    menuAt = params
    val box = GlassBox(this, overlay ?: body, mix(bg, Color.WHITE, .25f), dp(24).toFloat()).apply { elevation = dp(30).toFloat(); isClickable = true; outlineProvider = null; lensTint = 0x90; addView(m) }
    root.addView(box, params); menu = box
    if (anim() && one && fresh) { box.scaleX = .6f; box.scaleY = .6f; box.alpha = 0f; box.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(240).setInterpolator(OvershootInterpolator(1.4f)).withEndAction { box.invalidate() }.start() }
  }
  private fun clearSelection() {
    if (selected.isEmpty()) return
    selected.clear(); menuAt = null; menu?.let { root.removeView(it) }; menu = null; selGrid?.adapter?.notifyDataSetChanged()
  }
  private fun shareAll(ids: List<Long>) { val uris = ArrayList(ids.map { Scanner.uri(it) })
    val clip = ClipData.newRawUri("", uris[0]); uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
      .apply { clipData = clip }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share screenshots")) }
  private fun content(v: LinearLayout, list: List<Shot>, key: String, empty: String) {
    if (!granted()) { v.addView(label("Photo access is off. Allow it so SnapSift can find your screenshots.")); v.addView(button("Open app settings") { appSettings() }, lp()) }
    else if (list.isEmpty()) v.addView(label(empty, 16f).apply { gravity = Gravity.CENTER; background = glass(); setPadding(dp(24), dp(40), dp(24), dp(40)) }, lp())
    else v.addView(grid(list, key), LinearLayout.LayoutParams(-1, 0, 1f))
  }
  private fun chips(v: LinearLayout, names: List<String>, sel: String, fn: (String) -> Unit) {
    val row = LinearLayout(this)
    names.forEach { n -> row.addView(button(n, if (n == sel) selColor else card) { fn(n) }.apply { if (n == sel) setTextColor(Color.BLACK) }, lp(-2)) }
    v.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
  }
  private fun kind(id: Long): String { val s = text.optString("$id").lowercase()
    return when { Regex("\\botp\\b|verification code|one.?time|security code").containsMatchIn(s) -> "OTPs"
      Regex("total|invoice|receipt|paid|৳|tk\\.?\\s?\\d|amount|trxid|txnid").containsMatchIn(s) -> "Receipts"
      Regex("\\bwhen (you|i|u)\\b|\\bme:|nobody:|\\bpov\\b|\\blol\\b|meme").containsMatchIn(s) -> "Memes"
      else -> "Notes" } }

  private fun home(v: LinearLayout) {
    val read = shots.count { text.has("${it.id}") }
    val hero = column().apply { background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(accent, accent2)).apply { cornerRadius = dp(32).toFloat() }; elevation = dp(8).toFloat(); setPadding(dp(22), dp(12), dp(22), dp(14)) }
    hero.addView(label("${shots.size} screenshots", 21f, true).apply { setTextColor(Color.WHITE) })
    progress = label(if (read == shots.size) "All read and ready to search" else "$read of ${shots.size} screenshots analyzed", 14f).apply { setTextColor(Color.WHITE) }
    hero.addView(progress)
    val banner = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = hero.background; elevation = dp(8).toFloat(); clipChildren = false }
    hero.background = null; hero.elevation = 0f
    banner.addView(hero, LinearLayout.LayoutParams(0, -2, 1f))
    val stack = FrameLayout(this).apply { clipChildren = false }
    val newest = if (prefs.getString("sort", "Newest") == "Oldest") shots.asReversed() else shots
    for (k in (if (prefs.getBoolean("stack", true)) minOf(3, shots.size) else 0) - 1 downTo 0) {
      val t = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = shape(Color.WHITE, 12); setPadding(dp(2), dp(2), dp(2), dp(2)); clipToOutline = true
        elevation = dp(6 - k).toFloat(); rotation = 10f - k * 11f; setOnClickListener { viewer(newest, k) } }
      thumb(t, newest[k].id, dp(120))
      stack.addView(t, FrameLayout.LayoutParams(dp(56), dp(94), Gravity.CENTER_VERTICAL).apply { leftMargin = dp(48 - k * 22) })
    }
    banner.addView(stack, LinearLayout.LayoutParams(dp(116), dp(116)).apply { rightMargin = dp(8) })
    v.addView(banner, lp())
    chips(v, listOf("All", "Receipts", "OTPs", "Notes", "Memes"), cat) { if (it != cat) { remember(); cat = it; show(0, false) } }
    content(v, shots.filter { cat == "All" || kind(it.id) == cat }, "home", "Nothing here yet. Take a screenshot and it appears here.")
  }
  private fun searchPage(v: LinearLayout) {
    val results = column(); v.addView(results, LinearLayout.LayoutParams(-1, 0, 1f))
    val box = EditText(this).apply { typeface = face(); hint = "Search text in screenshots"; setText(query); setTextColor(ink); setHintTextColor(ink and 0x00FFFFFF or (0x88 shl 24)); setSingleLine()
      background = glass(); elevation = dp(8).toFloat(); setPadding(dp(22), dp(16), dp(22), dp(16)) }
    fun draw() { clearSelection(); results.removeAllViews()
      val left = shots.count { !text.has("${it.id}") }
      if (granted() && left > 0) { results.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true }, lp())
        results.addView(label("Still reading $left screenshots. More results will appear.", 13f)) }
      if (query.isBlank()) { results.addView(label("Type a word you remember, or try one of these.")); chips(results, listOf("OTP", "Total", "Tk", "password"), "") { box.setText(it) } }
      else content(results, shots.filter { (text.optString("${it.id}") + " " + noteStore.getString("${it.id}", "")).contains(query.trim(), true) }, "search", "No match. Try a shorter word or a number.") }
    box.addTextChangedListener(object : TextWatcher {
      override fun afterTextChanged(s: Editable) { query = s.toString(); draw() }
      override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
      override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {} })
    search = box; rerun = { draw() }
    body.addView(box, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(20), 0, dp(20), dp(96)) })
    draw()
  }
  private fun folders() = dir.listFiles()?.filter { it.isDirectory }?.map { it.name }?.sorted() ?: emptyList()
  private fun clean(s: String) = s.replace(Regex("[^\\p{L}\\p{M}\\p{N} _-]"), "").trim().take(40)
  private fun popup(title: String, extra: View?, ok: String = "", fn: () -> Unit = {}): Dialog {
    val d = Dialog(this)
    val c = column().apply { background = shape(bg, 34); setPadding(dp(20), dp(18), dp(20), dp(18)) }
    c.addView(label(title, 21f, true)); extra?.let { c.addView(it, lp()) }
    val row = LinearLayout(this)
    row.addView(button("Close", card) { d.dismiss() }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(8), dp(4), 0) })
    if (ok.isNotEmpty()) row.addView(button(ok) { d.dismiss(); fn() }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(8), dp(4), 0) })
    c.addView(row); d.setContentView(c)
    d.window?.apply { setBackgroundDrawable(ColorDrawable(0)); setLayout(dp(330), -2)
      if (Build.VERSION.SDK_INT >= 31 && prefs.getBoolean("blur", true)) { addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND); attributes = attributes.apply { blurBehindRadius = dp(24) } } }
    d.show(); return d
  }
  private fun ask(title: String, value: String, fn: (String) -> Unit) {
    val e = EditText(this).apply { typeface = face(); setText(value); hint = "Folder name"; setTextColor(ink); setHintTextColor(Color.GRAY); background = shape(card, 18); setSingleLine(); setPadding(dp(16), dp(14), dp(16), dp(14)) }
    popup(title, e, "Save") { clean(e.text.toString()).let { if (it.isEmpty()) toast("Enter a folder name") else fn(it) } }
  }
  private fun changed(ok: Boolean, paths: List<String>) {
    if (!ok) toast("Could not do that. Try another name.")
    if (paths.isNotEmpty()) MediaScannerConnection.scanFile(this, paths.toTypedArray(), null) { _, _ -> runOnUiThread { load(false) } }
    show(2, false)
  }
  private fun files(f: File) = f.listFiles()?.map { it.path } ?: emptyList()
  private fun collections(v: LinearLayout) {
    dir.mkdirs()
    fun inside(n: String) = shots.filter { it.folder == "Pictures/SnapSift/" + if (n == "SnapSift") "" else "$n/" }
    val tagCols = prefs.getStringSet("tagcols", emptySet())!!.sorted()
    fun tagged(t: String) = shots.filter { text.has("${it.id}") && t in tagsOf(text.optString("${it.id}")) }
    val sel = folder?.takeIf { it == "SnapSift" || it in folders() || it.removePrefix("#") in tagCols }
    if (sel == null) {
      v.addView(button("New folder") { ask("New folder", "") { changed(File(dir, it).mkdirs(), emptyList()) } }, lp(-2))
      v.addView(button("Create from tags", card) {
        val options = column(); val d = popup("Create from tags", ScrollView(this).apply { addView(options) })
        TAGS.forEach { t -> options.addView(button("$t (${tagged(t).size})", card) { prefs.edit().putStringSet("tagcols", tagCols.toSet() + t).apply(); d.dismiss(); show(2, false) }, lp()) }
      }, lp(-2))
      val list = column().apply { setPadding(0, 0, 0, dp(140)) }
      val cell = (resources.displayMetrics.widthPixels - dp(44)) / 2
      (listOf("SnapSift") + folders() + tagCols.map { "#$it" }).chunked(2).forEach { pair -> val row = LinearLayout(this)
        pair.forEach { n -> val items = if (n.startsWith("#")) tagged(n.drop(1)) else inside(n)
          val c = column().apply { background = press(mix(bg, card, .5f), 28); setPadding(dp(8), dp(8), dp(8), dp(8)); elevation = dp(4).toFloat(); setOnClickListener { remember(); folder = n; show(2, true) }; spring(this) }
          val img = ImageView(this).apply { background = shape(card, 22); clipToOutline = true }
          if (items.isEmpty()) { img.setImageResource(R.drawable.n2); img.scaleType = ImageView.ScaleType.CENTER } else { img.scaleType = ImageView.ScaleType.CENTER_CROP; thumb(img, items[0].id, cell) }
          c.addView(img, LinearLayout.LayoutParams(-1, cell)); c.addView(label(n, 17f, true)); c.addView(label("${items.size} images", 13f))
          row.addView(c, LinearLayout.LayoutParams(cell, -2).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }) }
        list.addView(row) }
      v.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f)); return
    }
    val row = LinearLayout(this); val src = File(dir, sel)
    row.addView(icon(button("All folders", card) { if (!back()) { folder = null; show(2, true) } }, R.drawable.back), lp(-2))
    if (sel.startsWith("#")) {
      row.addView(button("Remove collection", card) { prefs.edit().putStringSet("tagcols", tagCols.toSet() - sel.drop(1)).apply(); folder = null; show(2, true) }, lp(-2))
      v.addView(row); v.addView(label(sel.drop(1), 20f, true)); content(v, tagged(sel.drop(1)), "cols", "No screenshots with this tag yet."); return
    }
    if (sel != "SnapSift") {
      row.addView(button("Rename", card) { ask("Rename folder", sel) { n -> val old = files(src); val to = File(dir, n)
        val ok = !to.exists() && src.renameTo(to); if (ok) folder = n; changed(ok, old + files(to)) } }, lp(-2))
      row.addView(button("Delete", card) { popup("Delete $sel?", label("Its images are removed from Gallery too."), "Delete") { val old = files(src); changed(src.deleteRecursively(), old) } }, lp(-2))
    }
    v.addView(row); v.addView(label(sel, 20f, true))
    content(v, inside(sel), "cols", "This folder is empty. Open a screenshot and tap Save to add one.")
  }

  private val layers = ArrayList<View>(); private val history = ArrayList<Triple<Int, String?, String>>()
  private val overlay get() = layers.lastOrNull()
  private fun anim() = prefs.getBoolean("anim", true)
  private fun push(o: View) { clearSelection(); root.addView(o); layers.add(o)
    if (anim()) { o.alpha = 0f; o.translationY = dp(60).toFloat(); o.animate().alpha(1f).translationY(0f).setDuration(300).setInterpolator(DecelerateInterpolator(2f)).start() } }
  private fun close() { val o = layers.removeLastOrNull() ?: return
    onDeleted.remove(o)
    if (o.tag == "full") window.insetsController?.show(WindowInsets.Type.systemBars())
    if (anim()) o.animate().alpha(0f).translationY(dp(60).toFloat()).setDuration(180).withEndAction { root.removeView(o) }.start() else root.removeView(o) }
  private fun remember() { history.add(Triple(page, folder, cat)) }
  private fun back(): Boolean { val h = history.removeLastOrNull() ?: return false
    val from = page; folder = h.second; cat = h.third; show(h.first, false); slide(from, h.first); moveBlob(h.first); return true }
  private fun full(id: Long) {
    val o = ZoomView(this).apply { setBackgroundColor(Color.BLACK); isClickable = true; elevation = dp(20).toFloat(); tag = "full" }
    pool.execute { val b = decode(id, 0); runOnUiThread { o.setImageBitmap(b) } }
    window.insetsController?.apply { systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsets.Type.systemBars()) }
    push(o)
  }
  override fun onBackPressed() { if (selected.isNotEmpty()) clearSelection() else if (layers.isNotEmpty()) close() else if (!back()) super.onBackPressed() }
  private fun sheet(v: View, top: TextView, actions: List<Triple<Int, String, () -> Unit>>, back: Int = hex("12100E"), fg: Int = Color.WHITE, glass: Boolean = false) {
    val o = column().apply { setBackgroundColor(back); isClickable = true; elevation = dp(20).toFloat(); setPadding(0, dp(6), 0, dp(12)) }
    top.setTextColor(fg); top.gravity = Gravity.CENTER; o.addView(top)
    val holder = FrameLayout(this).apply { addView(v, FrameLayout.LayoutParams(-1, -1)) }
    o.addView(holder, LinearLayout.LayoutParams(-1, 0, 1f))
    if (classicStyle) {
      val bar = LinearLayout(this).apply { background = shape(fg and 0x00FFFFFF or (0x18 shl 24), 30); setPadding(dp(4), dp(6), dp(4), dp(6)) }
      actions.forEach { (res, name, fn) -> bar.addView(ImageView(this).apply { setImageResource(res); setColorFilter(fg); contentDescription = name
        scaleType = ImageView.ScaleType.CENTER; background = press(0, 22); setOnClickListener { fn() }; spring(this) }, LinearLayout.LayoutParams(0, dp(52), 1f)) }
      if (glass) { bar.background = null
        holder.addView(GlassBox(this, v, back, dp(30).toFloat()).apply { addView(bar) }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(10), 0, dp(10), dp(4)) })
      } else if (actions.isNotEmpty()) o.addView(bar, lp(m = 10))
    } else {
      val bar = liquid(actions.map { it.first to it.second }, false, fg) { i, _ -> actions[i].third() }
      val pane = GlassBox(this, v, if (glass) back else mix(back, Color.WHITE, .12f), dp(35).toFloat()).apply { addView(bar) }
      if (glass) holder.addView(pane, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(10), 0, dp(10), dp(4)) })
      else if (actions.isNotEmpty()) o.addView(pane, lp(m = 10))
    }
    push(o)
  }
  private fun viewer(source: List<Shot>, start: Int) {
    if (start < 0) return
    val list = source.toMutableList()
    val pager = ViewPager2(this); val count = label("", 14f, true)
    pager.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
      override fun getItemCount() = list.size
      override fun onCreateViewHolder(p: ViewGroup, t: Int) = object : RecyclerView.ViewHolder(ScrollView(this@MainActivity).apply { layoutParams = ViewGroup.LayoutParams(-1, -1); isVerticalScrollBarEnabled = false }) {}
      override fun onBindViewHolder(h: RecyclerView.ViewHolder, n: Int) { detail(h.itemView as ScrollView, list[n].id) }
    }
    pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
      override fun onPageSelected(position: Int) { count.text = "${position + 1} of ${list.size}" } })
    pager.setCurrentItem(start, false); count.text = "${start + 1} of ${list.size}"
    fun id() = list[pager.currentItem].id
    sheet(pager, count, listOf(Triple(R.drawable.crop, "Crop", { edit(id(), false) }),
      Triple(R.drawable.save, "Save", { decode(id(), 0, true)?.let { save(it) }; Unit }),
      Triple(R.drawable.send, "Share", { share(id()) }),
      Triple(R.drawable.del, "Delete", { delete(listOf(id())) })), bg, ink, true)
    overlay?.tag = "view"
    val o = overlay!!
    onDeleted[o] = { val at = pager.currentItem; val before = list.take(at).count { it.id in deleting }
      if (list.removeAll { it.id in deleting }) {
        if (list.isEmpty()) { layers.remove(o); onDeleted.remove(o); root.removeView(o) }
        else { val next = (at - before).coerceIn(0, list.size - 1); pager.adapter?.notifyDataSetChanged(); pager.setCurrentItem(next, false); count.text = "${next + 1} of ${list.size}" }
      } }
  }
  private fun share(id: Long) { val u = Scanner.uri(id)
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, u)
      .apply { clipData = ClipData.newRawUri("", u) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share screenshot")) }
  private val noteStore by lazy { getSharedPreferences("notes", 0) }
  private fun detail(page: ScrollView, id: Long) {
    val c = column().apply { setPadding(dp(14), dp(4), dp(14), dp(110)) }
    page.removeAllViews(); page.addView(c); page.tag = id
    val iv = ImageView(this).apply { background = shape(card, 24); clipToOutline = true; adjustViewBounds = true; maxHeight = resources.displayMetrics.heightPixels * 56 / 100; elevation = dp(8).toFloat() }
    iv.setOnClickListener { full(id) }
    val frame = FrameLayout(this)
    frame.addView(iv, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL))
    listOf(Gravity.LEFT to -1, Gravity.RIGHT to 1).forEach { (side, step) ->
      frame.addView(View(this).apply { elevation = dp(9).toFloat(); outlineProvider = null
        contentDescription = if (step < 0) "Previous screenshot" else "Next screenshot"
        setOnClickListener { var up = page.parent; while (up != null && up !is ViewPager2) up = up.parent
          (up as? ViewPager2)?.let { it.setCurrentItem(it.currentItem + step, true) } }
      }, FrameLayout.LayoutParams(resources.displayMetrics.widthPixels / 5, -1, side))
    }
    c.addView(frame, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
    pool.execute { val b = decode(id, 0); runOnUiThread { if (page.tag == id) { if (b != null) iv.setImageBitmap(b) else toast("This image could not be opened.") } } }
    val read = text.has("$id"); val s = text.optString("$id"); val chat = Scanner.chats(this).optJSONObject("$id")
    fun panel(title: String) = column().apply { background = shape(mix(bg, card, .4f), 26); setPadding(dp(16), dp(10), dp(16), dp(14))
      addView(label(title, 13f, true).apply { setTextColor(accent) }); c.addView(this, lp()) }
    c.addView(label(if (read) titleOf(s, chat) else "Analyzing this screenshot", 24f, true))
    c.addView(icon(label(dateOf(this, id), 13f).apply { alpha = .65f }, R.drawable.clock))
    if (read) {
      val row = LinearLayout(this)
      detailTags(s).forEach { t -> row.addView(icon(button(t, card) { tagPage(t) }, R.drawable.tag), lp(-2)) }
      c.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
      val facts = describe(s)
      if (facts.isNotEmpty()) panel("Details").addView(label(facts, 14f).apply { setTextIsSelectable(true) })
      val msgs = chat?.optJSONArray("msgs")
      if ("Chats" in tagsOf(s) && msgs != null && msgs.length() > 0) {
        val p = panel("Conversation"); val name = chat!!.optString("name").ifEmpty { "Other person" }
        for (n in 0 until msgs.length()) { val m = msgs.getJSONArray(n); val mine = m.getBoolean(0)
          p.addView(label((if (mine) "You" else name) + "\n" + m.getString(1), 14f).apply { setTextIsSelectable(true)
            background = shape(if (mine) card else bg, 18); setPadding(dp(14), dp(8), dp(14), dp(10)); maxWidth = dp(260) },
            LinearLayout.LayoutParams(-2, -2).apply { gravity = if (mine) Gravity.END else Gravity.START; topMargin = dp(8) }) }
      } else if (s.isNotBlank() && prefs.getBoolean("screenText", true)) panel("Text on screen").addView(label(s, 14f).apply { setTextIsSelectable(true) })
    }
    val note = noteStore.getString("$id", "")!!
    if (note.isNotEmpty()) panel("Personal note").addView(label(note))
    c.addView(button(if (note.isEmpty()) "Add personal note" else "Edit note", card) {
      val e = EditText(this).apply { typeface = face(); setText(note); hint = "Your note"; setTextColor(ink); setHintTextColor(Color.GRAY); background = shape(card, 18); minLines = 3; setPadding(dp(16), dp(14), dp(16), dp(14)) }
      popup("Personal note", e, "Save") { noteStore.edit().putString("$id", e.text.toString().trim()).apply(); detail(page, id) }
    }, lp())
  }
  private fun icon(v: TextView, r: Int) = v.apply { setCompoundDrawablesRelativeWithIntrinsicBounds(r, 0, 0, 0); compoundDrawablePadding = dp(8); compoundDrawableTintList = ColorStateList.valueOf(ink) }
  private val onDeleted = HashMap<View, () -> Unit>()
  private fun findGrid(v: View): RecyclerView? = if (v is RecyclerView) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { findGrid(g.getChildAt(it)) } }
  private fun keepScroll(rebuild: () -> Unit) {
    val state = findGrid(body)?.layoutManager?.onSaveInstanceState()
    rebuild()
    if (state != null) findGrid(body)?.layoutManager?.onRestoreInstanceState(state)
  }
  private fun tagPage(t: String) {
    val list = shots.filter { text.has("${it.id}") && t in detailTags(text.optString("${it.id}")) }
    sheet(grid(list, "cols"), label("$t (${list.size})", 18f, true), listOf(Triple(R.drawable.x, "Close", { close() })), bg, ink)
    overlay?.tag = "tag:$t"
    val o = overlay!!
    onDeleted[o] = { findGrid(o)?.let { old -> val holder = old.parent as ViewGroup; val state = old.layoutManager?.onSaveInstanceState()
      val fresh = grid(shots.filter { text.has("${it.id}") && t in detailTags(text.optString("${it.id}")) }, "cols")
      holder.addView(fresh, holder.indexOfChild(old), old.layoutParams); holder.removeView(old)
      if (state != null) fresh.layoutManager?.onRestoreInstanceState(state) } }
  }
  private var deleting = listOf<Long>()
  private fun delete(ids: List<Long>) { deleting = ids
    startIntentSenderForResult(MediaStore.createDeleteRequest(contentResolver, ids.map { Scanner.uri(it) }).intentSender, 7, null, 0, 0, 0) }
  override fun onActivityResult(q: Int, r: Int, d: Intent?) {
    if (q != 7 || r != RESULT_OK) return
    noteStore.edit().apply { deleting.forEach { remove("$it") } }.apply()
    clearSelection()
    shots = shots.filter { it.id !in deleting }
    keepScroll { show(page, false) }
    onDeleted.values.toList().forEach { it() }
    toast("Deleted"); load(false); updateWidgets(this)
  }

  private val classicStyle get() = prefs.getString("nav", "Lens") == "Classic"
  // 3-dot and aspect ratio menus: drawn inside the screen so blur and lens can see what is behind
  private fun menuLayer(items: List<Pair<Int, String>>, pick: (Int) -> Unit) {
    val behind = overlay ?: body
    val scrim = FrameLayout(this).apply { setBackgroundColor(0x55000000); isClickable = true; elevation = dp(24).toFloat(); setOnClickListener { close() } }
    val list = liquid(items, true, Color.WHITE) { i, _ -> close(); pick(i) }
    val box = GlassBox(this, behind, hex("2A2623"), dp(28).toFloat()).apply { lensTint = 0x90; isClickable = true; addView(list) }
    scrim.addView(capped(box), FrameLayout.LayoutParams(dp(260), -2, Gravity.CENTER))
    push(scrim); box.postInvalidateDelayed(340)
  }
  private fun classicMenu(title: String, names: List<Pair<Int, String>>, pick: (Int) -> Unit) {
    var d: Dialog? = null; val list = column()
    names.forEachIndexed { i, (res, name) -> val b = button(name, card) { d?.dismiss(); pick(i) }; if (res != 0) icon(b, res); list.addView(b, lp()) }
    d = popup(title, capped(list))
  }
  private fun editMore(c: CropView) {
    val items = listOf(R.drawable.rot to "Rotate", R.drawable.reset to "Reset", R.drawable.aspect to "Aspect ratio")
    val run: (Int) -> Unit = { i -> when (i) { 0 -> c.rotate(); 1 -> c.reset(); else -> aspects(c) } }
    if (classicStyle) classicMenu("More", items, run) else menuLayer(items, run)
  }
  private fun aspects(c: CropView) {
    val ratios = listOf("Free" to 0f, "Original" to -1f, "1:1" to 1f, "4:3" to 4f / 3f, "3:4" to 3f / 4f, "16:9" to 16f / 9f, "9:16" to 9f / 16f)
    val names = ratios.map { 0 to it.first }
    val run: (Int) -> Unit = { i -> c.aspect(ratios[i].second) }
    if (classicStyle) classicMenu("Aspect ratio", names, run) else menuLayer(names, run)
  }
  private fun capped(content: View): ScrollView = object : ScrollView(this) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(resources.displayMetrics.heightPixels * 55 / 100, View.MeasureSpec.AT_MOST))
  }.apply { isVerticalScrollBarEnabled = false; addView(content) }
  private fun edit(id: Long, more: Boolean) {
    val b = decode(id, 0, true) ?: return toast("This image could not be opened.")
    val c = CropView(this, b, accent)
    sheet(c, label("Drag corners or edges", 14f, true), listOf(Triple(R.drawable.apply, "Apply", { c.crop() }), Triple(R.drawable.more, "More", { editMore(c) }),
      Triple(R.drawable.save, "Save", { save(c.result()) })))
    overlay?.tag = "edit"
    if (more) editMore(c)
  }
  private fun save(b: Bitmap) {
    val names = listOf("SnapSift") + folders()
    val options = column(); val d = popup("Save to", ScrollView(this).apply { addView(options) })
    names.indices.forEach { i -> options.addView(button(names[i], card) {
      d.dismiss()
      try {
        val values = ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, "SnapSift_${System.currentTimeMillis()}.png")
          put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
          put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/SnapSift" + if (i == 0) "" else "/${names[i]}") }
        val u = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        toast("Saved to Gallery"); if (overlay?.tag == "edit") close(); load()
      } catch (e: Exception) { toast("Could not save. Check free space and try again.") }
    }, lp()) }
  }

  private fun appSettings() = startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
  private fun openLink(url: String) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { toast("No app can open this link") } }
  private fun feedback() {
    val body = "Hello,\n\nMy feedback:\n\n\nWhat I expected:\n\n\n---\nApp: SnapSift 2.10.0\nDevice: ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid: ${Build.VERSION.RELEASE}"
    try { startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:wavoflo@gmail.com?subject=" + Uri.encode("SnapSift feedback") + "&body=" + Uri.encode(body)))) }
    catch (e: Exception) { toast("No email app found") }
  }
  private fun web() = startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/akhil-rashed")))
  private fun info(t: String, m: String) { popup(t, label(m)) }
  private fun settings(v: LinearLayout) {
    val s = column().apply { setPadding(0, 0, 0, dp(130)) }
    v.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(s) }, LinearLayout.LayoutParams(-1, 0, 1f))
    fun set(k: String, value: Any) { prefs.edit().apply { if (k == "theme" || k == "mode") putString("skin", "Classic"); if (value is Int) putInt(k, value) else putString(k, value.toString()) }.apply(); build(); root.requestApplyInsets() }
    fun head(t: String) = s.addView(label(t, 18f, true), lp())
    head("Theme")
    themes.indices.chunked(6).forEach { r -> val row = LinearLayout(this)
      r.forEach { i -> row.addView(View(this).apply { background = press(hex(themes[i].split(" ")[1]), 30); if (i == prefs.getInt("theme", 0)) foreground = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(3), accent) }
        setOnClickListener { set("theme", i) } }, lp(dp(42), dp(42), 5)) }
      s.addView(row) }
    head("App theme"); chips(s, skinNames, prefs.getString("skin", "Classic")!!) { set("skin", it) }
    head("Navigation bar"); chips(s, listOf("Liquid", "Classic", "Lens"), prefs.getString("nav", "Lens")!!) { set("nav", it) }
    head("Appearance"); chips(s, listOf("auto", "light", "dark"), prefs.getString("mode", "auto")!!) { set("mode", it) }
    head("Font"); chips(s, listOf("sans-serif", "serif", "casual", "sans-serif-condensed"), prefs.getString("font", "sans-serif")!!) { set("font", it) }
    head("Preview size")
    listOf("home" to "Home", "search" to "Search", "cols" to "Collections").forEach { (k, n) ->
      s.addView(label(n))
      val box = View(this).apply { background = shape(card, 12) }
      fun size(d: Int) { box.layoutParams = lp(dp(d * 2 / 5), dp(d * 3 / 5)) }
      s.addView(GlassSlider(this, 90, 260, prefs.getInt(k, 150), prefs.getString("nav", "Lens")!!, accent, card) { p -> size(p); prefs.edit().putInt(k, p).apply() }
        .apply { contentDescription = "$n preview size" }, lp())
      size(prefs.getInt(k, 150)); s.addView(box) }
    fun toggle(title: String, key: String, def: Boolean = true, change: (Boolean) -> Unit = {}) = s.addView(Switch(this).apply { text = title; textSize = 15f; typeface = face(); setTextColor(ink)
      background = glass(); setPadding(dp(22), dp(16), dp(18), dp(16)); isChecked = prefs.getBoolean(key, def)
      setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply(); change(on) } }, lp(m = 5))
    head("Analysis")
    toggle("Analyze screenshots on app open", "onOpen")
    toggle("Background analysis", "bg") { schedule() }
    toggle("Analysis notifications", "notify")
    head("Display")
    toggle("High quality previews", "hq", false) { cache.evictAll() }
    toggle("Blur effect (Android 12 and above)", "blur")
    toggle("Smooth animations", "anim")
    toggle("Recent stack on home", "stack")
    toggle("Screen text in details", "screenText")
    label("Sort order").also { s.addView(it) }; chips(s, listOf("Newest", "Oldest"), prefs.getString("sort", "Newest")!!) { set("sort", it); load(false) }
    head("Data")
    s.addView(button("Analyze all screenshots again", card) { popup("Analyze again?", label("All screenshots are read again."), "Start") {
      io.execute { File(filesDir, "index4.json").delete(); File(filesDir, "chats2.json").delete(); runOnUiThread { load(true, true) } } } }, lp())
    s.addView(button("Clear personal notes", card) { popup("Clear all notes?", label("This cannot be undone."), "Clear") { noteStore.edit().clear().apply(); toast("Notes cleared") } }, lp())
    head("More")
    val privacy = "Screenshots and their text stay on this device. No internet permission, accounts or tracking."
    listOf<Pair<String, () -> Unit>>("Manage collection folders" to { remember(); page = 2; folder = null; build(); root.requestApplyInsets() }, "Scan for new screenshots" to { load(true, true); toast("Checking") }, "Photo permission" to { appSettings(); Unit },
      "Share this app" to { openLink("https://github.com/akhil-rashed/SnapShift/releases") },
      "About this app" to { popup("About this app", capped(label(ABOUT))); Unit }, "Send us feedback" to { feedback() }, "Privacy Policy" to { info("Privacy Policy", privacy) },
      "Terms of Service" to { info("Terms of Service", "Provided as is. Keep backups of important images. Deleting a folder deletes its images.") },
      "Open Source Licenses" to { info("Licenses", "AndroidX and Kotlin: Apache License 2.0. ML Kit: ML Kit Terms of Service.") },
      "Developer: Akhil Rashed" to { web() }, "GitHub: @akhil-rashed" to { web() })
      .forEachIndexed { i, a -> val tint = mix(card, bg, i / 10f) and 0x00FFFFFF or (0xB0 shl 24)
        s.addView(label(a.first, 16f).apply { gravity = Gravity.CENTER_VERTICAL; background = press(tint, 28); elevation = dp(2).toFloat(); outlineProvider = ViewOutlineProvider.BACKGROUND
          setPadding(dp(22), dp(20), dp(18), dp(20)); compoundDrawablePadding = dp(20)
          setCompoundDrawablesWithIntrinsicBounds(listOf(R.drawable.s0, R.drawable.s1, R.drawable.s2, R.drawable.s3, R.drawable.s10, R.drawable.s4, R.drawable.s5, R.drawable.s6, R.drawable.s7, R.drawable.s8, R.drawable.s9)[i], 0, 0, 0)
          compoundDrawableTintList = ColorStateList.valueOf(accent); setOnClickListener { a.second() }; spring(this) }, lp(m = 5)) }
    s.addView(ImageView(this).apply { setImageResource(R.drawable.logo); setColorFilter(accent) }, lp(-1, dp(48)))
    s.addView(label("SnapSift", 18f, true).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER }, lp())
    s.addView(label("Your screenshots, finally findable.").apply { gravity = Gravity.CENTER }, lp())
  }
}
