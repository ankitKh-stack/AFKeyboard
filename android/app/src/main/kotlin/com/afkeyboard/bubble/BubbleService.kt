package com.afkeyboard.bubble

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.FrameLayout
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
import kotlin.math.roundToInt

/** Floats the bubble beside the keyboard, and gives [Dictation] the phone's microphone and text field. */
class BubbleService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }
    private val settings by lazy { SettingsStore(this) }

    private val fontSemiBold: Typeface by lazy { resources.getFont(R.font.familjen_grotesk_semibold) }
    private val fontBold: Typeface by lazy { resources.getFont(R.font.familjen_grotesk_bold) }

    // Bubble content faces
    private val idleFace by lazy { IdleKeycapFace(this) }
    private val listeningLed by lazy { ListeningLedView(this) }
    private val waveformView by lazy { WaveformView(this) }
    private val lockIcon by lazy { BubbleIconView(this, BubbleIconKind.LOCK, 15f) }
    private val countdownText by lazy {
        TextView(this).apply {
            typeface = fontBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            fontFeatureSettings = "tnum"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }
    private val listeningFace by lazy { makeListeningFace() }
    private val thinkingDots by lazy { ThinkingDotsView(this) }
    private val thinkingFace by lazy { makeThinkingFace() }
    private val errorIcon by lazy { BubbleIconView(this, BubbleIconKind.ERROR_X, 17f) }
    private val clipboardIcon by lazy { BubbleIconView(this, BubbleIconKind.CLIPBOARD, 16f) }
    private val infoIcon by lazy { BubbleIconView(this, BubbleIconKind.INFO, 16f) }
    private val messageText by lazy {
        TextView(this).apply {
            typeface = fontSemiBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }
    private val messageFace by lazy { makeMessageFace() }

    private val bubbleView by lazy { makeBubbleView() }
    private val cancelIcon by lazy { BubbleIconView(this, BubbleIconKind.CLOSE, 18f) }
    private val cancelView by lazy { makeCancelView() }
    private val retryIcon by lazy { BubbleIconView(this, BubbleIconKind.RETRY, 15f) }
    private val retryLabel by lazy {
        TextView(this).apply {
            text = getString(R.string.bubble_retry)
            typeface = fontSemiBold
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }
    private val retryView by lazy { makeRetryView() }
    private val container by lazy { makeContainer() }
    private val layoutParams by lazy { makeLayoutParams() }

    private var attached = false
    private var currentBubble = Bubble(visible = false, Look.READY)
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
    private var palette = BubblePalette.Light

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

    private val animationScaleObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) = syncAnimationsEnabled()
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
            onLevel = { level -> waveformView.setLevel(level) },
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
        palette = currentPalette()
        syncAnimationsEnabled()
        loadPosition()
        AppRuntime.attach(
            onRetry = { onResult -> dictation.retry(copyOnly = true, onResult = onResult) },
            onCopy = { dictation.copyLast() },
        )
        if (!receiversRegistered) {
            registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED)
            audioManager.registerAudioRecordingCallback(recordingCallback, mainHandler)
            contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                animationScaleObserver,
            )
            receiversRegistered = true
        }
        updateField()
    }

    /** Only ever "windows changed". Dragging the bubble sends a stream of moves, which can't open or close the keyboard. */
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.windowChanges != AccessibilityEvent.WINDOWS_CHANGE_BOUNDS) updateField()
    }
    override fun onInterrupt() {}

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        palette = currentPalette(newConfig)
        syncAnimationsEnabled()
        clampPosition()
        if (attached) {
            renderBubble(currentBubble)
            applyLayout()
        }
    }

    override fun onDestroy() {
        AppRuntime.detach()
        thinkingDots.setRunning(false)
        if (receiversRegistered) {
            unregisterReceiver(screenOffReceiver)
            audioManager.unregisterAudioRecordingCallback(recordingCallback)
            contentResolver.unregisterContentObserver(animationScaleObserver)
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
        currentBubble = bubble
        palette = currentPalette()
        syncAnimationsEnabled()
        renderBubble(bubble)

        if (bubble.look == Look.LISTENING && lastLook != Look.LISTENING) vibrate()
        lastLook = bubble.look

        if (bubble.visible) {
            clampPosition()
            applyLayout()
            if (!attached) {
                windowManager.addView(container, layoutParams)
                attached = true
            } else {
                windowManager.updateViewLayout(container, layoutParams)
            }
        } else if (attached) {
            thinkingDots.setRunning(false)
            windowManager.removeView(container)
            attached = false
        }
    }

    private fun renderBubble(bubble: Bubble) {
        val d = resources.displayMetrics.density
        idleFace.applyPalette(palette)
        listeningLed.applyPalette(palette)
        waveformView.applyPalette(palette)
        lockIcon.tint = palette.primaryInk
        countdownText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        countdownText.setTextColor(palette.primaryInk)
        thinkingDots.applyPalette(palette)
        messageText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        retryIcon.tint = palette.retryInk
        retryLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        retryLabel.setTextColor(palette.retryInk)
        retryView.background = keycapBackground(d, palette.retryFill, palette.retryFill, palette.retryBase, 14f, 2f)

        idleFace.visibility = View.GONE
        listeningFace.visibility = View.GONE
        thinkingFace.visibility = View.GONE
        messageFace.visibility = View.GONE
        thinkingDots.setRunning(false)

        when (bubble.look) {
            Look.READY, Look.STARTING -> {
                idleFace.visibility = View.VISIBLE
                bubbleView.minimumWidth = dp(BUBBLE_SIZE_DP)
                bubbleView.minimumHeight = dp(BUBBLE_SIZE_DP)
                bubbleView.setPadding(0, 0, 0, 0)
                bubbleView.background = keycapBackground(d, palette.keytopFill, palette.keytopBorder, palette.keyBase, 16f, 3f)
            }
            Look.LISTENING -> {
                listeningFace.visibility = View.VISIBLE
                lockIcon.visibility = if (bubble.handsFree) View.VISIBLE else View.GONE
                val countdown = bubble.countdown
                if (countdown != null) {
                    countdownText.text = "${countdown}s"
                    countdownText.visibility = View.VISIBLE
                } else {
                    countdownText.visibility = View.GONE
                }
                bubbleView.minimumWidth = dp(BUBBLE_SIZE_DP)
                bubbleView.minimumHeight = dp(PILL_MIN_HEIGHT_DP)
                bubbleView.setPadding(dp(16), dp(10), dp(16), dp(11))
                bubbleView.background = keycapBackground(d, palette.keytopFill, palette.keytopBorder, palette.keyBase, 16f, 1f)
            }
            Look.THINKING -> {
                thinkingFace.visibility = View.VISIBLE
                thinkingDots.setRunning(bubble.visible)
                bubbleView.minimumWidth = dp(72)
                bubbleView.minimumHeight = dp(PILL_MIN_HEIGHT_DP)
                bubbleView.setPadding(dp(18), dp(10), dp(18), dp(12))
                bubbleView.background = keycapBackground(d, palette.keytopFill, palette.keytopBorder, palette.keyBase, 16f, 2f)
            }
            Look.COPIED, Look.COPIED_FIELD_CHANGED, Look.NOT_CLEANED -> {
                messageFace.visibility = View.VISIBLE
                errorIcon.visibility = View.GONE
                val isClipboard = bubble.look != Look.NOT_CLEANED
                clipboardIcon.visibility = if (isClipboard) View.VISIBLE else View.GONE
                infoIcon.visibility = if (isClipboard) View.GONE else View.VISIBLE
                clipboardIcon.tint = palette.noteInk
                infoIcon.tint = palette.noteInk
                messageText.setTextColor(palette.noteInk)
                messageText.text = getString(messageStringRes(bubble.look))
                bubbleView.minimumWidth = dp(BUBBLE_SIZE_DP)
                bubbleView.minimumHeight = dp(ACCESSORY_SIZE_DP)
                bubbleView.setPadding(dp(14), dp(10), dp(14), dp(10))
                bubbleView.background = keycapBackground(d, palette.noteFill, palette.noteBorder, null, 14f, 0f)
            }
            Look.NO_SOUND, Look.NOTHING_HEARD, Look.NO_CONNECTION, Look.BAD_API_KEY, Look.SERVICE_ERROR -> {
                messageFace.visibility = View.VISIBLE
                errorIcon.visibility = View.VISIBLE
                clipboardIcon.visibility = View.GONE
                infoIcon.visibility = View.GONE
                errorIcon.tint = palette.errorInk
                messageText.setTextColor(palette.errorInk)
                messageText.text = getString(messageStringRes(bubble.look))
                bubbleView.minimumWidth = dp(BUBBLE_SIZE_DP)
                bubbleView.minimumHeight = dp(ACCESSORY_SIZE_DP)
                bubbleView.setPadding(dp(14), dp(10), dp(14), dp(10))
                bubbleView.background = keycapBackground(d, palette.errorFill, palette.errorBorder, null, 14f, 0f)
            }
        }

        // Messages stay solid so their text is readable over any app.
        layoutParams.alpha = if (bubble.look == Look.READY || bubble.look.active) BUBBLE_ALPHA else 1f

        val showCancel = bubble.look.active
        cancelView.visibility = if (showCancel) View.VISIBLE else View.GONE
        if (!showCancel) overCancel = false
        updateCancelAppearance()

        retryView.visibility = if (bubble.look.retryable) View.VISIBLE else View.GONE

        bubbleView.contentDescription = descriptionFor(bubble)
        bubbleView.elevation = dp(4).toFloat()
        cancelView.elevation = dp(3).toFloat()
        retryView.elevation = dp(3).toFloat()
    }

    private fun messageStringRes(look: Look) = when (look) {
        Look.COPIED -> R.string.bubble_copied
        Look.COPIED_FIELD_CHANGED -> R.string.bubble_copied_field_changed
        Look.NOT_CLEANED -> R.string.bubble_not_cleaned
        Look.NO_SOUND -> R.string.bubble_no_sound
        Look.NOTHING_HEARD -> R.string.bubble_nothing_heard
        Look.NO_CONNECTION -> R.string.bubble_no_connection
        Look.BAD_API_KEY -> R.string.bubble_check_api_key
        Look.SERVICE_ERROR -> R.string.bubble_service_error
        else -> R.string.bubble_ready
    }

    private fun descriptionFor(bubble: Bubble): String = when (bubble.look) {
        Look.READY, Look.STARTING -> getString(R.string.bubble_ready)
        Look.LISTENING -> {
            val s = bubble.countdown
            when {
                bubble.handsFree && s != null -> resources.getQuantityString(R.plurals.bubble_listening_hands_free_countdown, s, s)
                s != null -> resources.getQuantityString(R.plurals.bubble_listening_countdown, s, s)
                bubble.handsFree -> getString(R.string.bubble_listening_hands_free)
                else -> getString(R.string.bubble_listening)
            }
        }
        Look.THINKING -> getString(R.string.bubble_thinking)
        else -> getString(messageStringRes(bubble.look))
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
        clipChildren = false
        clipToPadding = false
    }

    private fun makeListeningFace() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(listeningLed)
        addView(waveformView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = dp(8) })
        addView(lockIcon, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = dp(9) })
        addView(countdownText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = dp(8) })
    }

    private fun makeThinkingFace() = FrameLayout(this).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(thinkingDots, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        ))
    }

    private fun makeMessageFace() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(errorIcon)
        addView(clipboardIcon)
        addView(infoIcon)
        addView(messageText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = dp(8) })
    }

    private fun makeCancelView() = FrameLayout(this).apply {
        contentDescription = getString(R.string.bubble_cancel_description)
        isClickable = true
        isFocusable = true
        minimumWidth = dp(ACCESSORY_SIZE_DP)
        minimumHeight = dp(ACCESSORY_SIZE_DP)
        addView(cancelIcon, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        ))
        accessibilityDelegate = buttonAccessibilityDelegate()
        visibility = View.GONE
        setOnClickListener { dictation.cancel() }
    }

    private fun makeRetryView() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        contentDescription = getString(R.string.bubble_retry_description)
        isClickable = true
        isFocusable = true
        minimumWidth = dp(ACCESSORY_SIZE_DP)
        minimumHeight = dp(ACCESSORY_SIZE_DP)
        setPadding(dp(14), dp(10), dp(14), dp(12))
        addView(retryIcon)
        addView(retryLabel, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = dp(6) })
        accessibilityDelegate = buttonAccessibilityDelegate()
        visibility = View.GONE
        setOnClickListener { dictation.retry(copyOnly = false) }
    }

    @SuppressLint("ClickableViewAccessibility") // Touch drives hold/drag/slide-to-cancel; TalkBack uses ACTION_CLICK -> tap().
    private fun makeBubbleView() = FrameLayout(this).apply {
        isClickable = true
        isFocusable = true
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        addView(idleFace, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        ))
        addView(listeningFace, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        ))
        addView(thinkingFace, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        ))
        addView(messageFace, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        ))

        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
                val look = currentBubble.look
                when {
                    look == Look.THINKING -> {
                        info.isClickable = false
                        info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                    }
                    look.capturing -> {
                        info.isClickable = true
                        info.addAction(
                            AccessibilityNodeInfo.AccessibilityAction(
                                AccessibilityNodeInfo.ACTION_CLICK,
                                getString(R.string.bubble_action_finish),
                            ),
                        )
                    }
                    else -> {
                        info.isClickable = true
                        info.addAction(
                            AccessibilityNodeInfo.AccessibilityAction(
                                AccessibilityNodeInfo.ACTION_CLICK,
                                getString(R.string.bubble_action_start),
                            ),
                        )
                    }
                }
            }
        }

        // Invoked by TalkBack double-tap (ACTION_CLICK) and switch access.
        setOnClickListener { dictation.tap() }

        var downRawX = 0f
        var downRawY = 0f
        var dragStartX = 0
        var dragStartY = 0
        var dragging = false
        lateinit var screen: ScreenArea // read once per gesture: asking the system on every move makes the drag stutter
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragStartX = bubbleX
                    dragStartY = bubbleY
                    screen = screenArea()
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
                        clampPosition(screen)
                        applyLayout(screen)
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

    private fun buttonAccessibilityDelegate() = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = Button::class.java.name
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
        val d = resources.displayMetrics.density
        if (overCancel) {
            cancelIcon.tint = palette.errorInk
            cancelView.background = keycapBackground(d, palette.errorFill, palette.errorBorder, null, 14f, 0f)
        } else {
            cancelIcon.tint = palette.cancelInk
            cancelView.background = keycapBackground(d, palette.cancelFill, palette.cancelBorder, palette.keyBase, 14f, 2f)
        }
    }

    /** Keeps [bubbleView] attached so dragging across the screen midline never cancels the touch gesture. */
    private fun arrangeChildren(wantLeft: Boolean) {
        if (bubbleView.parent == null) {
            val bubbleLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            container.addView(bubbleView, bubbleLp)
        }
        if (cancelView.parent != null && retryView.parent != null && wantLeft == accessoryOnLeft) return
        accessoryOnLeft = wantLeft
        if (cancelView.parent != null) container.removeView(cancelView)
        if (retryView.parent != null) container.removeView(retryView)
        val cancelLp = LinearLayout.LayoutParams(dp(ACCESSORY_SIZE_DP), dp(ACCESSORY_SIZE_DP)).apply {
            if (accessoryOnLeft) marginEnd = dp(ACCESSORY_GAP_DP) else marginStart = dp(ACCESSORY_GAP_DP)
        }
        val retryLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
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
        fitInsetsTypes = 0 // screenArea() already subtracts systemBars + displayCutout
        // Otherwise Android animates every step of a drag, so the bubble lags behind the finger. Android 13 has no switch for it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) setCanPlayMoveAnimation(false)
    }

    private fun screenArea(): ScreenArea {
        val metrics = windowManager.currentWindowMetrics
        val bounds = metrics.bounds
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        return ScreenArea(
            left = bounds.left + insets.left,
            top = bounds.top + insets.top,
            right = bounds.right - insets.right,
            bottom = bounds.bottom - insets.bottom,
        )
    }

    private fun loadPosition() {
        val screen = screenArea()
        val defaultX = screen.right - dp(BUBBLE_SIZE_DP) - dp(SCREEN_MARGIN_DP)
        val defaultY = screen.top + screen.height / 3
        bubbleX = prefs.getInt(KEY_X, defaultX)
        bubbleY = prefs.getInt(KEY_Y, defaultY)
        clampPosition()
    }

    private fun savePosition() {
        prefs.edit().putInt(KEY_X, bubbleX).putInt(KEY_Y, bubbleY).apply()
    }

    private fun clampPosition(screen: ScreenArea = screenArea()) {
        val (clampedX, clampedY) = BubbleLayout.clampAnchor(
            bubbleX = bubbleX,
            bubbleY = bubbleY,
            idleSize = dp(BUBBLE_SIZE_DP),
            screen = screen,
            margin = dp(SCREEN_MARGIN_DP),
        )
        bubbleX = clampedX
        bubbleY = clampedY
    }

    private fun applyLayout(screen: ScreenArea = screenArea()) {
        val idleSize = dp(BUBBLE_SIZE_DP)
        val gap = dp(ACCESSORY_GAP_DP)
        val margin = dp(SCREEN_MARGIN_DP)

        val (accessoryWidth, accessoryHeight) = when {
            cancelView.visibility == View.VISIBLE -> dp(ACCESSORY_SIZE_DP) to dp(ACCESSORY_SIZE_DP)
            retryView.visibility == View.VISIBLE -> {
                val maxRetryWidth = (screen.width - 2 * margin - idleSize - gap).coerceAtLeast(dp(ACCESSORY_SIZE_DP))
                retryLabel.maxWidth = (maxRetryWidth - dp(49)).coerceAtLeast(0)
                retryView.measure(
                    View.MeasureSpec.makeMeasureSpec(maxRetryWidth, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                retryView.measuredWidth to retryView.measuredHeight
            }
            else -> 0 to 0
        }

        // Compute maxBubbleWidth first so message text wraps inside available space at large font sizes.
        val budget = BubbleLayout.place(
            bubbleX = bubbleX,
            bubbleY = bubbleY,
            idleSize = idleSize,
            bubbleWidth = idleSize,
            bubbleHeight = idleSize,
            accessoryWidth = accessoryWidth,
            gap = gap,
            screen = screen,
            margin = margin,
        )
        arrangeChildren(budget.accessoryOnLeft)

        val textMaxWidth = (budget.maxBubbleWidth - dp(54)).coerceAtLeast(0)
        messageText.maxWidth = textMaxWidth

        bubbleView.measure(
            View.MeasureSpec.makeMeasureSpec(budget.maxBubbleWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val clusterHeight = maxOf(bubbleView.measuredHeight, accessoryHeight)
        val placement = BubbleLayout.place(
            bubbleX = bubbleX,
            bubbleY = bubbleY,
            idleSize = idleSize,
            bubbleWidth = bubbleView.measuredWidth,
            bubbleHeight = clusterHeight,
            accessoryWidth = accessoryWidth,
            gap = gap,
            screen = screen,
            margin = margin,
        )
        layoutParams.x = placement.windowX
        layoutParams.y = placement.windowY
        if (attached) windowManager.updateViewLayout(container, layoutParams)
    }

    private fun currentPalette(config: Configuration = resources.configuration): BubblePalette {
        val dark = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return if (dark) BubblePalette.Dark else BubblePalette.Light
    }

    private fun syncAnimationsEnabled() {
        val scale = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val enabled = scale > 0f && ValueAnimator.areAnimatorsEnabled()
        waveformView.setAnimationsEnabled(enabled)
        thinkingDots.setAnimationsEnabled(enabled)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val PREFS_NAME = "bubble_position"
        const val KEY_X = "x"
        const val KEY_Y = "y"
        const val BUBBLE_SIZE_DP = 56
        const val PILL_MIN_HEIGHT_DP = 52
        const val ACCESSORY_SIZE_DP = 48
        const val ACCESSORY_GAP_DP = 8
        const val SCREEN_MARGIN_DP = 8
        const val BUBBLE_ALPHA = 0.8f
    }
}
