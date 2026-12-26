package fairylight.sunken.dev.ui.scan

import fairylight.sunken.dev.ui.common.screenTitle
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.core.app.ActivityCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import fairylight.sunken.dev.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(viewModel: ScanViewModel, onDone: () -> Unit, onBack: () -> Unit, importing: Boolean = false) {
    val context = LocalContext.current
    val view = LocalView.current
    val outcome by viewModel.outcome.collectAsStateWithLifecycle()
    val offered by viewModel.offered.collectAsStateWithLifecycle()

    LaunchedEffect(outcome) {
        if (viewModel.takeSuccessFeedback()) {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
            )
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                modifier = Modifier.screenTitle(stringResource(R.string.scan_title)),
                title = { Text(stringResource(R.string.scan_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
            )
        },
    ) { padding ->
        val current = outcome
        val offer = offered
        if (current != null) {
            ScanResultContent(
                outcome = current,
                onDone = onDone,
                onRetry = viewModel::retry,
                onLeaveAndRetry = viewModel::leaveAndRetry,
                onCancel = onBack,
                activeEvent = viewModel.activeEvent,
                onOpenSecuritySettings = { context.startSafely(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                modifier = Modifier.padding(padding),
                onWristNumber = viewModel::onWristNumber,
            )
        } else if (importing && offer != null) {
            JoinConfirmContent(offer, onJoin = viewModel::join, onCancel = onBack, modifier = Modifier.padding(padding))
        } else if (importing) {
            fairylight.sunken.dev.ui.common.CenteredColumn(Modifier.padding(padding)) {
                androidx.compose.material3.CircularProgressIndicator()
                Text(stringResource(R.string.import_reading), style = MaterialTheme.typography.titleMedium)
            }
        } else {
            CameraPermissionGate(Modifier.padding(padding), onBack = onBack) {
                QrCamera(onCode = viewModel::onScanned, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * Asks for the camera with the system prompt as soon as the scanner opens (the guest just
 * tapped "Scan"). Anything else - a refusal, or no camera at all - is a dialog over the
 * scanner instead of a separate, mostly empty screen.
 */
@Composable
internal fun CameraPermissionGate(modifier: Modifier, onBack: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var hasPermission by remember { mutableStateOf(granted()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        asked = true
        hasPermission = it
    }
    val hasCamera = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    LifecycleResumeEffect(Unit) {
        hasPermission = granted()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        if (hasCamera && !hasPermission && !asked) launcher.launch(Manifest.permission.CAMERA)
    }
    when {
        !hasCamera -> AlertDialog(
            onDismissRequest = onBack,
            title = { Text(stringResource(R.string.scan_camera_title)) },
            text = { Text(stringResource(R.string.scan_no_camera)) },
            confirmButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.navigate_back)) } },
        )
        hasPermission -> Box(modifier) { content() }
        asked -> {
            // After a refusal the system may still show its prompt once more; otherwise only app settings help.
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
            AlertDialog(
                onDismissRequest = onBack,
                title = { Text(stringResource(R.string.scan_camera_title)) },
                text = {
                    Text(
                        stringResource(R.string.scan_camera_reason) +
                            if (canAskAgain) "" else "\n\n" + stringResource(R.string.scan_camera_denied),
                    )
                },
                confirmButton = {
                    if (canAskAgain) {
                        TextButton(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.scan_allow_camera)) }
                    } else {
                        TextButton(onClick = {
                            context.startSafely(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                            )
                        }) { Text(stringResource(R.string.setup_open_app_settings)) }
                    }
                },
                dismissButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.navigate_back)) } },
            )
        }
    }
}

/** Camera preview that reports QR codes, read fully offline by ML Kit's bundled model. */
@Composable
internal fun QrCamera(onCode: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnCode by rememberUpdatedState(onCode)
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            // Tablets may only have a front camera; a code can be held up to it. Any camera at all
            // is checked before this composable is shown.
            @SuppressLint("UnsupportedChromeOsCameraSystemFeature")
            val hasBackCamera = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA)
            if (!hasBackCamera) {
                cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
            }
        }
    }
    val description = stringResource(R.string.scan_camera_description)

    DisposableEffect(lifecycleOwner) {
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
        )
        val executor = ContextCompat.getMainExecutor(context)
        controller.setImageAnalysisAnalyzer(
            executor,
            MlKitAnalyzer(listOf(scanner), ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL, executor) { result ->
                result.getValue(scanner)?.firstNotNullOfOrNull { it.rawValue }?.let(currentOnCode)
            },
        )
        controller.bindToLifecycle(lifecycleOwner)
        onDispose {
            controller.unbind()
            scanner.close()
        }
    }

    AndroidView(
        factory = {
            PreviewView(it).apply {
                // The other mode paints the picture on its own surface, beyond the edges of a view with another shape.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                this.controller = controller
            }
        },
        modifier = modifier.clipToBounds().semantics { contentDescription = description },
    )
}

private fun Context.startSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
