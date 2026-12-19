package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.AiDetectedFoodItem
import com.example.ui.theme.LocalAklatyColors
import com.example.util.VoiceNoteRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceToLogModal(
    isAnalyzing: Boolean,
    detectedItems: List<AiDetectedFoodItem>,
    onAnalyzeAudio: (base64: String) -> Unit,
    onAnalyzeText: (text: String) -> Unit,
    onUpdateItems: (List<AiDetectedFoodItem>) -> Unit,
    onConfirmLog: (List<AiDetectedFoodItem>) -> Unit,
    onShowError: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val semantic = LocalAklatyColors.current

    val recorder = remember { VoiceNoteRecorder(context) }
    var isRecording by remember { mutableStateOf(false) }
    var secondsElapsed by remember { mutableIntStateOf(0) }
    var fallbackText by rememberSaveable { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose { recorder.cancel() }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            secondsElapsed = 0
            while (isRecording && secondsElapsed < 45) {
                delay(1000)
                secondsElapsed++
            }
            if (isRecording) {
                isRecording = false
                // PERF-03: read and Base64-encode the audio file off the main thread.
                withContext(Dispatchers.IO) { recorder.stopAndReadBase64() }
                    .onSuccess { onAnalyzeAudio(it) }
                    .onFailure { onShowError(it.message ?: "تعذر حفظ الصوت") }
            }
        }
    }

    fun startVoiceCapture() {
        recorder.startRecording()
            .onSuccess { isRecording = true }
            .onFailure { onShowError("تعذر تشغيل الميكروفون — تقدر تكتب اللي أكلته تحت") }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceCapture()
        } else {
            onShowError("إذن الميكروفون مرفوض — تقدر تكتب الأكلة تحت عادي")
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            recorder.cancel()
            onDismiss()
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.ai_voice_modal_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = {
                    recorder.cancel()
                    onDismiss()
                }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            if (detectedItems.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isRecording) "اتكلم دلوقتي وقول أكلت إيه بالمصري..."
                        else "اضغط على الميكروفون وقول وجبتك\nمثلاً: أكلت طبق فول ونص رغيف وبيضتين مسلوقين",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Surface(
                        shape = CircleShape,
                        color = if (isRecording) semantic.rose else MaterialTheme.colorScheme.primary,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(92.dp)
                            .testTag("record_voice_fab")
                            .clip(CircleShape)
                            .clickable(enabled = !isAnalyzing) {
                                if (isRecording) {
                                    isRecording = false
                                    scope.launch {
                                        withContext(Dispatchers.IO) { recorder.stopAndReadBase64() }
                                            .onSuccess { onAnalyzeAudio(it) }
                                            .onFailure { onShowError(it.message ?: "التسجيل قصير جداً") }
                                    }
                                } else {
                                    val hasPerm = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPerm) {
                                        startVoiceCapture()
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (isRecording) "إيقاف التسجيل" else "بدء التسجيل الصوتي",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }

                    if (isRecording) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = semantic.roseBg
                        ) {
                            Text(
                                text = "جاري التسجيل • 00:${secondsElapsed.toString().padStart(2, '0')} — اضغط للإيقاف والتحليل",
                                style = MaterialTheme.typography.labelLarge,
                                color = semantic.rose,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (isAnalyzing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text(
                                text = stringResource(R.string.ai_analyzing_voice),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "أو اكتب اللي أكلته بالعامية:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = fallbackText,
                        onValueChange = { fallbackText = it },
                        placeholder = { Text("مثال: فطرت طبق فول ورغيف عيش بلدي وبيضة مسلوقة") },
                        minLines = 2,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_text_fallback_input")
                    )
                    Button(
                        onClick = {
                            if (fallbackText.isNotBlank()) onAnalyzeText(fallbackText.trim())
                        },
                        enabled = fallbackText.isNotBlank() && !isAnalyzing && !isRecording,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("analyze_voice_text_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.ai_analyze_text_button))
                    }
                }
            } else {
                AiDetectedPreviewList(
                    items = detectedItems,
                    showEstimatedBadge = false,
                    onUpdateItems = onUpdateItems,
                    onConfirm = {
                        onConfirmLog(detectedItems)
                        onDismiss()
                    },
                    onRetry = { onUpdateItems(emptyList()) }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
