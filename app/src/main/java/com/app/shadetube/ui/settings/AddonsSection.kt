package com.app.shadetube.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.shadetube.R
import com.app.shadetube.core.SettingsStore
import com.app.shadetube.playback.AudioAddon
import kotlinx.coroutines.launch
import com.app.shadetube.ui.components.ShadeDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.CancellationException

@Composable
internal fun AddonsSection(vm: SettingsViewModel, contentPadding: PaddingValues) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var feedback by rememberSaveable { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    val url = settings.audioAddonSecret

    SettingsScaffold(stringResource(R.string.settings_addons), contentPadding) {
        item {
            SettingsRow(
                title = stringResource(R.string.addon_source),
                subtitle = if (url.isBlank()) stringResource(R.string.addon_source_empty) else "••••••••",
                chevron = true,
                enabled = !testing,
                onClick = { editing = true },
            )
        }
        item {
            SettingsRow(
                title = stringResource(R.string.addon_test),
                subtitle = feedback.ifBlank { stringResource(R.string.addon_playback_policy) },
                enabled = url.isNotBlank() && !testing,
                onClick = {
                    testing = true
                    feedback = context.getString(R.string.addon_testing)
                    scope.launch {
                        try {
                            val name = AudioAddon.test(url)
                            feedback = context.getString(R.string.addon_connected, name)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            feedback = context.getString(R.string.addon_unreachable)
                        } finally {
                            testing = false
                        }
                    }
                },
            )
        }
        if (url.isNotBlank()) {
            item {
                SettingsRow(
                    title = stringResource(R.string.addon_remove),
                    enabled = !testing,
                    destructive = true,
                    onClick = {
                        SettingsStore.update { it.copy(audioAddonSecret = "") }
                        feedback = ""
                    },
                )
            }
        }
    }
    if (editing) {
        var input by remember { mutableStateOf("") }
        ShadeDialog(
            title = stringResource(R.string.addon_source),
            text = stringResource(R.string.addon_source_help),
            confirmLabel = stringResource(R.string.action_ok),
            onDismissRequest = { editing = false },
            onConfirm = {
                val value = input.trim()
                editing = false
                testing = true
                feedback = context.getString(R.string.addon_testing)
                scope.launch {
                    try {
                        val secret = AudioAddon.validateAndSeal(value)
                        SettingsStore.update { it.copy(audioAddonSecret = secret) }
                        feedback = ""
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        feedback = context.getString(R.string.addon_invalid_url)
                    } finally {
                        testing = false
                    }
                }
            },
            content = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 4096) input = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                )
            },
        )
    }
}
