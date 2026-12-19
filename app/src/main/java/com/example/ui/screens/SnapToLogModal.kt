package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AiDetectedFoodItem
import com.example.ui.theme.LocalAklatyColors
import com.example.util.MediaUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnapToLogModal(
    isAnalyzing: Boolean,
    detectedItems: List<AiDetectedFoodItem>,
    onAnalyzePhotoBase64: (String) -> Unit,
    onUpdateItems: (List<AiDetectedFoodItem>) -> Unit,
    onConfirmLog: (List<AiDetectedFoodItem>) -> Unit,
    onShowError: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val semantic = LocalAklatyColors.current

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    // BUG-07: saved so the photo is not lost if Android kills the app while the camera is open.
    var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    fun cleanupTempResources() {
        MediaUtils.deleteCameraFileForUri(context, pendingCameraUri)
        pendingCameraUri = null
        previewBitmap = null
    }

    // BUG-07: on dispose (which also happens on rotation / activity recreation) we must NOT
    // delete the pending camera file — the camera result may still be on its way. Explicit
    // close paths call cleanupTempResources(); orphans are purged by cleanupStaleCameraFiles().
    DisposableEffect(Unit) {
        onDispose { previewBitmap = null }
    }

    fun handleImageUri(uri: Uri, deleteCameraAfterRead: Boolean = false) {
        scope.launch {
            try {
                MediaUtils.prepareMealImage(context, uri, maxDimension = 800)
                    .onSuccess { (bmp, base64) ->
                        previewBitmap = bmp
                        onAnalyzePhotoBase64(base64)
                    }
                    .onFailure { err ->
                        onShowError(err.message ?: "مقدرتش أجهّز الصورة")
                    }
            } finally {
                if (deleteCameraAfterRead) {
                    MediaUtils.deleteCameraFileForUri(context, uri)
                    if (pendingCameraUri == uri) pendingCameraUri = null
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            handleImageUri(uri, deleteCameraAfterRead = true)
        } else if (uri != null) {
            MediaUtils.deleteCameraFileForUri(context, uri)
            pendingCameraUri = null
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            handleImageUri(uri, deleteCameraAfterRead = false)
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            cleanupTempResources()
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
                    text = stringResource(R.string.ai_snap_modal_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = {
                    cleanupTempResources()
                    onDismiss()
                }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            previewBitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "صورة الطبق المختارة",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(22.dp))
                )
            }

            if (isAnalyzing) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = semantic.aiAccentBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(18.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                            color = semantic.aiAccent
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.ai_analyzing_photo),
                            style = MaterialTheme.typography.titleSmall,
                            color = semantic.aiAccent
                        )
                    }
                }
            } else if (detectedItems.isEmpty()) {
                Text(
                    text = "صوّر طبقك بالكاميرا أو اختار صورة من المعرض، وهيتم ضغطها تلقائياً على جهازك وتقدير الأصناف والسعرات قبل التسجيل.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = {
                            runCatching {
                                val uri = MediaUtils.createCameraPhotoUri(context)
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            }.onFailure {
                                onShowError("الكاميرا مش متاحة — جرب تختار صورة من المعرض")
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(vertical = 16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("snap_camera_button")
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.ai_camera_button))
                    }

                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(vertical = 16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("snap_gallery_button")
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.ai_gallery_button))
                    }
                }
            } else {
                AiDetectedPreviewList(
                    items = detectedItems,
                    showEstimatedBadge = true,
                    onUpdateItems = onUpdateItems,
                    onConfirm = {
                        onConfirmLog(detectedItems)
                        onDismiss()
                    },
                    onRetry = {
                        previewBitmap = null
                        onUpdateItems(emptyList())
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
