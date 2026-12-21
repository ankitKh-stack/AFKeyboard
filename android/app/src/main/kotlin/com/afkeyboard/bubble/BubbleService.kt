package com.afkeyboard.bubble

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.afkeyboard.AppRuntime
import com.afkeyboard.R
import com.afkeyboard.dictation.Bubble
import com.afkeyboard.dictation.Dictation
import com.afkeyboard.dictation.Look
import com.afkeyboard.pipeline.DictationPipeline
import com.afkeyboard.pipeline.UrlConnectionHttp
import com.afkeyboard.settings.ApiKeyStore
import com.afkeyboard.settings.SettingsStore
import com.afkeyboard.settings.VocabularyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot

/** Floats the bubble beside the keyboard, and gives [Dictation] the phone's microphone and text field. */
class BubbleService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }
    private val settings by lazy { SettingsStore(this) }
    private val bubbleView by lazy { makeBubbleView() }
    private val cancelView by lazy { makeCancelView() }
    private val retryView by lazy { makeRetryView() }
    private val container by lazy { makeContainer() }
    private val layoutParams by lazy { makeLayoutParams() }

    private var attached = false
    private var lastLook = Look.READY
    private var fieldSession = 0L
    private var bubbleX = 0
    private var bubbleY = 0
    private var accessoryOnLeft = true
    private var overCancel = false
        set(value) {
            if (field == value) return
            field = value
            updateCancelAppearance()
        }
    private var receiversRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) dictation.interrupt()
        }
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            val session = PhoneMicrophone.audioSessionId
            if (session != AudioManager.AUDIO_SESSION_ID_GENERATE &&
                configs.any { it.clientAudioSessionId == session && it.isClientSilenced }
            ) {
                dictation.interrupt()
            }
        }
    }

    private val dictation by lazy {
        val keys = ApiKeyStore(this)
        val vocabulary = VocabularyStore(this)
        val pipeline = DictationPipeline(
            keepingRecordings(this, UrlConnectionHttp),
            loadKeys = { withContext(Dispatchers.IO) { keys.load() } },
            loadVocabulary = { withContext(Dispatchers.IO) { vocabulary.load() } },
            problems = AppRuntime.problems,
        )
        Dictation(
            scope, PhoneMicrophone, pipeline, ::insert, ::copy, ::show,
            now = SystemClock::elapsedRealtime,
            dragDistance = ViewConfiguration.get(this).scaledTouchSlop.toFloat(),
            problems = AppRuntime.problems,
            onRecovery = AppRuntime::updateRecovery,
        )
    }

    override fun onCreateInputMethod() = object : InputMethod(this) {
        // Posted, because the field is only updated once these return.
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            mainExecutor.execute {
                if (!restarting || fieldSession == 0L) fieldSession++
                updateField()
            }
        }
        override fun onFinishInput() { mainExecutor.execute(::updateField) }
    }

    override fun onServiceConnected() {
        loadPosition()
        AppRuntime.attach(
            onRetry = { onResult -> dictation.retry(copyOnly = true, onResult = onResult) },
            onCopy = { dictation.copyLast() },
        )
        if (!receiversRegistered) {
            registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED)
            audioManager.registerAudioRecordingCallback(recordingCallback, Handler(Looper.getMainLooper()))
            receiversRegistered = true
        }
        updateField()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = updateField() // only ever "windows changed"
    override fun onInterrupt() {}

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        clampPosition()
        if (attached) applyLayout()
    }

    override fun onDestroy() {
        AppRuntime.detach()
        if (receiversRegistered) {
            unregisterReceiver(screenOffReceiver)
            audioManager.unregisterAudioRecordingCallback(recordingCallback)
            receiversRegistered = false
        }
        scope.cancel()
        if (attached) windowManager.removeView(container)
        attached = false
        super.onDestroy()
    }

    private fun updateField() {
        val field = inputMethod?.takeIf { it.currentInputStarted }?.currentInputEditorInfo
        if (field != null && fieldSession == 0L) fieldSession++
        dictation.onField(
            field?.inputType ?: InputType.TYPE_NULL,
            keyboardOpen = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD },
            field = if (field != null) fieldSession else null,
        )
    }

    private fun insert(text: String): Boolean {
        val field = inputMethod?.takeIf { it.currentInputStarted }?.currentInputConnection ?: return false
        field.commitText(text, 1, null)
        return true
    }

    private fun copy(text: String) {
        val clip = ClipData.newPlainText(getString(R.string.app_name), text).apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    private fun show(bubble: Bubble) {
        val (text, description, color) = when (bubble.look) {
            Look.READY, Look.STARTING -> Triple("●", R.string.bubble_ready, COLOR_NEUTRAL)
            Look.LISTENING -> Triple(bubble.countdown?.toString() ?: "●", R.string.bubble_listening, COLOR_LISTENING) // orange means only this
            Look.THINKING -> Triple("•••", R.string.bubble_thinking, COLOR_NEUTRAL)
            Look.COPIED -> Triple(getString(R.string.bubble_copied), R.string.bubble_copied, COLOR_NEUTRAL)
            Look.COPIED_FIELD_CHANGED -> Triple(getString(R.string.bubble_copied_field_changed), R.string.bubble_copied_field_changed, COLOR_NEUTRAL)
            Look.NOT_CLEANED -> Triple(getString(R.string.bubble_not_cleaned), R.string.bubble_not_cleaned, COLOR_NEUTRAL)
            Look.NO_SOUND -> Triple(getString(R.string.bubble_no_sound), R.string.bubble_no_sound, COLOR_DANGER)
            Look.NOTHING_HEARD -> Triple(getString(R.string.bubble_nothing_heard), R.string.bubble_nothing_heard, COLOR_DANGER)
            Look.NO_CONNECTION -> Triple(getString(R.string.bubble_no_connection), R.string.bubble_no_connection, COLOR_DANGER)
            Look.BAD_API_KEY -> Triple(getString(R.string.bubble_check_api_key), R.string.bubble_check_api_key, COLOR_DANGER)
            Look.SERVICE_ERROR -> Triple(getString(R.string.bubble_service_error), R.string.bubble_service_error, COLOR_DANGER)
        }
        bubbleView.text = text
        bubbleView.contentDescription = getString(description)
        (bubbleView.background as GradientDrawable).setColor(Color.parseColor(color))

        val showCancel = bubble.look.active
        cancelView.visibility = if (showCancel) View.VISIBLE else View.GONE
        if (!showCancel) overCancel = false

        retryView.visibility = if (bubble.look.retryable) View.VISIBLE else View.GONE

        if (bubble.look == Look.LISTENING && lastLook != Look.LISTENING) vibrate()
        lastLook = bubble.look

        if (bubble.visible) {
            clampPosition()
            arrangeChildren()
            updateLayoutParams()
            if (!attached) {
                windowManager.addView(container, layoutParams)
                attached = true
            } else {
                windowManager.updateViewLayout(container, layoutParams)
            }
        } else if (attached) {
            windowManager.removeView(container)
            attached = false
        }
    }

    private fun vibrate() {
        scope.launch {
            if (withContext(Dispatchers.IO) { settings.load().vibrationEnabled }) {
                getSystemService(Vibrator::class.java).vibrate(
                    VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK),
                    VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ACCESSIBILITY), // the default, touch, is dropped from the background
                )
            }
        }
    }

    private fun makeContainer() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun makeCancelView() = TextView(this).apply {
        text = "✕"
        contentDescription = getString(R.string.bubble_cancel)
        gravity = Gravity.CENTER
        textSize = 16f
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = dp(ACCESSORY_SIZE_DP / 2).toFloat()
            setColor(Color.parseColor(COLOR_NEUTRAL))
        }
        visibility = View.GONE
        setOnClickListener { dictation.cancel() }
    }

    private fun makeRetryView() = TextView(this).apply {
        text = getString(R.string.bubble_retry)
        contentDescription = getString(R.string.bubble_retry)
        gravity = Gravity.CENTER
        textSize = 14f
        setPadding(dp(14), 0, dp(14), 0)
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = dp(ACCESSORY_SIZE_DP / 2).toFloat()
            setColor(Color.parseColor(COLOR_NEUTRAL))
        }
        visibility = View.GONE
        setOnClickListener { dictation.retry(copyOnly = false) }
    }

    @SuppressLint("ClickableViewAccessibility") // starting it from TalkBack comes with the final bubble (#39)
    private fun makeBubbleView() = TextView(this).apply {
        gravity = Gravity.CENTER
        textSize = 18f
        minWidth = dp(BUBBLE_SIZE_DP)
        setPadding(dp(16), 0, dp(16), 0)
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { cornerRadius = dp(BUBBLE_SIZE_DP / 2).toFloat() } // a circle that widens for a message
        var downRawX = 0f
        var downRawY = 0f
        var dragStartX = 0
        var dragStartY = 0
        var dragging = false
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragStartX = bubbleX
                    dragStartY = bubbleY
                    dragging = false
                    overCancel = false
                    dictation.press()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (dictation.move(hypot(dx, dy))) {
                        dragging = true
                        bubbleX = (dragStartX + dx).toInt()
                        bubbleY = (dragStartY + dy).toInt()
                        clampPosition()
                        applyLayout()
                    } else if (cancelView.visibility == View.VISIBLE) {
                        overCancel = isOverCancel(event.rawX, event.rawY)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        savePosition()
                        dictation.release()
                    } else if (overCancel && cancelView.visibility == View.VISIBLE) {
                        overCancel = false
                        dictation.cancel()
                    } else {
                        dictation.release()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (dragging) savePosition()
                    overCancel = false
                    dictation.release()
                }
            }
            true
        }
    }

    private fun isOverCancel(rawX: Float, rawY: Float): Boolean {
        val loc = IntArray(2)
        cancelView.getLocationOnScreen(loc)
        val slop = dp(8)
        return rawX >= loc[0] - slop && rawX <= loc[0] + cancelView.width + slop &&
            rawY >= loc[1] - slop && rawY <= loc[1] + cancelView.height + slop
    }

    private fun updateCancelAppearance() {
        val color = if (overCancel) COLOR_DANGER else COLOR_NEUTRAL
        (cancelView.background as GradientDrawable).setColor(Color.parseColor(color))
    }

    /** Keeps [bubbleView] attached so dragging across the screen midline never cancels the touch gesture. */
    private fun arrangeChildren() {
        val screenWidth = windowManager.currentWindowMetrics.bounds.width()
        val wantLeft = bubbleX + dp(BUBBLE_SIZE_DP / 2) >= screenWidth / 2
        if (bubbleView.parent == null) {
            val bubbleLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(BUBBLE_SIZE_DP))
            container.addView(bubbleView, bubbleLp)
        }
        if (cancelView.parent != null && retryView.parent != null && wantLeft == accessoryOnLeft) return
        accessoryOnLeft = wantLeft
        if (cancelView.parent != null) container.removeView(cancelView)
        if (retryView.parent != null) container.removeView(retryView)
        val cancelLp = LinearLayout.LayoutParams(dp(ACCESSORY_SIZE_DP), dp(ACCESSORY_SIZE_DP)).apply {
            if (accessoryOnLeft) marginEnd = dp(ACCESSORY_GAP_DP) else marginStart = dp(ACCESSORY_GAP_DP)
        }
        val retryLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(ACCESSORY_SIZE_DP)).apply {
            if (accessoryOnLeft) marginEnd = dp(ACCESSORY_GAP_DP) else marginStart = dp(ACCESSORY_GAP_DP)
        }
        if (accessoryOnLeft) {
            container.addView(cancelView, 0, cancelLp)
            container.addView(retryView, 1, retryLp)
        } else {
            container.addView(cancelView, cancelLp)
            container.addView(retryView, retryLp)
        }
    }

    /** Never focusable, so touching it leaves the keyboard open and the cursor where it was. */
    private fun makeLayoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
    }

    private fun loadPosition() {
        val bounds = windowManager.currentWindowMetrics.bounds
        val defaultX = bounds.width() - dp(BUBBLE_SIZE_DP) - dp(8)
        val defaultY = bounds.height() / 3
        bubbleX = prefs.getInt(KEY_X, defaultX)
        bubbleY = prefs.getInt(KEY_Y, defaultY)
        clampPosition()
    }

    private fun savePosition() {
        prefs.edit().putInt(KEY_X, bubbleX).putInt(KEY_Y, bubbleY).apply()
    }

    private fun clampPosition() {
        val bounds = windowManager.currentWindowMetrics.bounds
        val size = dp(BUBBLE_SIZE_DP)
        bubbleX = bubbleX.coerceIn(0, (bounds.width() - size).coerceAtLeast(0))
        bubbleY = bubbleY.coerceIn(0, (bounds.height() - size).coerceAtLeast(0))
    }

    private fun updateLayoutParams() {
        val leftAccessoryOffset = when {
            !accessoryOnLeft -> 0
            cancelView.visibility == View.VISIBLE -> dp(ACCESSORY_SIZE_DP + ACCESSORY_GAP_DP)
            retryView.visibility == View.VISIBLE -> {
                retryView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                retryView.measuredWidth + dp(ACCESSORY_GAP_DP)
            }
            else -> 0
        }
        layoutParams.x = (bubbleX - leftAccessoryOffset).coerceAtLeast(0)
        layoutParams.y = bubbleY
    }

    private fun applyLayout() {
        arrangeChildren()
        updateLayoutParams()
        if (attached) windowManager.updateViewLayout(container, layoutParams)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val PREFS_NAME = "bubble_position"
        const val KEY_X = "x"
        const val KEY_Y = "y"
        const val BUBBLE_SIZE_DP = 56
        const val ACCESSORY_SIZE_DP = 44
        const val ACCESSORY_GAP_DP = 8
        const val COLOR_NEUTRAL = "#343a3f"
        const val COLOR_LISTENING = "#e54d12"
        const val COLOR_DANGER = "#b42318"
    }
}
