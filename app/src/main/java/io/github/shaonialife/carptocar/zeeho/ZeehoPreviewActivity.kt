package io.github.shaonialife.carptocar.zeeho

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import io.github.shaonialife.carptocar.R
import kotlin.math.max

/** Decodes only while this immersive screen is visible. The source and PXC output stay process-owned. */
class ZeehoPreviewActivity : AppCompatActivity(), TextureView.SurfaceTextureListener {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var video: TextureView
    private lateinit var stage: View
    private lateinit var keyPanel: View
    private lateinit var controls: View
    private lateinit var reveal: View
    private lateinit var modeButton: TextView
    private lateinit var rotateButton: TextView
    private lateinit var awakeButton: TextView
    private lateinit var problem: View
    private lateinit var problemText: TextView
    private lateinit var problemAction: TextView
    private lateinit var endBar: View
    private lateinit var remote: ZeehoRemoteController
    private val visibility = ZeehoPreviewVisibility()
    private lateinit var controlState: ZeehoPreviewControls
    private var surface: Surface? = null
    private var bound = false
    private var session: ZeehoPreviewSession? = null
    private var suppressSingle = false
    private val prefs by lazy { getSharedPreferences("zeeho_preview", MODE_PRIVATE) }
    private val hideControls = Runnable {
        if (controlState.hideIfDue(SystemClock.elapsedRealtime())) renderControls()
        else scheduleHide()
    }
    private val refreshVideo = object : Runnable {
        override fun run() {
            val snapshot = ZeehoStages.sourceSnapshot()
            val current = session?.transform()
            if (current != null && snapshot.width > 0 && snapshot.height > 0 &&
                (current.videoWidth != snapshot.width || current.videoHeight != snapshot.height)) {
                resetTransform()
            }
            val error = ZeehoStages.previewError()
            val waiting = snapshot.frames == 0L
            problem.visibility = if (error != null || waiting) View.VISIBLE else View.GONE
            problemText.text = if (error != null) "$error\n车联取流和仪表输出仍保持，可单独重试预览。"
                else "等待 CarLife+ 画面\n先开始车联取流，再在车联应用中选择无线连接。"
            problemAction.text = if (error != null) "重新打开预览" else "打开 CarLife+"
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_zeeho_preview)
        controlState = ZeehoPreviewControls(prefs.getBoolean("auto_hide", ZeehoPreviewControls.DEFAULT_AUTO_HIDE))
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        video = findViewById(R.id.zeeho_preview_video)
        stage = findViewById(R.id.zeeho_preview_stage)
        keyPanel = findViewById(R.id.zeeho_preview_native_panel)
        layoutKeyPanel()
        controls = findViewById(R.id.zeeho_preview_controls)
        reveal = findViewById(R.id.zeeho_preview_reveal)
        modeButton = findViewById(R.id.zeeho_preview_mode)
        rotateButton = findViewById(R.id.zeeho_preview_rotate)
        awakeButton = findViewById(R.id.zeeho_preview_keep_awake)
        endBar = findViewById(R.id.zeeho_preview_end_bar)
        val nativeStatus = findViewById<TextView>(R.id.zeeho_preview_native_status)
        remote = ZeehoRemoteController { nativeStatus.text = it }
        ZeehoNativeKeyPad.addTo(
            this, findViewById(R.id.zeeho_preview_native_buttons),
            { label, code -> controlInteraction(); remote.productKey(this, label, code) },
        )
        keyPanel.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) controlInteraction()
            false
        }
        findViewById<View>(R.id.zeeho_preview_end).setOnClickListener {
            showMoreActions()
        }
        problem = findViewById(R.id.zeeho_preview_problem)
        problemText = findViewById(R.id.zeeho_preview_problem_text)
        problemAction = findViewById(R.id.zeeho_preview_retry)
        problemAction.setOnClickListener {
            if (ZeehoStages.previewError() != null) {
                unbindPreview(); bindPreview()
                problem.visibility = View.GONE
            } else {
                if (!ZeehoCarLifeLauncher.open(this))
                    Toast.makeText(this, ZeehoCarLifeLauncher.failureMessage(this), Toast.LENGTH_LONG).show()
            }
        }
        video.surfaceTextureListener = this
        video.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) resetTransform()
        }
        findViewById<View>(R.id.zeeho_preview_back).setOnClickListener { finish() }
        findViewById<View>(R.id.zeeho_preview_hide).setOnClickListener { setControls(false) }
        reveal.setOnClickListener { setControls(true) }
        modeButton.setOnClickListener { toggleMode() }
        rotateButton.setOnClickListener { toggleOrientation() }
        awakeButton.setOnClickListener { toggleAwake() }
        findViewById<View>(R.id.zeeho_preview_touch).setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> pauseAutoHide()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resumeAutoHide()
            }
            val handled = handleTouch(event)
            if (event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
            handled
        }
        updateControls()
        applyAwake(prefs.getBoolean("keep_awake", false))
        renderControls()
    }

    private fun isLandscape() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun layoutKeyPanel() {
        keyPanel.layoutParams = (keyPanel.layoutParams as FrameLayout.LayoutParams).apply {
            if (isLandscape()) {
                width = dp(190)
                height = FrameLayout.LayoutParams.MATCH_PARENT
                gravity = android.view.Gravity.TOP or android.view.Gravity.END
                topMargin = dp(64)
                bottomMargin = dp(66)
            } else {
                width = FrameLayout.LayoutParams.MATCH_PARENT
                height = dp(134)
                gravity = android.view.Gravity.BOTTOM
                topMargin = 0
                bottomMargin = dp(66)
            }
        }
    }
    private fun modeKey() = if (isLandscape()) "mode_landscape" else "mode_portrait"
    private fun currentMode() = runCatching {
        ZeehoPreviewTransform.Mode.valueOf(prefs.getString(modeKey(), "FIT") ?: "FIT")
    }.getOrDefault(ZeehoPreviewTransform.Mode.FIT)

    private fun resetTransform() {
        if (video.width <= 0 || video.height <= 0) return
        val snapshot = ZeehoStages.sourceSnapshot()
        val width = snapshot.width.takeIf { it > 0 } ?: 1024
        val height = snapshot.height.takeIf { it > 0 } ?: 480
        if (session == null) session = ZeehoPreviewSession(
            { x, y, down -> ZeehoStages.touch(x, y, down) },
            video.width, video.height, width, height, currentMode()
        ) else session?.rotate(video.width, video.height, width, height, currentMode())
        applyTransform()
    }

    private fun applyTransform() {
        val transform = session?.transform() ?: return
        val matrix = Matrix().apply {
            setScale(transform.displayWidth / max(1, video.width),
                transform.displayHeight / max(1, video.height))
            postTranslate(transform.left, transform.top)
        }
        video.setTransform(matrix)
    }

    private fun handleTouch(event: MotionEvent): Boolean {
        val router = session?.router() ?: return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                suppressSingle = false
                router.single(PhoneGestureRouter.Action.DOWN, event.x, event.y)
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (event.pointerCount >= 2) {
                router.cancel()
                suppressSingle = true
            }
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1 && !suppressSingle)
                router.single(PhoneGestureRouter.Action.MOVE, event.x, event.y)
            MotionEvent.ACTION_POINTER_UP -> suppressSingle = true
            MotionEvent.ACTION_UP -> {
                if (!suppressSingle) router.single(PhoneGestureRouter.Action.UP, event.x, event.y)
                else router.cancel()
                suppressSingle = false
            }
            MotionEvent.ACTION_CANCEL -> { router.cancel(); suppressSingle = false }
        }
        return true
    }

    private fun setControls(visible: Boolean) {
        if (visible) controlState.show(SystemClock.elapsedRealtime()) else controlState.hide()
        renderControls()
        scheduleHide()
    }

    private fun renderControls() {
        val visible = controlState.isVisible
        controls.visibility = if (visible) View.VISIBLE else View.GONE
        endBar.visibility = if (visible) View.VISIBLE else View.GONE
        keyPanel.visibility = if (visible) View.VISIBLE else View.GONE
        reveal.visibility = if (visible) View.GONE else View.VISIBLE
        stage.layoutParams = (stage.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = if (visible) dp(64) else 0
            bottomMargin = if (visible) dp(if (isLandscape()) 66 else 200) else 0
            rightMargin = if (visible && isLandscape()) dp(190) else 0
        }
    }

    private fun controlInteraction() {
        controlState.interact(SystemClock.elapsedRealtime())
        scheduleHide()
    }

    private fun pauseAutoHide() {
        controlState.holdStart()
        scheduleHide()
    }

    private fun resumeAutoHide() {
        controlState.holdEnd(SystemClock.elapsedRealtime())
        scheduleHide()
    }
    private fun scheduleHide() {
        handler.removeCallbacks(hideControls)
        val remaining = controlState.remainingMillis(SystemClock.elapsedRealtime())
        if (remaining >= 0) handler.postDelayed(hideControls, remaining)
    }
    private fun updateControls() {
        modeButton.text = if (currentMode() == ZeehoPreviewTransform.Mode.FIT) "适应" else "铺满"
        rotateButton.text = if (isLandscape()) "竖屏" else "横屏"
        awakeButton.text = if (prefs.getBoolean("keep_awake", false)) "常亮开" else "常亮关"
    }

    private fun toggleMode() {
        controlInteraction()
        val next = if (currentMode() == ZeehoPreviewTransform.Mode.FIT)
            ZeehoPreviewTransform.Mode.FILL else ZeehoPreviewTransform.Mode.FIT
        prefs.edit().putString(modeKey(), next.name).apply()
        session?.changeMode(next)
        applyTransform()
        updateControls()
        if (next == ZeehoPreviewTransform.Mode.FILL && !prefs.getBoolean("fill_hint_seen", false)) {
            prefs.edit().putBoolean("fill_hint_seen", true).apply()
            Toast.makeText(this, "铺满会裁掉画面边缘；可切回适应查看完整画面", Toast.LENGTH_LONG).show()
        }
    }

    private fun toggleOrientation() {
        controlInteraction()
        session?.close()
        requestedOrientation = if (isLandscape()) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }

    private fun toggleAwake() {
        controlInteraction()
        val enabled = !prefs.getBoolean("keep_awake", false)
        prefs.edit().putBoolean("keep_awake", enabled).apply()
        applyAwake(enabled)
        updateControls()
    }

    private fun showMoreActions() {
        pauseAutoHide()
        val fitLabel = if (currentMode() == ZeehoPreviewTransform.Mode.FIT) "画面：适应（改为铺满）"
            else "画面：铺满（改为适应）"
        val orientationLabel = if (isLandscape()) "切换为竖屏" else "切换为横屏"
        val awakeLabel = if (prefs.getBoolean("keep_awake", false)) "关闭预览常亮" else "预览保持常亮"
        val actions = arrayOf(fitLabel, orientationLabel, awakeLabel, "打开系统声音设置", "结束本次连接")
        AlertDialog.Builder(this)
            .setTitle("更多操作")
            .setItems(actions) { _, index ->
                when (index) {
                    0 -> toggleMode()
                    1 -> toggleOrientation()
                    2 -> toggleAwake()
                    3 -> startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
                    4 -> {
                        pauseAutoHide()
                        ZeehoSessionExit.confirm(this, onEnded = { finish() }, onDismissed = { resumeAutoHide() })
                    }
                }
            }
            .setNegativeButton("返回画面", null)
            .setOnDismissListener { resumeAutoHide() }
            .show()
    }
    private fun applyAwake(enabled: Boolean) {
        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun bindPreview() {
        if (bound || !visibility.mayBind(video.isAvailable) || isFinishing) return
        resetTransform()
        val texture = video.surfaceTexture ?: return
        surface = Surface(texture).also { ZeehoStages.showPreview(it) }
        bound = true
    }
    private fun unbindPreview() {
        session?.close()
        if (bound) ZeehoStages.hidePreview()
        bound = false
        surface?.release(); surface = null
    }
    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) { bindPreview() }
    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        resetTransform()
    }
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean { unbindPreview(); return true }
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    override fun onResume() {
        super.onResume()
        visibility.resume()
        ZeehoStages.uiVisible = true
        ZeehoStages.logUiChange("手机预览", true)
        bindPreview()
        setControls(true)
        handler.post(refreshVideo)
    }
    override fun onPause() {
        visibility.pause()
        remote.voice(false)
        handler.removeCallbacks(refreshVideo)
        handler.removeCallbacks(hideControls)
        unbindPreview()
        ZeehoStages.logUiChange("手机预览", false)
        ZeehoStages.uiVisible = false
        super.onPause()
    }

    override fun onDestroy() {
        remote.close()
        super.onDestroy()
    }

}
