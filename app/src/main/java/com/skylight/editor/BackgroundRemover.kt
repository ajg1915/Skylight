package com.skylight.editor

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Removes the background with Google's on-device subject segmentation.
 * The model downloads through Google Play services the first time.
 */
object BackgroundRemover {

    sealed interface Result {
        data class Ok(val bitmap: Bitmap) : Result
        data class Failed(val message: String) : Result
    }

    suspend fun cutout(src: Bitmap): Result = suspendCancellableCoroutine { cont ->
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundBitmap()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        segmenter.process(InputImage.fromBitmap(src, 0))
            .addOnSuccessListener { result ->
                val fg = result.foregroundBitmap
                segmenter.close()
                if (cont.isActive) {
                    cont.resume(if (fg != null) Result.Ok(fg) else Result.Failed("Couldn't find a subject in this layer"))
                }
            }
            .addOnFailureListener { e ->
                segmenter.close()
                val msg = e.message.orEmpty()
                val friendly = if (msg.contains("download", ignoreCase = true) || msg.contains("waiting", ignoreCase = true)) {
                    "The cutout tool is still downloading. Try again in a minute."
                } else {
                    "Background removal failed: ${msg.take(80)}"
                }
                if (cont.isActive) cont.resume(Result.Failed(friendly))
            }
    }
}
