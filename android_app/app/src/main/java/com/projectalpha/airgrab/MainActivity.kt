package com.projectalpha.airgrab

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import com.projectalpha.airgrab.ui.theme.AndroidAirGrabTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity(), HandTrackingHelper.LandmarkerListener {

    private lateinit var cameraExecutor: ExecutorService
    private lateinit var handTrackingHelper: HandTrackingHelper
    private lateinit var networkClient: AirGrabNetworkClient

    private val viewModel: GalleryViewModel by viewModels()

    private var hasCameraPermission by mutableStateOf(false)
    private var hasStoragePermission by mutableStateOf(false)
    private var connectionState by mutableStateOf<AirGrabNetworkClient.ConnectionState>(AirGrabNetworkClient.ConnectionState.Disconnected)

    // UI Flow State
    private var selectedImageUri by mutableStateOf<String?>(null) // null = Gallery, non-null = Fullscreen
    private var isGrabbed by mutableStateOf(false)

    // Hand tracking gesture state
    private var isPinching by mutableStateOf(false)
    private var isFist by mutableStateOf(false)

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            hasCameraPermission = permissions[Manifest.permission.CAMERA] == true
            hasStoragePermission = permissions[Manifest.permission.READ_MEDIA_IMAGES] == true || permissions[Manifest.permission.READ_EXTERNAL_STORAGE] == true
            
            if (hasStoragePermission) {
                viewModel.loadLocalImages(this)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()
        handTrackingHelper = HandTrackingHelper(this, this)
        networkClient = AirGrabNetworkClient(this)
        
        val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.INTERNET, Manifest.permission.ACCESS_NETWORK_STATE, Manifest.permission.READ_MEDIA_IMAGES)
        } else {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.INTERNET, Manifest.permission.ACCESS_NETWORK_STATE, Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        requestPermissionLauncher.launch(requiredPermissions)

        networkClient.startDiscovery()

        setContent {
            AndroidAirGrabTheme {
                val state by networkClient.connectionState.collectAsState(initial = AirGrabNetworkClient.ConnectionState.Disconnected)
                connectionState = state
                val images by viewModel.images.collectAsState()
                val view = LocalView.current

                LaunchedEffect(Unit) {
                    networkClient.incomingMessages.collect { msg ->
                        if (msg.contains("DROP_SUCCESS")) {
                            Log.i("MainActivity", "Received DROP_SUCCESS from Mac. Resetting state.")
                            isGrabbed = false
                            selectedImageUri = null
                        }
                    }
                }

                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF121212)) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        
                        // 1. Invisible Background Camera Feed (Runs MediaPipe continuously)
                        if (hasCameraPermission) {
                            CameraPreview(
                                modifier = Modifier.size(1.dp).alpha(0f),
                                onPreviewViewCreated = { previewView ->
                                    startCamera(previewView)
                                }
                            )
                        }

                        // 2. VIEW MODE A: Premium Gallery Grid
                        if (selectedImageUri == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF09090B)) // Ultra-dark premium background
                            ) {
                                // Photo Grid
                                if (hasStoragePermission) {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(3),
                                        contentPadding = PaddingValues(top = 110.dp, bottom = 24.dp, start = 12.dp, end = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(images, key = { it }) { uri ->
                                            val interactionSource = remember { MutableInteractionSource() }
                                            val isPressed by interactionSource.collectIsPressedAsState()
                                            val itemScale by animateFloatAsState(
                                                targetValue = if (isPressed) 0.93f else 1f,
                                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                                                label = "press"
                                            )

                                            AsyncImage(
                                                model = uri,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .aspectRatio(1f)
                                                    .scale(itemScale)
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(Color.DarkGray.copy(alpha = 0.3f)) // placeholder while loading
                                                    .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
                                                    .clickable(
                                                        interactionSource = interactionSource,
                                                        indication = null
                                                    ) {
                                                        selectedImageUri = uri
                                                    }
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        "Waiting for Storage Permission...", 
                                        color = Color.White.copy(alpha = 0.5f), 
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }

                                // Floating Glassmorphic Pill Header
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 40.dp)
                                        .clip(RoundedCornerShape(30.dp))
                                        .background(Color(0xFF18181B).copy(alpha = 0.85f))
                                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(30.dp))
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // Status Dot
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when (connectionState) {
                                                        is AirGrabNetworkClient.ConnectionState.Connected -> Color(0xFF10B981) // Emerald 500
                                                        is AirGrabNetworkClient.ConnectionState.Discovering -> Color(0xFFF59E0B) // Amber 500
                                                        else -> Color(0xFFEF4444) // Red 500
                                                    }
                                                )
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = when (connectionState) {
                                                is AirGrabNetworkClient.ConnectionState.Connected -> "Connected to Mac"
                                                is AirGrabNetworkClient.ConnectionState.Discovering -> "Looking for Mac..."
                                                else -> "Disconnected"
                                            },
                                            color = Color(0xFFFAFAFA),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
                                        )
                                        
                                        if (connectionState !is AirGrabNetworkClient.ConnectionState.Connected) {
                                            Spacer(modifier = Modifier.width(16.dp))
                                            Text(
                                                text = "Retry",
                                                color = Color(0xFF3B82F6), // Blue 500
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                modifier = Modifier.clickable {
                                                    networkClient.stopDiscovery()
                                                    networkClient.startDiscovery()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 3. VIEW MODE B: Fullscreen Viewer with Air-Grab Teleport
                        if (selectedImageUri != null) {
                            val scale by animateFloatAsState(
                                targetValue = if (isGrabbed) 0.15f else 1f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                                label = "teleport_warp_scale"
                            )
                            val rotation by animateFloatAsState(
                                targetValue = if (isGrabbed) 360f else 0f,
                                animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
                                label = "teleport_warp_rotation"
                            )
                            val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                            val glowPulse by infiniteTransition.animateFloat(
                                initialValue = 1f,
                                targetValue = 1.3f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(400, easing = LinearEasing),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "glow"
                            )
                            val finalScale = if (isGrabbed) scale * glowPulse else scale

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black) // True pitch black for cinematic view
                            ) {
                                // Fullscreen Image with Warp Animation
                                AsyncImage(
                                    model = selectedImageUri,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .scale(finalScale)
                                        .rotate(rotation)
                                        .shadow(if (isGrabbed) 40.dp else 0.dp, RoundedCornerShape(if (isGrabbed) 50.dp else 0.dp), spotColor = Color.White)
                                )

                                // Minimalist Floating Back Button
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(top = 40.dp, start = 24.dp)
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF18181B).copy(alpha = 0.6f))
                                        .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                                        .clickable { selectedImageUri = null },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("✕", color = Color.White, style = MaterialTheme.typography.titleLarge)
                                }

                                // Connection Dot Status (Top Right)
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 56.dp, end = 32.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (connectionState is AirGrabNetworkClient.ConnectionState.Connected) Color(0xFF10B981) else Color(0xFFEF4444))
                                )

                                // Teleportation Badge
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 60.dp)
                                        .clip(RoundedCornerShape(30.dp))
                                        .background(if (isGrabbed) Color(0xFF10B981).copy(alpha = 0.2f) else Color(0xFF18181B).copy(alpha = 0.8f))
                                        .border(1.dp, if (isGrabbed) Color(0xFF10B981).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.1f), RoundedCornerShape(30.dp))
                                        .padding(horizontal = 24.dp, vertical = 14.dp)
                                ) {
                                    Text(
                                        text = if (isGrabbed) "BEAMING TO MAC..." else "MAKE A FIST TO GRAB",
                                        color = if (isGrabbed) Color(0xFF10B981) else Color(0xFFFAFAFA),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp
                                        )
                                    )
                                }
                            }
                        }

                        // 4. Air-Grab Gesture Detection (Fist Gesture in Fullscreen View)
                        LaunchedEffect(isFist) {
                            if (isFist && selectedImageUri != null && !isGrabbed) {
                                val uri = selectedImageUri!!
                                isGrabbed = true
                                
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                } else {
                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                }

                                Log.i("MainActivity", "Air-Grabbed Fullscreen Image: $uri")
                                networkClient.sendMessage("{\"status\": \"GRAB_HELD\", \"file\": \"photo.jpg\"}")
                                sendGrabbedFile(uri)
                            } else if (!isFist && isGrabbed) {
                                isGrabbed = false
                                networkClient.sendMessage("{\"status\": \"RELEASE_DROP\"}")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun startCamera(previewView: PreviewView) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val imageAnalyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        handTrackingHelper.detectLiveStream(imageProxy, true)
                    }
                }
            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalyzer)
            } catch (exc: Exception) {
                Log.e("MainActivity", "Use case binding failed", exc)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun sendGrabbedFile(uriString: String) {
        Executors.newSingleThreadExecutor().execute {
            try {
                val uri = Uri.parse(uriString)
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri))
                } else {
                    MediaStore.Images.Media.getBitmap(contentResolver, uri)
                }
                
                val stream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 70, stream)
                val byteArray = stream.toByteArray()
                
                networkClient.sendFilePayload("teleported_photo.jpg", byteArray)
            } catch (e: Exception) {
                Log.e("MainActivity", "Failed to compress/send image", e)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        networkClient.stopDiscovery()
    }

    override fun onError(error: String) {
        Log.e("MainActivity", "MediaPipe Error: $error")
    }

    override fun onResults(
        resultBundle: HandLandmarkerResult,
        inferenceTime: Long,
        inputHeight: Int,
        inputWidth: Int,
        indexX: Float,
        indexY: Float,
        handSize: Float,
        isPinching: Boolean,
        isFist: Boolean
    ) {
        this.isPinching = isPinching
        this.isFist = isFist
    }
}

@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    onPreviewViewCreated: (PreviewView) -> Unit
) {
    AndroidView(
        factory = { ctx ->
            PreviewView(ctx).apply {
                this.scaleType = PreviewView.ScaleType.FILL_CENTER
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
                onPreviewViewCreated(this)
            }
        },
        modifier = modifier
    )
}