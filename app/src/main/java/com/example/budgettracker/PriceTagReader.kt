package com.example.budgettracker

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

internal suspend fun readPriceTag(context: Context, path: String): String = withContext(Dispatchers.IO) {
    val input = InputImage.fromFilePath(context, Uri.fromFile(File(path)))
    suspendCancellableCoroutine { continuation ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            recognizer.process(input).addOnCompleteListener { task ->
                recognizer.close()
                if (task.isSuccessful) continuation.resumeWith(Result.success(task.result.text))
                else continuation.resumeWith(Result.failure(task.exception ?: IllegalStateException("Scan canceled")))
            }
        } catch (exception: Exception) {
            recognizer.close()
            continuation.resumeWith(Result.failure(exception))
        }
    }
}
