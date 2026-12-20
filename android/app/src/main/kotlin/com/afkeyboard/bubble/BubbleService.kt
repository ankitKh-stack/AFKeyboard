package com.afkeyboard.bubble

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import com.afkeyboard.R
import com.afkeyboard.dictation.Bubble
import com.afkeyboard.dictation.Dictation
import com.afkeyboard.dictation.Look
import com.afkeyboard.pipeline.DictationPipeline
import com.afkeyboard.pipeline.UrlConnectionHttp
import com.afkeyboard.settings.ApiKeyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext

/** Floats the bubble beside the keyboard, and gives [Dictation] the phone's microphone and text field. */
class BubbleService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private val view by lazy { bubbleView() }
    private var attached = false

    private val dictation by lazy {
        val keys = ApiKeyStore(this)
        val pipeline = DictationPipeline(keepingRecordings(this, UrlConnectionHttp)) { withContext(Dispatchers.IO) { keys.load() } }
        Dictation(scope, PhoneMicrophone, pipeline, ::insert, ::show)
    }

    override fun onCreateInputMethod() = object : InputMethod(this) {
        // Posted, because the field is only updated once these return.
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) { mainExecutor.execute(::updateField) }
        override fun onFinishInput() { mainExecutor.execute(::updateField) }
    }

    override fun onServiceConnected() = updateField()
    override fun onAccessibilityEvent(event: AccessibilityEvent) = updateField() // only ever "windows changed"
    override fun onInterrupt() {}

    override fun onDestroy() {
        scope.cancel()
        if (attached) windowManager.removeView(view)
        attached = false
        super.onDestroy()
    }

    private fun updateField() {
        val field = inputMethod?.takeIf { it.currentInputStarted }?.currentInputEditorInfo
        dictation.onField(
            field?.inputType ?: InputType.TYPE_NULL,
            keyboardOpen = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD },
        )
    }

    private fun insert(text: String): Boolean {
        val field = inputMethod?.takeIf { it.currentInputStarted }?.currentInputConnection ?: return false
        field.commitText(text, 1, null)
        return true
    }

    private fun show(bubble: Bubble) {
        val (text, description, color) = when (bubble.look) {
            Look.READY, Look.STARTING -> Triple("●", R.string.bubble_ready, "#343a3f")
            Look.LISTENING -> Triple("●", R.string.bubble_listening, "#e54d12") // orange means only this
            Look.THINKING -> Triple("•••", R.string.bubble_thinking, "#343a3f")
            Look.NO_SOUND -> Triple(getString(R.string.bubble_no_sound), R.string.bubble_no_sound, "#b42318")
            Look.NOTHING_HEARD -> Triple(getString(R.string.bubble_nothing_heard), R.string.bubble_nothing_heard, "#b42318")
            Look.FAILED -> Triple("✕", R.string.bubble_failed, "#b42318")
        }
        view.text = text
        view.contentDescription = getString(description)
        (view.background as GradientDrawable).setColor(Color.parseColor(color))
        if (bubble.look == Look.LISTENING) vibrate()

        if (bubble.visible == attached) return
        if (bubble.visible) windowManager.addView(view, position()) else windowManager.removeView(view)
        attached = bubble.visible
    }

    private fun vibrate() = getSystemService(Vibrator::class.java).vibrate(
        VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK),
        VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ACCESSIBILITY), // the default, touch, is dropped from the background
    )

    @SuppressLint("ClickableViewAccessibility") // starting it from TalkBack comes with the final bubble (#39)
    private fun bubbleView() = TextView(this).apply {
        gravity = Gravity.CENTER
        textSize = 18f
        minWidth = dp(56)
        setPadding(dp(16), 0, dp(16), 0)
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { cornerRadius = dp(28).toFloat() } // a circle that widens for a message
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> dictation.press()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dictation.release()
            }
            true
        }
    }

    /** Never focusable, so touching it leaves the keyboard open and the cursor where it was. */
    private fun position() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, dp(56), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.END
        x = dp(8)
        y = windowManager.currentWindowMetrics.bounds.height() / 3
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
