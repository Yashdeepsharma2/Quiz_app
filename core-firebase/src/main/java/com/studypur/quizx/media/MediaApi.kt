package com.studypur.quizx.media

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.google.firebase.functions.FirebaseFunctions
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

object MediaApi {
    const val MAX_BYTES = 5 * 1024 * 1024

    fun readBounded(input: InputStream, limit: Int = MAX_BYTES): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= limit) { "File too large" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    suspend fun upload(context: Context, uri: Uri, kind: String, scope: String) = withContext(Dispatchers.IO) {
        val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { readBounded(it) }
        upload(bytes, kind, scope)
    }

    suspend fun upload(bytes: ByteArray, kind: String, scope: String): String = withContext(Dispatchers.IO) {
        require(bytes.size in 1..MAX_BYTES)
        call("uploadMediaImage", mapOf("kind" to kind, "scope" to scope,
            "image" to Base64.encodeToString(bytes, Base64.NO_WRAP)), "asset")
    }

    suspend fun privateUrl(kind: String, scope: String, id: String) = call("getPrivateImage",
        mapOf("kind" to kind, "scope" to scope, "id" to id), "url")

    private suspend fun call(name: String, payload: Map<String, String>, field: String): String {
        val response = FirebaseFunctions.getInstance().getHttpsCallable(name).call(payload).await()
        return (response.data as? Map<*, *>)?.get(field) as? String ?: error("Invalid media response")
    }
}
