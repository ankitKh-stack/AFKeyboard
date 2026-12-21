package com.afkeyboard.ui

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.afkeyboard.AppRuntime
import com.afkeyboard.dictation.Look
import com.afkeyboard.pipeline.ApiKeyChecker
import com.afkeyboard.pipeline.UrlConnectionHttp
import com.afkeyboard.settings.ApiKeySettings
import com.afkeyboard.settings.ApiKeyStore
import com.afkeyboard.settings.SettingsStore
import com.afkeyboard.settings.VocabularyStore

private enum class Tab(val label: String) {
    HOME("Home"),
    VOCABULARY("Vocabulary"),
    SETTINGS("Settings"),
}

class MainActivity : ComponentActivity() {
    private var microphoneOn by mutableStateOf(false)
    private var accessibilityOn by mutableStateOf(false)
    private var resumeTick by mutableIntStateOf(0)

    private val askForMicrophone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        microphoneOn = granted
        if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val apiKeySettings = ApiKeySettings(ApiKeyStore(this), ApiKeyChecker(UrlConnectionHttp, AppRuntime.problems))
        val settingsStore = SettingsStore(this)
        val vocabularyStore = VocabularyStore(this)

        setContent {
            AFKeyboardTheme {
                val colors = LocalAFColors.current
                var currentTab by rememberSaveable { mutableStateOf(Tab.HOME) }
                var hasKeys by remember { mutableStateOf<Boolean?>(null) }
                val recovery by AppRuntime.recovery.collectAsState()
                var recoveryBanner by remember { mutableStateOf<BannerMessage?>(null) }
                var problemDetailsCopied by remember { mutableStateOf(false) }

                LaunchedEffect(apiKeySettings, resumeTick) {
                    hasKeys = apiKeySettings.load() != null
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = colors.windowBackground,
                    bottomBar = {
                        AFBottomBar(
                            currentTab = currentTab,
                            onSelect = { currentTab = it },
                        )
                    },
                ) { innerPadding ->
                    val contentModifier = Modifier.padding(innerPadding)
                    when (currentTab) {
                        Tab.HOME -> HomeScreen(
                            hasKeys = hasKeys,
                            microphoneOn = microphoneOn,
                            accessibilityOn = accessibilityOn,
                            recovery = recovery,
                            recoveryBanner = recoveryBanner,
                            problemDetailsCopied = problemDetailsCopied,
                            onOpenSettings = { currentTab = Tab.SETTINGS },
                            onAllowMicrophone = { askForMicrophone.launch(Manifest.permission.RECORD_AUDIO) },
                            onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                            onRetryLast = {
                                recoveryBanner = BannerMessage("Retrying…", BannerKind.NOTE)
                                val started = AppRuntime.retryFromHome { look ->
                                    recoveryBanner = when (look) {
                                        Look.COPIED, Look.COPIED_FIELD_CHANGED, Look.NOT_CLEANED ->
                                            BannerMessage("Copied to clipboard.", BannerKind.SUCCESS)
                                        Look.NO_CONNECTION -> BannerMessage("No connection", BannerKind.ERROR)
                                        Look.BAD_API_KEY -> BannerMessage("Check API key", BannerKind.ERROR)
                                        Look.SERVICE_ERROR -> BannerMessage("Speech service error", BannerKind.ERROR)
                                        Look.NOTHING_HEARD -> BannerMessage("Didn't catch that", BannerKind.NOTE)
                                        else -> null
                                    }
                                }
                                if (!started) {
                                    recoveryBanner = BannerMessage("Turn on the accessibility service to retry.", BannerKind.ERROR)
                                }
                            },
                            onCopyLast = {
                                if (AppRuntime.copyLast()) {
                                    recoveryBanner = BannerMessage("Last Dictation copied.", BannerKind.SUCCESS)
                                }
                            },
                            onCopyProblemDetails = {
                                val version = runCatching {
                                    packageManager.getPackageInfo(packageName, 0).versionName
                                }.getOrNull().orEmpty().ifEmpty { "0.1" }
                                val report = AppRuntime.problems.formatReport(appVersion = version)
                                getSystemService(ClipboardManager::class.java)
                                    .setPrimaryClip(ClipData.newPlainText("AFKeyboard problem details", report))
                                problemDetailsCopied = true
                            },
                            modifier = contentModifier,
                        )
                        Tab.VOCABULARY -> VocabularyScreen(
                            vocabularyStore = vocabularyStore,
                            modifier = contentModifier,
                        )
                        Tab.SETTINGS -> SettingsScreen(
                            apiKeySettings = apiKeySettings,
                            settingsStore = settingsStore,
                            onKeysSaved = { hasKeys = true },
                            modifier = contentModifier,
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        microphoneOn = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        accessibilityOn = getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName }
        resumeTick++
    }
}

@Composable
private fun AFBottomBar(
    currentTab: Tab,
    onSelect: (Tab) -> Unit,
) {
    val colors = LocalAFColors.current
    Surface(
        color = colors.cardBackground,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box {
            HorizontalDivider(color = colors.windowBorder, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Tab.entries.forEach { tab ->
                    val selected = tab == currentTab
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                onClick = { onSelect(tab) },
                            ),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) colors.secondaryButtonBackground else colors.cardBackground,
                        border = if (selected) BorderStroke(1.dp, colors.windowBorder) else null,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.primaryInk else colors.mutedText,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
