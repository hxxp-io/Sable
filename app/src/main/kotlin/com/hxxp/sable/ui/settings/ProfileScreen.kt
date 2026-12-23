package com.hxxp.sable.ui.settings

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.ui.common.contraceptionLabelRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Profile (S.4): optional photo + display name + cycle context (birth year, hormonal contraception).
 * The picture uses the PERMISSIONLESS Android photo picker (no storage permission, Part D #2) and is
 * stored compressed + encrypted. Text fields debounce their writes and flush on leave; everything is
 * optional and stays on-device. Deliberation: we collect only fields that are personalisation
 * (name/photo) or clinically load-bearing (age band → regularity thresholds; contraception →
 * withdrawal-bleed handling) — nothing more.
 */
@Composable
fun ProfileScreen(viewModel: SettingsViewModel, onBack: () -> Unit, onOpenBirthControl: () -> Unit) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val avatarBytes by viewModel.avatarBytes.collectAsStateWithLifecycle()

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.onAvatarPicked(it) }
    }

    SettingsScaffold(titleRes = R.string.profile_title, onBack = onBack) { modifier ->
        Column(
            modifier = modifier
                // enableEdgeToEdge() sets decorFitsSystemWindows=false, so the platform no longer
                // resizes the window for the keyboard - and targetSdk 36 (Android 16) removes the
                // opt-out, so this must be handled in Compose. Scaffold's default contentWindowInsets
                // is systemBars, NOT ime, so without this the soft keyboard covers the field being
                // typed into.
                //
                // ORDER: imePadding comes BEFORE verticalScroll so it shrinks the scroll VIEWPORT.
                // Applied after (i.e. inside the scroll container) it would merely pad the content,
                // leaving the viewport extending under the keyboard - so Compose's focus-driven
                // auto-scroll could still bring a field "into view" at a position the keyboard covers.
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            AvatarSection(
                avatarBytes = avatarBytes,
                onPick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onRemove = { viewModel.clearAvatar() },
            )

            DisplayNameField(current = profile.displayName, onSave = viewModel::setDisplayName)

            BirthYearField(current = profile.birthYear, onSave = viewModel::setBirthYear)

            BirthControlLink(current = profile.contraception, onOpen = onOpenBirthControl)

            Text(
                text = stringResource(R.string.profile_privacy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AvatarSection(avatarBytes: ByteArray?, onPick: () -> Unit, onRemove: () -> Unit) {
    // Decode off the main thread; re-runs only when the bytes change.
    val imageBitmap: ImageBitmap? by produceState<ImageBitmap?>(initialValue = null, avatarBytes) {
        val bytes = avatarBytes
        value = if (bytes == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable(onClick = onPick),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = imageBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = stringResource(R.string.profile_photo),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(88.dp).clip(androidx.compose.foundation.shape.CircleShape),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = stringResource(R.string.profile_photo),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick = onPick, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(if (avatarBytes == null) R.string.profile_add_photo else R.string.profile_change_photo))
            }
            if (avatarBytes != null) {
                TextButton(onClick = onRemove, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.profile_remove_photo))
                }
            }
        }
    }
}

@Composable
private fun DisplayNameField(current: String?, onSave: (String?) -> Unit) {
    val cur = current.orEmpty()
    var text by rememberSaveable { mutableStateOf(cur) }
    var focused by remember { mutableStateOf(false) }
    val persist: (String) -> Unit = { onSave(it.ifBlank { null }) }
    SyncSaveEffects(cur = cur, text = text, focused = focused, onSeed = { text = it }) { persist(it) }

    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(stringResource(R.string.profile_display_name)) },
        placeholder = { Text(stringResource(R.string.profile_display_name_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
    )
}

@Composable
private fun BirthYearField(current: Int?, onSave: (Int?) -> Unit) {
    val cur = current?.toString().orEmpty()
    var text by rememberSaveable { mutableStateOf(cur) }
    var focused by remember { mutableStateOf(false) }
    val persist: (String) -> Unit = persist@{ value ->
        val year = value.trim().toIntOrNull()
        val maxYear = java.time.Year.now().value // no future birth years; computed so it never ages
        val valid = (year == null && value.isBlank()) || (year != null && year in MIN_YEAR..maxYear)
        if (!valid) return@persist
        val newValue = if (value.isBlank()) null else year
        if (newValue != current) onSave(newValue)
    }
    SyncSaveEffects(cur = cur, text = text, focused = focused, onSeed = { text = it }) { persist(it) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { new -> if (new.length <= 4 && new.all { c -> c.isDigit() }) text = new },
            label = { Text(stringResource(R.string.profile_birth_year)) },
            placeholder = { Text(stringResource(R.string.profile_birth_year_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        )
        Text(
            text = stringResource(R.string.profile_birth_year_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Shared sync/save logic for a text field backed by an async-loaded persisted value:
 *  • pick up the persisted/external value into the editor ONLY when the user isn't editing ([focused]),
 *    so a debounced write coming back never clobbers characters typed during the round-trip;
 *  • persist after a short idle ([SAVE_DEBOUNCE_MS]) so we don't write on every keystroke;
 *  • flush the last edit on dispose (navigating away before the debounce) — the write runs in the VM's
 *    scope, which outlives the screen. Uses [rememberUpdatedState] so the flush sees the latest values.
 */
@Composable
private fun SyncSaveEffects(
    cur: String,
    text: String,
    focused: Boolean,
    onSeed: (String) -> Unit,
    onPersist: (String) -> Unit,
) {
    LaunchedEffect(cur, focused) { if (!focused) onSeed(cur) }
    LaunchedEffect(text) {
        if (text != cur) {
            delay(SAVE_DEBOUNCE_MS)
            onPersist(text)
        }
    }
    val latestText = rememberUpdatedState(text)
    val latestCur = rememberUpdatedState(cur)
    val latestPersist = rememberUpdatedState(onPersist)
    DisposableEffect(Unit) {
        onDispose { if (latestText.value != latestCur.value) latestPersist.value(latestText.value) }
    }
}

/** Opens the birth control page, which keeps the dates as well as the method. */
@Composable
private fun BirthControlLink(current: ContraceptionType?, onOpen: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.settings_entry_birth_control), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(
                text = stringResource(current?.let(::contraceptionLabelRes) ?: R.string.profile_not_set),
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = stringResource(R.string.profile_contraception_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val SAVE_DEBOUNCE_MS = 450L
private const val MIN_YEAR = 1900
