package com.example.glasslauncher

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

class MainActivity : Activity() {

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val COLUMNS = 4
        const val CELL_HEIGHT_DP = 98
        const val HEADER_ROWS = 2
        const val ICON_DP = 60
    }

    private sealed class Page {
        class Grid(val apps: List<AppInfo>, val first: Boolean) : Page()
        class Library(val groups: List<Pair<Category, List<AppInfo>>>) : Page()
    }

    private enum class OverlayMode { SEARCH, FOLDER }

    private class PageHolder(val container: FrameLayout) : RecyclerView.ViewHolder(container)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pageAdapter = PageAdapter()

    private lateinit var repo: AppRepository
    private lateinit var dockStore: DockStore
    private lateinit var gestureDetector: GestureDetector

    private lateinit var root: FrameLayout
    private lateinit var pager: ViewPager2
    private lateinit var dots: PageDotsView
    private lateinit var bottomColumn: LinearLayout
    private lateinit var dockBar: LinearLayout
    private lateinit var doneButton: TextView
    private lateinit var overlay: FrameLayout
    private lateinit var overlayContent: LinearLayout
    private lateinit var searchField: EditText
    private lateinit var overlayTitle: TextView
    private lateinit var overlayGrid: LinearLayout

    private var allApps: List<AppInfo> = emptyList()
    private var dockKeys: List<String> = emptyList()
    private var pages: List<Page> = emptyList()
    private var editing = false
    private var overlayMode = OverlayMode.SEARCH
    private var topInset = 0
    private var bottomInset = 0
    private var rows = 5
    private var loadGeneration = 0

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            mainHandler.removeCallbacks(reloadRunnable)
            mainHandler.postDelayed(reloadRunnable, 300)
        }
    }
    private val reloadRunnable = Runnable { reloadApps() }

    // ───────────────────────── Yaşam döngüsü ─────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = AppRepository(this)
        dockStore = DockStore(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false

        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null || editing || overlay.visibility == View.VISIBLE) return false
                val dy = e2.y - e1.y
                val dx = e2.x - e1.x
                if (e1.y > dp(40) && e1.y < root.height * 0.7f &&
                    dy > dp(100) && abs(dy) > abs(dx) * 1.6f && velocityY > 900f
                ) {
                    openSearch()
                    return true
                }
                return false
            }
        })

        buildUi()
        setContentView(root)
        ViewCompat.requestApplyInsets(root)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageReceiver, filter, ContextCompat.RECEIVER_EXPORTED)

        reloadApps()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Home tuşuna basıldı: önce açık olan şeyleri kapat, sonra ilk sayfaya dön.
        if (intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            when {
                overlay.visibility == View.VISIBLE -> closeOverlay(immediate = true)
                editing -> setEditing(false)
                pager.currentItem != 0 -> pager.setCurrentItem(0, true)
            }
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when {
            overlay.visibility == View.VISIBLE -> closeOverlay()
            editing -> setEditing(false)
            pager.currentItem != 0 -> pager.setCurrentItem(0, true)
            // Launcher'da geri tuşu bir şey yapmaz.
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    // ───────────────────────── Arayüz iskeleti ─────────────────────────

    private fun buildUi() {
        root = FrameLayout(this)

        dots = PageDotsView(this)

        pager = ViewPager2(this).apply {
            adapter = pageAdapter
            offscreenPageLimit = 1
            setPageTransformer { page, position ->
                val a = abs(position).coerceAtMost(1f)
                page.alpha = 1f - 0.6f * a
                val s = 1f - 0.08f * a
                page.scaleX = s
                page.scaleY = s
            }
            registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    dots.selected = position
                }
            })
            addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (bottom - top != oldBottom - oldTop || right - left != oldRight - oldLeft) {
                    post { rebuildPages() }
                }
            }
        }

        val searchPill = TextView(this).apply {
            text = getString(R.string.search)
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            minWidth = dp(120)
            setPadding(dp(16), 0, dp(16), 0)
            compoundDrawablePadding = dp(6)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0)
            background = rounded(0x40FFFFFF, dp(17))
            setOnClickListener { openSearch() }
        }

        dockBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(0x4DFFFFFF, dp(32))
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }

        bottomColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(dots, LinearLayout.LayoutParams(WRAP, WRAP))
            addView(searchPill, LinearLayout.LayoutParams(WRAP, dp(34)).apply {
                topMargin = dp(4)
                bottomMargin = dp(14)
            })
            addView(dockBar, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                marginStart = dp(12)
                marginEnd = dp(12)
            })
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(pager, LinearLayout.LayoutParams(MATCH, 0, 1f))
            addView(bottomColumn, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        root.addView(column, FrameLayout.LayoutParams(MATCH, MATCH))

        doneButton = TextView(this).apply {
            text = getString(R.string.done)
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(18), dp(8), dp(18), dp(8))
            background = rounded(0x66FFFFFF, dp(20))
            visibility = View.GONE
            setOnClickListener { setEditing(false) }
        }
        root.addView(doneButton, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END).apply {
            marginEnd = dp(16)
            topMargin = dp(10)
        })

        buildOverlay()
        root.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            topInset = bars.top
            bottomInset = bars.bottom
            bottomColumn.setPadding(0, 0, 0, bottomInset + dp(6))
            overlayContent.setPadding(dp(20), topInset + dp(12), dp(20), max(bottomInset, ime.bottom))
            (doneButton.layoutParams as FrameLayout.LayoutParams).topMargin = topInset + dp(10)
            doneButton.requestLayout()
            insets
        }
    }

    private fun buildOverlay() {
        overlay = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            setOnClickListener { closeOverlay() }
        }

        searchField = EditText(this).apply {
            hint = getString(R.string.search)
            setHintTextColor(0x99FFFFFF.toInt())
            setTextColor(Color.WHITE)
            textSize = 17f
            maxLines = 1
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = rounded(0x33FFFFFF, dp(14))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            doAfterTextChanged { if (overlayMode == OverlayMode.SEARCH) renderSearch() }
        }

        overlayTitle = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }

        overlayGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(overlayGrid, FrameLayout.LayoutParams(MATCH, WRAP))
        }

        overlayContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(searchField, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(overlayTitle, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = dp(12) })
        }
        overlay.addView(overlayContent, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    // ───────────────────────── Veri ─────────────────────────

    private fun reloadApps() {
        val generation = ++loadGeneration
        Thread {
            val apps = repo.load()
            runOnUiThread {
                if (generation != loadGeneration || isDestroyed) return@runOnUiThread
                allApps = apps
                dockKeys = dockStore.load(apps)
                rebuildPages()
                buildDock()
                if (overlay.visibility == View.VISIBLE) refreshOverlay()
            }
        }.start()
    }

    private fun rebuildPages() {
        val height = pager.height
        if (height <= 0) return

        rows = max(4, (height - topInset - dp(12)) / dp(CELL_HEIGHT_DP))
        val gridApps = allApps.filter { it.key !in dockKeys }
        val firstCapacity = (rows - HEADER_ROWS) * COLUMNS
        val capacity = rows * COLUMNS

        val list = mutableListOf<Page>()
        list += Page.Grid(gridApps.take(firstCapacity), first = true)
        var rest = gridApps.drop(firstCapacity)
        while (rest.isNotEmpty()) {
            list += Page.Grid(rest.take(capacity), first = false)
            rest = rest.drop(capacity)
        }
        val groups = Category.values().mapNotNull { c ->
            val inCategory = allApps.filter { it.category == c }
            if (inCategory.isEmpty()) null else c to inCategory
        }
        list += Page.Library(groups)

        pages = list
        pageAdapter.notifyDataSetChanged()
        dots.count = list.size
        dots.selected = pager.currentItem.coerceAtMost(list.size - 1)
    }

    private fun buildDock() {
        dockBar.removeAllViews()
        val dockApps = dockKeys.mapNotNull { k -> allApps.firstOrNull { it.key == k } }
        dockApps.forEach {
            dockBar.addView(
                createCell(it, showLabel = false, inDock = true),
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        }
        repeat(DockStore.MAX - dockApps.size) {
            dockBar.addView(View(this), LinearLayout.LayoutParams(0, dp(ICON_DP), 1f))
        }
    }

    // ───────────────────────── Sayfalar ─────────────────────────

    private inner class PageAdapter : RecyclerView.Adapter<PageHolder>() {
        override fun getItemCount() = pages.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val container = FrameLayout(parent.context)
            container.layoutParams = RecyclerView.LayoutParams(MATCH, MATCH)
            return PageHolder(container)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            holder.container.removeAllViews()
            val view = when (val page = pages[position]) {
                is Page.Grid -> buildGridPage(page)
                is Page.Library -> buildLibraryPage(page)
            }
            holder.container.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
        }
    }

    private fun buildGridPage(page: Page.Grid): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), topInset + dp(12), dp(12), 0)
            setOnLongClickListener {
                if (!editing) setEditing(true)
                true
            }
            setOnClickListener { if (editing) setEditing(false) }
        }
        if (page.first) {
            column.addView(
                buildHeaderWidget(),
                LinearLayout.LayoutParams(MATCH, dp(HEADER_ROWS * CELL_HEIGHT_DP - 12)).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(8))
                }
            )
        }
        addAppRows(column, page.apps, interactive = true)
        return column
    }

    private fun addAppRows(parent: LinearLayout, apps: List<AppInfo>, interactive: Boolean) {
        apps.chunked(COLUMNS).forEach { rowApps ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowApps.forEach { app ->
                row.addView(
                    createCell(app, interactive = interactive),
                    LinearLayout.LayoutParams(0, dp(CELL_HEIGHT_DP), 1f)
                )
            }
            repeat(COLUMNS - rowApps.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(CELL_HEIGHT_DP), 1f))
            }
            parent.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun buildHeaderWidget(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(0x33FFFFFF, dp(24))
            setPadding(dp(22), dp(12), dp(22), dp(12))
        }
        val clock = TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "HH:mm"
            textSize = 58f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            includeFontPadding = false
        }
        val date = TextClock(this).apply {
            format12Hour = "EEEE, d MMMM"
            format24Hour = "EEEE, d MMMM"
            textSize = 17f
            setTextColor(0xCCFFFFFF.toInt())
        }
        card.addView(clock, LinearLayout.LayoutParams(WRAP, WRAP))
        card.addView(date, LinearLayout.LayoutParams(WRAP, WRAP))
        return card
    }

    private fun buildLibraryPage(page: Page.Library): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), topInset + dp(16), dp(16), dp(24))
        }
        column.addView(TextView(this).apply {
            text = getString(R.string.app_library)
            setTextColor(Color.WHITE)
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(6f, 0f, 1f, 0x66000000)
            setPadding(dp(6), 0, 0, dp(8))
        }, LinearLayout.LayoutParams(MATCH, WRAP))

        page.groups.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { (category, apps) ->
                row.addView(
                    buildCategoryTile(category, apps),
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(6), dp(8), dp(6), dp(8)) }
                )
            }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            column.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        return ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(column, FrameLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun buildCategoryTile(category: Category, apps: List<AppInfo>): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0x40FFFFFF, dp(24))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { openFolder(category, apps) }
        }
        apps.take(4).chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { app ->
                row.addView(createMiniIcon(app), LinearLayout.LayoutParams(0, dp(54), 1f))
            }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, dp(54), 1f))
            tile.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        val title = TextView(this).apply {
            text = getString(category.title)
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            maxLines = 1
            setShadowLayer(4f, 0f, 1f, 0x99000000.toInt())
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tile, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(title, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
        }
    }

    private fun createMiniIcon(app: AppInfo): View = ImageView(this).apply {
        setImageBitmap(app.icon)
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(4), dp(4), dp(4), dp(4))
        setOnClickListener { launch(app, this) }
        setOnLongClickListener {
            showMenu(this, app)
            true
        }
    }

    // ───────────────────────── Uygulama hücresi ─────────────────────────

    private fun createCell(
        app: AppInfo,
        showLabel: Boolean = true,
        inDock: Boolean = false,
        interactive: Boolean = true
    ): View {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            if (showLabel) setPadding(dp(2), dp(8), dp(2), dp(4))
        }

        val iconFrame = FrameLayout(this)
        val icon = ImageView(this).apply { setImageBitmap(app.icon) }
        iconFrame.addView(icon, FrameLayout.LayoutParams(MATCH, MATCH))

        val showBadge = editing && interactive
        if (showBadge) {
            val badge = TextView(this).apply {
                text = if (inDock) "−" else "+"
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xE6555555.toInt())
                }
            }
            iconFrame.addView(badge, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.TOP or Gravity.START))
        }
        cell.addView(iconFrame, LinearLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP)))

        if (showLabel) {
            cell.addView(TextView(this).apply {
                text = app.label
                setTextColor(Color.WHITE)
                textSize = 11f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setShadowLayer(4f, 0f, 1f, 0x99000000.toInt())
            }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(5) })
        }

        cell.setOnClickListener {
            if (editing && interactive) {
                toggleDock(app)
            } else {
                if (overlay.visibility == View.VISIBLE) closeOverlay(immediate = true)
                launch(app, icon)
            }
        }
        cell.setOnLongClickListener {
            showMenu(cell, app)
            true
        }
        cell.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }
            false
        }
        if (showBadge) attachJiggle(cell)
        return cell
    }

    /** Düzenleme modundaki hafif titreme animasyonu. */
    private fun attachJiggle(v: View) {
        val dir = if (Random.nextBoolean()) 1f else -1f
        val anim = ObjectAnimator.ofFloat(v, View.ROTATION, -1.8f * dir, 1.8f * dir).apply {
            duration = 110L + Random.nextLong(0L, 40L)
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            startDelay = Random.nextLong(0L, 60L)
        }
        v.doOnAttach { anim.start() }
        v.doOnDetach {
            anim.cancel()
            v.rotation = 0f
        }
    }

    // ───────────────────────── Eylemler ─────────────────────────

    private fun launch(app: AppInfo, anchor: View) {
        try {
            val options = ActivityOptions.makeScaleUpAnimation(anchor, 0, 0, anchor.width, anchor.height)
            startActivity(app.launchIntent(), options.toBundle())
        } catch (e: Exception) {
            Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showMenu(anchor: View, app: AppInfo) {
        val inDock = app.key in dockKeys
        val popup = PopupMenu(this, anchor)
        if (!editing) popup.menu.add(0, 1, 0, getString(R.string.edit_home))
        popup.menu.add(0, 2, 1, getString(if (inDock) R.string.remove_from_dock else R.string.add_to_dock))
        popup.menu.add(0, 3, 2, getString(R.string.app_info))
        popup.menu.add(0, 4, 3, getString(R.string.uninstall))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> setEditing(true)
                2 -> toggleDock(app)
                3 -> startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                4 -> startActivity(
                    Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            true
        }
        popup.show()
    }

    private fun toggleDock(app: AppInfo) {
        val keys = dockKeys.toMutableList()
        if (!keys.remove(app.key)) {
            if (keys.size >= DockStore.MAX) {
                Toast.makeText(this, R.string.dock_full, Toast.LENGTH_SHORT).show()
                return
            }
            keys.add(app.key)
        }
        dockKeys = keys
        dockStore.save(keys)
        rebuildPages()
        buildDock()
        if (overlay.visibility == View.VISIBLE) refreshOverlay()
    }

    private fun setEditing(on: Boolean) {
        if (editing == on) return
        if (on && overlay.visibility == View.VISIBLE) closeOverlay(immediate = true)
        editing = on
        doneButton.visibility = if (on) View.VISIBLE else View.GONE
        pageAdapter.notifyDataSetChanged()
        buildDock()
    }

    // ───────────────────────── Arama ve klasör paneli ─────────────────────────

    private fun openSearch() {
        if (overlay.visibility == View.VISIBLE) return
        overlayMode = OverlayMode.SEARCH
        searchField.visibility = View.VISIBLE
        overlayTitle.visibility = View.GONE
        searchField.setText("")
        showOverlay()
        renderSearch()
        searchField.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(searchField, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun openFolder(category: Category, apps: List<AppInfo>) {
        if (overlay.visibility == View.VISIBLE) return
        overlayMode = OverlayMode.FOLDER
        searchField.visibility = View.GONE
        overlayTitle.visibility = View.VISIBLE
        overlayTitle.text = getString(category.title)
        folderCategory = category
        showOverlay()
        renderOverlayApps(apps)
    }

    private var folderCategory: Category? = null

    private fun refreshOverlay() {
        when (overlayMode) {
            OverlayMode.SEARCH -> renderSearch()
            OverlayMode.FOLDER -> {
                val c = folderCategory ?: return
                renderOverlayApps(allApps.filter { it.category == c })
            }
        }
    }

    private fun showOverlay() {
        overlay.animate().cancel()
        overlay.alpha = 0f
        overlay.visibility = View.VISIBLE
        overlay.animate().alpha(1f).setDuration(160).start()
        if (Build.VERSION.SDK_INT >= 31) runCatching { window.setBackgroundBlurRadius(60) }
    }

    private fun closeOverlay(immediate: Boolean = false) {
        if (overlay.visibility != View.VISIBLE) return
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchField.windowToken, 0)
        if (Build.VERSION.SDK_INT >= 31) runCatching { window.setBackgroundBlurRadius(0) }
        overlay.animate().cancel()
        if (immediate) {
            overlay.visibility = View.GONE
        } else {
            overlay.animate().alpha(0f).setDuration(140).withEndAction {
                overlay.visibility = View.GONE
            }.start()
        }
    }

    private fun renderSearch() {
        val q = normalize(searchField.text.toString().trim())
        val results = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter { normalize(it.label).contains(q) }
                .sortedBy { if (normalize(it.label).startsWith(q)) 0 else 1 }
        }
        renderOverlayApps(results)
    }

    private fun renderOverlayApps(apps: List<AppInfo>) {
        overlayGrid.removeAllViews()
        if (apps.isEmpty()) {
            overlayGrid.addView(TextView(this).apply {
                text = getString(R.string.no_results)
                setTextColor(0xCCFFFFFF.toInt())
                textSize = 16f
                gravity = Gravity.CENTER
                setPadding(0, dp(40), 0, 0)
            }, LinearLayout.LayoutParams(MATCH, WRAP))
            return
        }
        addAppRows(overlayGrid, apps, interactive = false)
    }

    /** Türkçe karakterleri ve aksanları yok sayarak karşılaştırma için metni sadeleştirir. */
    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace('ı', 'i')

    // ───────────────────────── Yardımcılar ─────────────────────────

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun rounded(color: Int, radiusPx: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx.toFloat()
    }
}
