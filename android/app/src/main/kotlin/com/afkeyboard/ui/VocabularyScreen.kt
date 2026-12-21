package com.afkeyboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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

    var text by rememberSaveable { mutableStateOf("") }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var fileUnreadable by rememberSaveable { mutableStateOf(false) }
    var fileOverLimit by rememberSaveable { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(vocabularyStore) {
        if (!loaded) {
            val saved = withContext(Dispatchers.IO) { vocabularyStore.read() }
            fileUnreadable = saved == null
            fileOverLimit = saved != null && Keyterms.tokensOverLimit(saved) > 0
            text = saved?.joinToString("\n").orEmpty()
            loaded = true
        }
    }

    val terms = remember(text) { Keyterms.parse(text) }
    val used = remember(terms) { Keyterms.tokenCount(terms) }
    val over = remember(terms) { Keyterms.tokensOverLimit(terms) }

    val banner: BannerMessage? = when {
        over > 0 -> BannerMessage(overLimitMessage(over, fileOverLimit), BannerKind.ERROR)
        saveError != null -> BannerMessage(saveError!!, BannerKind.ERROR)
        fileUnreadable -> BannerMessage(
            "Your saved Vocabulary file couldn't be read, so Dictation is using an empty list. Saving replaces the file.",
            BannerKind.ERROR,
        )
        fileOverLimit -> BannerMessage(
            "Your saved Vocabulary file is too long, so Dictation is using an empty list until you save this trimmed list.",
            BannerKind.NOTE,
        )
        showSaved -> BannerMessage("Saved — applies on your next Dictation.", BannerKind.SUCCESS)
        else -> null
    }

    AFScreenColumn(title = "Vocabulary", modifier = modifier) {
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
                colors = afTextFieldColors(),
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

            banner?.let { AFBanner(it) }
        }
    }
}

private fun overLimitMessage(over: Int, fileOverLimit: Boolean) = if (fileOverLimit) {
    "Your saved Vocabulary file is too long, so Dictation is using an empty list. Remove about $over characters and save."
} else {
    "List is too long to save. Remove about $over characters so speech recognition stays reliable."
}
