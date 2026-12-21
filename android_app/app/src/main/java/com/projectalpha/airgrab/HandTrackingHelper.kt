package com.projectalpha.airgrab

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import kotlin.math.hypot

class HandTrackingHelper(
    val context: Context,
    val handLandmarkerResultListener: LandmarkerListener?
) {
    private var handLandmarker: HandLandmarker? = null
    
    private var fistConsecutiveFrames = 0
    private var openConsecutiveFrames = 0
    private var persistentIsFist = false

    init {
        setupHandLandmarker()
    }

    private fun setupHandLandmarker() {
        val baseOptionsBuilder = BaseOptions.builder().setModelAssetPath("hand_landmarker.task")
        val baseOptions = baseOptionsBuilder.build()

        val optionsBuilder = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setMinHandDetectionConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .setMinHandPresenceConfidence(0.5f)
            .setNumHands(1)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setResultListener(this::returnLivestreamResult)
            .setErrorListener(this::returnLivestreamError)

        try {
            handLandmarker = HandLandmarker.createFromOptions(context, optionsBuilder.build())
        } catch (e: Exception) {
            Log.e("HandTrackingHelper", "Hand Landmarker failed to initialize.", e)
        }
    }

    fun detectLiveStream(
        imageProxy: ImageProxy,
        isFrontCamera: Boolean
    ) {
        // Use the hardware nanosecond timestamp converted to milliseconds to guarantee strict monotonicity
        val frameTime = imageProxy.imageInfo.timestamp / 1_000_000
        val bitmapBuffer = Bitmap.createBitmap(
            imageProxy.width,
            imageProxy.height,
            Bitmap.Config.ARGB_8888
        )
        // Note: For production, efficient YUV to Bitmap conversion is needed.
        // We'll assume CameraX is configured to output RGBA_8888 for simplicity in this MVP.
        imageProxy.use { proxy ->
            bitmapBuffer.copyPixelsFromBuffer(proxy.planes[0].buffer)
        }

        val mpImage = BitmapImageBuilder(bitmapBuffer).build()
        detectAsync(mpImage, frameTime)
    }

    private fun detectAsync(mpImage: MPImage, frameTime: Long) {
        handLandmarker?.detectAsync(mpImage, frameTime)
    }

    private fun returnLivestreamResult(
        result: HandLandmarkerResult,
        input: MPImage
    ) {
        val finishTimeMs = SystemClock.uptimeMillis()
        val inferenceTime = finishTimeMs - result.timestampMs()

        var isPinching = false
        var isFist = persistentIsFist
        var indexX = 0f
        var indexY = 0f
        var handSize = 0f

        if (result.landmarks().isNotEmpty()) {
            val handLandmarks = result.landmarks()[0]
            val wrist = handLandmarks[0]
            val thumbTip = handLandmarks[4]
            val indexTip = handLandmarks[8]
            val middleMcp = handLandmarks[9]
            
            // Cursor position is exclusively the index tip
            indexX = indexTip.x()
            indexY = indexTip.y()

            // Hand Size / Distance Proxy (Wrist to Middle MCP)
            val hsDx = wrist.x() - middleMcp.x()
            val hsDy = wrist.y() - middleMcp.y()
            handSize = hypot(hsDx.toDouble(), hsDy.toDouble()).toFloat()

            // 1. Pinch Detection (Air Tap)
            val pinchDx = thumbTip.x() - indexTip.x()
            val pinchDy = thumbTip.y() - indexTip.y()
            val pinchDistance = hypot(pinchDx.toDouble(), pinchDy.toDouble())
            if (pinchDistance < 0.05) {
                isPinching = true
            }
            
            // 2. Fist Detection (Grab)
            val indexPip = handLandmarks[6]
            val middleTip = handLandmarks[12]
            val middlePip = handLandmarks[10]
            val ringTip = handLandmarks[16]
            val ringPip = handLandmarks[14]
            val pinkyTip = handLandmarks[20]
            val pinkyPip = handLandmarks[18]
            
            fun distToWrist(landmark: com.google.mediapipe.tasks.components.containers.NormalizedLandmark): Double {
                val dx = landmark.x() - wrist.x()
                val dy = landmark.y() - wrist.y()
                return hypot(dx.toDouble(), dy.toDouble())
            }
            
            val isIndexCurled = distToWrist(indexTip) < distToWrist(indexPip)
            val isMiddleCurled = distToWrist(middleTip) < distToWrist(middlePip)
            val isRingCurled = distToWrist(ringTip) < distToWrist(ringPip)
            val isPinkyCurled = distToWrist(pinkyTip) < distToWrist(pinkyPip)
            
            if (isIndexCurled && isMiddleCurled && isRingCurled && isPinkyCurled) {
                fistConsecutiveFrames++
                openConsecutiveFrames = 0
                if (fistConsecutiveFrames >= 2) {
                    persistentIsFist = true
                }
            } else {
                openConsecutiveFrames++
                fistConsecutiveFrames = 0
                if (openConsecutiveFrames >= 5) {
                    persistentIsFist = false
                }
            }
            
            isFist = persistentIsFist
        }

        handLandmarkerResultListener?.onResults(
            result,
            inferenceTime,
            input.height,
            input.width,
            indexX,
            indexY,
            handSize,
            isPinching,
            isFist
        )
    }

    private fun returnLivestreamError(error: RuntimeException) {
        handLandmarkerResultListener?.onError(error.message ?: "An unknown error has occurred")
    }

    interface LandmarkerListener {
        fun onError(error: String)
        fun onResults(
            resultBundle: HandLandmarkerResult,
            inferenceTime: Long,
            inputHeight: Int,
            inputWidth: Int,
            indexX: Float,
            indexY: Float,
            handSize: Float,
            isPinching: Boolean,
            isFist: Boolean
        )
    }
}
