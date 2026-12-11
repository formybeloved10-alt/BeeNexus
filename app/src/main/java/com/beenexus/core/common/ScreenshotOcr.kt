package com.beenexus.core.common

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Офлайн-OCR скриншотов (ML Kit, модель внутри APK). Распознанный текст передаётся
 * в [ScreenshotParser], а найденные числа показываются игроку на подтверждение —
 * автоматически ничего не сохраняется.
 */
class ScreenshotOcr(private val context: Context) {

    suspend fun recognize(uri: Uri): String = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = try {
            InputImage.fromFilePath(context, uri)
        } catch (e: Exception) {
            recognizer.close()
            cont.resumeWithException(e)
            return@suspendCancellableCoroutine
        }
        recognizer.process(image)
            .addOnSuccessListener { result -> if (cont.isActive) cont.resume(result.text) }
            .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
            .addOnCompleteListener { recognizer.close() }
        cont.invokeOnCancellation { recognizer.close() }
    }
}
