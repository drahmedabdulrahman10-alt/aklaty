package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ai.ApiTestState
import com.example.data.model.AiProviderType
import com.example.data.model.FoodCatalogDefaults
import com.example.data.model.UserSettings
import com.example.ui.SettingsDraft
import com.example.ui.components.AklatyCard
import com.example.ui.components.MealFilterPill
import com.example.ui.theme.LocalAklatyColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsGeminiConfigCard(
    settings: UserSettings,
    draft: SettingsDraft,
    apiTestState: ApiTestState,
    onUpdateDraft: ((SettingsDraft) -> SettingsDraft) -> Unit,
    onSelectAiProvider: (AiProviderType) -> Unit,
    onSaveGeminiConfig: (apiKey: String, model: String) -> Unit,
    onTestGeminiKey: (apiKey: String, model: String) -> Unit,
    onSaveCustomAiConfig: (baseUrl: String, apiKey: String, model: String) -> Unit,
    onTestCustomAiConfig: (baseUrl: String, apiKey: String, model: String) -> Unit
) {
    val semantic = LocalAklatyColors.current
    val invalidModelError = stringResource(R.string.settings_error_invalid_model)

    val selectedProvider = draft.aiProvider ?: settings.aiProvider

    // Gemini draft state
    val apiKeyText = draft.apiKeyText ?: settings.geminiApiKey
    val modelText = draft.modelText ?: settings.geminiModel

    // Custom OpenAI-compatible draft state
    val customBaseUrlText = draft.customBaseUrlText ?: settings.customAiBaseUrl
    val customApiKeyText = draft.customApiKeyText ?: settings.customAiApiKey
    val customModelText = draft.customModelText ?: settings.customAiModel

    val hasUnsaved = when (selectedProvider) {
        AiProviderType.GEMINI ->
            apiKeyText != settings.geminiApiKey || modelText != settings.geminiModel
        AiProviderType.OPENAI_COMPATIBLE ->
            customBaseUrlText != settings.customAiBaseUrl ||
                customApiKeyText != settings.customAiApiKey ||
                customModelText != settings.customAiModel
    }

    var validationError by remember(selectedProvider) { mutableStateOf<String?>(null) }
    var showApiKey by remember { mutableStateOf(false) }

    AklatyCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = semantic.aiAccent
            )
            Text(
                text = stringResource(R.string.settings_ai_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_gemini_privacy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (hasUnsaved) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = semantic.amberBg,
                modifier = Modifier.testTag("settings_gemini_unsaved_badge")
            ) {
                Text(
                    text = stringResource(R.string.settings_unsaved_changes),
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.amber,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Provider Selector: Gemini (default) vs OpenAI-compatible (مخصص)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MealFilterPill(
                label = AiProviderType.GEMINI.arabicLabel,
                selected = selectedProvider == AiProviderType.GEMINI,
                onClick = { onSelectAiProvider(AiProviderType.GEMINI) },
                modifier = Modifier
                    .weight(0.42f)
                    .testTag("ai_provider_gemini")
            )
            MealFilterPill(
                label = AiProviderType.OPENAI_COMPATIBLE.arabicLabel,
                selected = selectedProvider == AiProviderType.OPENAI_COMPATIBLE,
                onClick = { onSelectAiProvider(AiProviderType.OPENAI_COMPATIBLE) },
                modifier = Modifier
                    .weight(0.58f)
                    .testTag("ai_provider_custom")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selectedProvider == AiProviderType.GEMINI) {
            OutlinedTextField(
                value = apiKeyText,
                onValueChange = { raw -> onUpdateDraft { it.copy(apiKeyText = raw) } },
                label = { Text(stringResource(R.string.settings_api_key_label)) },
                placeholder = { Text("AIza...") },
                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showApiKey = !showApiKey }) {
                        Icon(
                            imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(R.string.cd_toggle_key_visibility)
                        )
                    }
                },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gemini_api_key_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = modelText,
                onValueChange = { raw ->
                    onUpdateDraft { it.copy(modelText = raw) }
                    validationError = null
                },
                label = { Text(stringResource(R.string.settings_model_label)) },
                isError = validationError != null,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gemini_model_input")
            )

            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FoodCatalogDefaults.GEMINI_MODEL_PRESETS.forEach { preset ->
                    val selected = modelText.trim() == preset
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) semantic.aiAccentBg else MaterialTheme.colorScheme.surfaceVariant,
                        border = if (selected) BorderStroke(1.dp, semantic.aiAccent) else null,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                onUpdateDraft { it.copy(modelText = preset) }
                                validationError = null
                            }
                    ) {
                        Text(
                            text = preset,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) semantic.aiAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        } else {
            // Custom OpenAI-compatible provider form
            OutlinedTextField(
                value = customBaseUrlText,
                onValueChange = { raw ->
                    onUpdateDraft { it.copy(customBaseUrlText = raw) }
                    validationError = null
                },
                label = { Text("رابط الـ API (Base URL)") },
                placeholder = { Text("http://192.168.1.5:3001/v1") },
                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_ai_base_url_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = customApiKeyText,
                onValueChange = { raw ->
                    onUpdateDraft { it.copy(customApiKeyText = raw) }
                    validationError = null
                },
                label = { Text("مفتاح الـ API المخصص (Bearer Key)") },
                placeholder = { Text("freellmapi-...") },
                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showApiKey = !showApiKey }) {
                        Icon(
                            imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(R.string.cd_toggle_key_visibility)
                        )
                    }
                },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_ai_api_key_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = customModelText,
                onValueChange = { raw ->
                    onUpdateDraft { it.copy(customModelText = raw) }
                    validationError = null
                },
                label = { Text("اسم الموديل (Model)") },
                placeholder = { Text("auto") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_ai_model_input")
            )

            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                UserSettings.CUSTOM_MODEL_PRESETS.forEach { preset ->
                    val selected = customModelText.trim().equals(preset, ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) semantic.aiAccentBg else MaterialTheme.colorScheme.surfaceVariant,
                        border = if (selected) BorderStroke(1.dp, semantic.aiAccent) else null,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                onUpdateDraft { it.copy(customModelText = preset) }
                                validationError = null
                            }
                    ) {
                        Text(
                            text = preset,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) semantic.aiAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "مع Free LLM API اختار auto وهو هيختار الموديل ويبدّل لوحده لما الحصة المجانية تخلص (auto:fast أسرع، auto:smart أذكى). يدعم أي خدمة متوافقة مع OpenAI (/v1/chat/completions). الصور بتشتغل بس لو فيه موديل بيدعم Vision.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        validationError?.let { err ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.rose
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    if (selectedProvider == AiProviderType.GEMINI) {
                        val cleanModel = modelText.trim().ifEmpty { UserSettings.DEFAULT_GEMINI_MODEL }
                        if (!UserSettings.isValidGeminiModel(cleanModel)) {
                            validationError = invalidModelError
                        } else {
                            validationError = null
                            onSaveGeminiConfig(apiKeyText, cleanModel)
                        }
                    } else {
                        val cleanBase = UserSettings.normalizeCustomBaseUrl(customBaseUrlText)
                        val cleanModel = customModelText.trim()
                        when {
                            cleanBase.isNotEmpty() && !UserSettings.isValidCustomBaseUrl(cleanBase) ->
                                validationError = "رابط الـ API غير صالح — لازم يبدأ بـ https:// (مثلاً https://api.openai.com/v1)"
                            cleanModel.isNotEmpty() && !UserSettings.isValidCustomModel(cleanModel) ->
                                validationError = "اسم الموديل غير صالح"
                            else -> {
                                validationError = null
                                onSaveCustomAiConfig(cleanBase, customApiKeyText, cleanModel)
                            }
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier
                    .weight(0.45f)
                    .testTag("save_gemini_config_button")
            ) {
                Text(stringResource(R.string.settings_save))
            }

            Button(
                onClick = {
                    if (selectedProvider == AiProviderType.GEMINI) {
                        val cleanModel = modelText.trim().ifEmpty { UserSettings.DEFAULT_GEMINI_MODEL }
                        if (!UserSettings.isValidGeminiModel(cleanModel)) {
                            validationError = invalidModelError
                        } else {
                            validationError = null
                            onTestGeminiKey(apiKeyText, cleanModel)
                        }
                    } else {
                        val cleanBase = UserSettings.normalizeCustomBaseUrl(customBaseUrlText)
                        val cleanModel = customModelText.trim()
                        when {
                            !UserSettings.isValidCustomBaseUrl(cleanBase) ->
                                validationError = "رابط الـ API غير صالح — لازم يبدأ بـ https:// (مثلاً https://api.openai.com/v1)"
                            customApiKeyText.trim().isEmpty() ->
                                validationError = "من فضلك اكتب مفتاح الـ API الأول"
                            !UserSettings.isValidCustomModel(cleanModel) ->
                                validationError = "من فضلك اكتب اسم الموديل الأول"
                            else -> {
                                validationError = null
                                onTestCustomAiConfig(cleanBase, customApiKeyText, cleanModel)
                            }
                        }
                    }
                },
                enabled = apiTestState !is ApiTestState.Testing,
                colors = ButtonDefaults.buttonColors(containerColor = semantic.aiAccent),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier
                    .weight(0.55f)
                    .testTag("test_gemini_key_button")
            ) {
                if (apiTestState is ApiTestState.Testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_testing_key))
                } else {
                    Text(stringResource(R.string.settings_test_key))
                }
            }
        }

        when (apiTestState) {
            is ApiTestState.Success -> {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = semantic.emeraldBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = semantic.emerald
                        )
                        Text(
                            text = apiTestState.message,
                            style = MaterialTheme.typography.titleSmall,
                            color = semantic.emerald
                        )
                    }
                }
            }
            is ApiTestState.Error -> {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = semantic.roseBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = semantic.rose
                        )
                        Text(
                            text = apiTestState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.rose
                        )
                    }
                }
            }
            else -> Unit
        }
    }
}

@Composable
internal fun SettingsBackupCard(
    onExportJsonClick: () -> Unit,
    onImportJsonClick: () -> Unit,
    onRequestClearToday: () -> Unit,
    clearDayLabel: String,
    onRequestResetFoods: () -> Unit
) {
    val semantic = LocalAklatyColors.current

    AklatyCard {
        Text(
            text = stringResource(R.string.settings_backup_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_backup_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onExportJsonClick,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("export_json_button")
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.settings_export_json))
            }

            OutlinedButton(
                onClick = onImportJsonClick,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("import_json_button")
            ) {
                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.settings_import_json))
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onRequestClearToday,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.rose),
                border = BorderStroke(1.dp, semantic.rose.copy(alpha = 0.4f)),
                contentPadding = PaddingValues(vertical = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("clear_today_button")
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.settings_clear_day, clearDayLabel), fontSize = 13.sp)
            }

            OutlinedButton(
                onClick = onRequestResetFoods,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("reset_foods_button")
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.settings_reset_foods), fontSize = 13.sp)
            }
        }
    }
}
