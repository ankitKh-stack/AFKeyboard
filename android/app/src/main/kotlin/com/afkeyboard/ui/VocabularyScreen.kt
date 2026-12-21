package com.afkeyboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.afkeyboard.pipeline.Keyterms
import com.afkeyboard.settings.VocabularyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VocabularyScreen(
    vocabularyStore: VocabularyStore,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAFColors.current
    val scope = rememberCoroutineScope()

    var text by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var fileUnreadable by remember { mutableStateOf(false) }
    var fileOverLimit by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(vocabularyStore) {
        val saved = withContext(Dispatchers.IO) { vocabularyStore.read() }
        fileUnreadable = saved == null
        fileOverLimit = saved != null && Keyterms.tokensOverLimit(saved) > 0
        text = saved?.joinToString("\n").orEmpty()
        loaded = true
    }

    val terms = remember(text) { Keyterms.parse(text) }
    val used = remember(terms) { Keyterms.tokenCount(terms) }
    val over = remember(terms) { Keyterms.tokensOverLimit(terms) }

    val banner: Pair<String, BannerKind>? = when {
        over > 0 -> overLimitMessage(over, fileOverLimit) to BannerKind.ERROR
        saveError != null -> saveError!! to BannerKind.ERROR
        fileUnreadable -> "Your saved Vocabulary file couldn't be read, so Dictation is using an empty list. Saving replaces the file." to BannerKind.ERROR
        fileOverLimit -> "Your saved Vocabulary file is too long, so Dictation is using an empty list until you save this trimmed list." to BannerKind.NOTE
        showSaved -> "Saved — applies on your next Dictation." to BannerKind.SUCCESS
        else -> null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Vocabulary",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.primaryInk,
            modifier = Modifier.semantics { heading() },
        )

        AFCard {
            Text(
                text = "Names and words speech-to-text should listen for",
                style = MaterialTheme.typography.titleMedium,
                color = colors.primaryInk,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Enter one word or phrase per line, or paste your list from the PC. Blank lines and duplicates are dropped automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText,
            )

            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    showSaved = false
                    saveError = null
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = loaded && !saving,
                label = { Text("Vocabulary list") },
                placeholder = { Text("Groq\nSiobhán O'Neill\nAFKeyboard") },
                isError = over > 0,
                minLines = 6,
                maxLines = 14,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.inputBackground,
                    unfocusedContainerColor = colors.inputBackground,
                    focusedBorderColor = colors.primaryInk,
                    unfocusedBorderColor = colors.inputBorder,
                    errorBorderColor = colors.errorBorder,
                    errorLabelColor = colors.errorForeground,
                ),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${terms.size} ${if (terms.size == 1) "term" else "terms"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedText,
                )
                Text(
                    text = "$used / ${Keyterms.MAX_TOKENS}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (over > 0) colors.errorForeground else colors.mutedText,
                    modifier = Modifier.semantics {
                        contentDescription = "$used of ${Keyterms.MAX_TOKENS} limit used"
                    },
                )
            }

            AFPrimaryButton(
                text = if (saving) "Saving…" else "Save",
                enabled = loaded && !saving && over == 0,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    saving = true
                    showSaved = false
                    saveError = null
                    scope.launch {
                        try {
                            val rejectedOver = withContext(Dispatchers.IO) { vocabularyStore.save(text) }
                            if (rejectedOver > 0) {
                                saveError = overLimitMessage(rejectedOver, fileOverLimit)
                            } else {
                                fileUnreadable = false
                                fileOverLimit = false
                                showSaved = true
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            saveError = "Not saved. Couldn't write the Vocabulary file."
                        }
                        saving = false
                    }
                },
            )

            banner?.let { (message, kind) ->
                AFBanner(text = message, kind = kind)
            }
        }
    }
}

private fun overLimitMessage(over: Int, fileOverLimit: Boolean) = if (fileOverLimit) {
    "Your saved Vocabulary file is too long, so Dictation is using an empty list. Remove about $over characters and save."
} else {
    "List is too long to save. Remove about $over characters so speech recognition stays reliable."
}
