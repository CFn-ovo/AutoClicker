package io.github.autoclicker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.widget.FrameLayout
import android.graphics.Typeface
import android.view.ViewConfiguration
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.math.abs

class ClickService : AccessibilityService() {
    companion object {
        var instance: ClickService? = null
        val status = MutableStateFlow("未连接")
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val lock = Mutex()
    private val dao get() = (application as ClickerApp).db.dao()
    private val settings get() = (application as ClickerApp).settings
    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private var panel: View? = null
    private var ball: View? = null
    private var ballX = -1
    private var ballY = -1
    private var statusLabel: TextView? = null
    private var statusJob: Job? = null
    private var runJob: Job? = null
    private var planId = 0
    private var paused = false
    private val markers = mutableListOf<Pair<View, WindowManager.LayoutParams>>()
    private val running get() = runJob?.isActive == true
    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    private fun bg(color: Int, radius: Float, stroke: Int = Color.TRANSPARENT) = GradientDrawable().apply { setColor(color); cornerRadius = radius; if (stroke != Color.TRANSPARENT) setStroke(dp(2), stroke) }
    private fun glass(radius: Int, tinted: Boolean = false): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            if (tinted) intArrayOf(0xB761AAFF.toInt(), 0x9A286BD4.toInt(), 0xA3214993.toInt())
            else intArrayOf(0x858D969F.toInt(), 0x74515861, 0x86505B63.toInt())).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0xA5FFFFFF.toInt())
        }
    private fun params(width: Int, height: Int) = WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }

    override fun onServiceConnected() { instance = this; status.value = "服务已连接"; showOverlay() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { stopRun() }
    override fun onDestroy() { stopRun(); closeOverlay(); if (instance === this) { instance = null; status.value = "服务未连接" }; scope.cancel(); super.onDestroy() }

    fun showOverlay() {
        scope.launch {
            lock.withLock {
                try {
                    if (planId == 0) {
                        val existing = dao.planByName("悬浮点击")
                        if (existing == null) {
                            planId = dao.addPlan(Plan(name = "悬浮点击")).toInt()
                            val dm = resources.displayMetrics
                            dao.addStep(Step(planId = planId, position = 0, kind = "点击", x = dm.widthPixels / 2, y = dm.heightPixels / 2))
                        } else planId = existing.id
                    }
                    if (panel == null && ball == null) showBall()
                    if (!running) { refreshMarkers(); status.value = "悬浮窗已开启：拖动圆点设置点击位置" }
                } catch (e: Exception) { status.value = "悬浮窗开启失败：${e.message}" }
            }
        }
    }
    fun reloadMenu() { scope.launch { if (panel != null) { removePanel(); makePanel(settings.overlay.first()) } } }
    private fun screenWidth(): Int = resources.displayMetrics.widthPixels
    private fun screenHeight(): Int = resources.displayMetrics.heightPixels
    private fun showBall() {
        if (ball != null) return
        val size = dp(58)
        if (ballX < 0) ballX = (screenWidth() - size - dp(8)).coerceAtLeast(0)
        if (ballY < 0) ballY = dp(180)
        val lp = params(size, size).apply { x=ballX; y=ballY }
        val outer = bg(0x9C11151D.toInt(), size.toFloat(), 0x77FFFFFF)
        val middle = bg(0x8FE9EDF3.toInt(), size.toFloat())
        val core = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xF8FFFFFF.toInt(), 0xD3DFE4EA.toInt())).apply { cornerRadius=size.toFloat() }
        val layers = LayerDrawable(arrayOf(outer, middle, core)).apply {
            setLayerInset(1, dp(9), dp(9), dp(9), dp(9))
            setLayerInset(2, dp(15), dp(15), dp(15), dp(15))
        }
        val view = View(this).apply { background=layers; contentDescription="悬浮球，点击打开控制中心，拖动调整位置"; elevation=dp(6).toFloat() }
        view.setOnTouchListener(object : View.OnTouchListener {
            var sx=0f; var sy=0f; var ox=0; var oy=0; var moved=false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when(e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { sx=e.rawX; sy=e.rawY; ox=lp.x; oy=lp.y; moved=false; return true }
                    MotionEvent.ACTION_MOVE -> {
                        val dx=e.rawX-sx; val dy=e.rawY-sy
                        if (abs(dx)>ViewConfiguration.get(this@ClickService).scaledTouchSlop || abs(dy)>ViewConfiguration.get(this@ClickService).scaledTouchSlop) moved=true
                        if (moved) { lp.x=(ox+dx.toInt()).coerceIn(0,(screenWidth()-size).coerceAtLeast(0)); lp.y=(oy+dy.toInt()).coerceIn(0,(screenHeight()-size-dp(30)).coerceAtLeast(0)); runCatching { wm.updateViewLayout(view,lp) } }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (moved) { lp.x=if (lp.x+size/2 < screenWidth()/2) dp(6) else (screenWidth()-size-dp(6)).coerceAtLeast(0); ballX=lp.x; ballY=lp.y; runCatching { wm.updateViewLayout(view,lp) } }
                        else { v.performClick(); scope.launch { removeBall(); makePanel(settings.overlay.first()) } }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> return true
                }; return false
            }
        })
        wm.addView(view,lp); ball=view
    }
    private fun removeBall() { ball?.let { runCatching { wm.removeView(it) } }; ball=null }
    private fun collapsePanel() { removePanel(); showBall() }
    private fun makePanel(config: OverlayConfig) {
        if (panel != null) return
        val width = minOf(dp(328), (screenWidth()-dp(32)).coerceAtLeast(dp(240)))
        val box = LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(dp(14),dp(14),dp(14),dp(14))
            background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x68444A50,0x783B4148)).apply { cornerRadius=dp(32).toFloat(); setStroke(dp(1),0x88FFFFFF.toInt()) }
            elevation=dp(12).toFloat(); clipToOutline=true
        }
        val lp = params(width, WindowManager.LayoutParams.WRAP_CONTENT).apply {
            x=((screenWidth()-width)/2).coerceAtLeast(0); y=dp(120)
            if (Build.VERSION.SDK_INT >= 31) { flags=flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND; setBlurBehindRadius(dp(30)) }
        }
        fun text(label: String, size: Float, color: Int=Color.WHITE) = TextView(this).apply { text=label; textSize=size; setTextColor(color); includeFontPadding=false; setShadowLayer(dp(2).toFloat(),0f,dp(1).toFloat(),0x88000000.toInt()) }
        val header=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL; orientation=LinearLayout.HORIZONTAL }
        val titleBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        titleBox.addView(text("连点控制中心", 19f).apply { typeface=Typeface.DEFAULT_BOLD })
        statusLabel=text(status.value, 11f, 0xC8FFFFFF.toInt()).apply { maxLines=1 }
        titleBox.addView(statusLabel, LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(5) })
        header.addView(titleBox,LinearLayout.LayoutParams(0,-2,1f))
        val dismiss=text("×", 26f).apply { gravity=Gravity.CENTER; contentDescription="收起控制面板"; background=glass(24); setOnClickListener { collapsePanel() } }
        header.addView(dismiss,LinearLayout.LayoutParams(dp(40),dp(40)))
        box.addView(header)
        fun row(): LinearLayout = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        fun tile(symbol: String, label: String, accent: Boolean=false, action: () -> Unit): View {
            val column=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER; background=glass(25,accent); contentDescription=label; isClickable=true; isFocusable=true; setOnClickListener { action() } }
            column.addView(text(symbol,24f).apply { gravity=Gravity.CENTER; typeface=Typeface.DEFAULT_BOLD })
            column.addView(text(label,11f,0xEFFFFFFF.toInt()).apply { gravity=Gravity.CENTER },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(5) })
            return column
        }
        fun addTile(row: LinearLayout, v: View, left: Boolean=false) { row.addView(v,LinearLayout.LayoutParams(0,dp(80),1f).apply { if(left) marginStart=dp(8) }) }
        val controls=row()
        addTile(controls,tile("▶","开始 / 继续",true) { if (paused && running) { paused=false; status.value="运行中" } else if (!running) startRun(); collapsePanel() })
        addTile(controls,tile("Ⅱ","暂停") { if (running) { paused=true; status.value="已暂停" }; collapsePanel() },true)
        addTile(controls,tile("■","停止") { stopRun(); collapsePanel() },true)
        box.addView(controls,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(18) })
        if (config.showAdd || config.showRemove) {
            val points=row()
            if(config.showAdd) addTile(points,tile("＋","添加点击点") { addMarker(); collapsePanel() })
            if(config.showRemove) addTile(points,tile("−","删除最后点") { removeLastMarker(); collapsePanel() },config.showAdd)
            box.addView(points,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
        }
        val footer=row()
        fun footerButton(label: String, action: () -> Unit): TextView = text(label,13f,0xEFFFFFFF.toInt()).apply { gravity=Gravity.CENTER; background=glass(23); setOnClickListener { action() } }
        footer.addView(footerButton("⚙  点击设置") { collapsePanel(); startActivity(Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) },LinearLayout.LayoutParams(0,dp(46),1f))
        footer.addView(footerButton("关闭悬浮球") { stopRun(); closeOverlay(); status.value="悬浮窗已关闭" },LinearLayout.LayoutParams(0,dp(46),1f).apply { marginStart=dp(8) })
        box.addView(footer,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
        wm.addView(box,lp); panel=box
        statusJob?.cancel(); statusJob=scope.launch { status.collect { statusLabel?.text=it } }
    }
    private fun removePanel() { statusJob?.cancel(); statusJob=null; statusLabel=null; panel?.let { runCatching { wm.removeView(it) } }; panel=null }
    private fun clearMarkers() { markers.forEach { (v, _) -> runCatching { wm.removeView(v) } }; markers.clear() }
    private fun closeOverlay() { removePanel(); removeBall(); clearMarkers() }
    private suspend fun refreshMarkers() {
        clearMarkers()
        dao.stepsOnce(planId).filter { it.kind == "点击" }.forEachIndexed { index, step -> makeMarker(step, index + 1) }
    }
    private fun makeMarker(step: Step, number: Int) {
        val size = dp(36); val half = size / 2
        val lp = params(size, size).apply { x = step.x - half; y = step.y - half }
        val view = TextView(this).apply { text = number.toString(); contentDescription = "点击点 $number，拖动调整位置"; gravity = Gravity.CENTER; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), 0xAA000000.toInt()); background = glass(36) }
        view.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0f; var sy = 0f; var x = 0; var y = 0
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when(e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { sx=e.rawX; sy=e.rawY; x=lp.x; y=lp.y; return true }
                    MotionEvent.ACTION_MOVE -> { lp.x=x+(e.rawX-sx).toInt(); lp.y=y+(e.rawY-sy).toInt(); runCatching { wm.updateViewLayout(view,lp) }; return true }
                    MotionEvent.ACTION_UP -> {
                        val location = IntArray(2); view.getLocationOnScreen(location)
                        val px = (location[0] + half).coerceAtLeast(0); val py = (location[1] + half).coerceAtLeast(0)
                        scope.launch { lock.withLock { dao.updateStep(step.copy(x=px, y=py)) } }
                        status.value = "点击点 $number：$px, $py"; return true
                    }
                }; return true
            }
        })
        wm.addView(view, lp); markers.add(view to lp)
    }
    private fun setMarkersTouchable(touchable: Boolean) {
        markers.forEach { (view, lp) ->
            lp.flags = if (touchable) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            runCatching { wm.updateViewLayout(view, lp) }
        }
    }
    private fun addMarker() {
        if (running) { status.value = "请先停止，再添加点击点"; return }
        scope.launch { lock.withLock {
            if (panel == null && ball == null) return@withLock
            val steps = dao.stepsOnce(planId); val dm = resources.displayMetrics
            val offset = dp((steps.size % 5) * 25)
            dao.addStep(Step(planId=planId, position=(steps.maxOfOrNull { it.position } ?: -1) + 1, kind="点击", x=dm.widthPixels/2+offset, y=dm.heightPixels/2+offset))
            refreshMarkers(); status.value = "已添加点击点，拖动圆点调整位置"
        } }
    }
    private fun removeLastMarker() {
        if (running) { status.value = "请先停止，再删除点击点"; return }
        scope.launch { lock.withLock {
            if (panel == null && ball == null) return@withLock
            dao.stepsOnce(planId).lastOrNull { it.kind == "点击" }?.let { dao.deleteStep(it) }
            refreshMarkers(); status.value = "已删除最后一个点击点"
        } }
    }
    fun stopRun() { runJob?.cancel(); runJob = null; paused = false; setMarkersTouchable(true); status.value = "已停止" }
    private suspend fun gesture(step: Step, duration: Long): Boolean = suspendCancellableCoroutine { cont ->
        val path = Path().apply { moveTo(step.x.toFloat(), step.y.toFloat()) }
        val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, duration)).build()
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(true) }
            override fun onCancelled(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(false) }
        }, null)
        if (!accepted && cont.isActive) cont.resume(false)
    }
    private fun startRun() {
        if (running || (panel == null && ball == null)) return
        runJob = scope.launch {
            try {
                val steps = lock.withLock { dao.stepsOnce(planId).filter { it.kind == "点击" } }
                val config = settings.overlay.first()
                if (steps.isEmpty()) { status.value = "请先点＋添加点击点"; return@launch }
                setMarkersTouchable(false); status.value = "运行中"; var loops = 0
                while (config.repeats == 0 || loops < config.repeats) {
                    for (step in steps) {
                        while (paused) delay(100)
                        if (!gesture(step, config.duration)) { status.value = "点击被系统取消"; return@launch }
                        var remain = config.interval
                        while (remain > 0) { while (paused) delay(100); val part = minOf(remain, 100L); delay(part); remain -= part }
                    }; loops++
                }
                status.value = "已完成"
            } catch (e: CancellationException) { throw e } catch (e: Exception) { status.value = "运行失败：${e.message}" }
            finally { if (currentCoroutineContext()[Job] == runJob) { setMarkersTouchable(true); paused = false } }
        }
    }
}
