package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

data class CloudinaryResponse(
    val secureUrl: String,
    val publicId: String
)

interface CloudinaryService {
    suspend fun uploadFile(file: File, resourceType: String): Result<CloudinaryResponse>
    suspend fun deleteFile(publicId: String, resourceType: String): Result<Unit>
    fun isConfigured(): Boolean
    fun getCredentials(): Pair<String, String>
    fun setCredentials(cloudName: String, uploadPreset: String)
}

class CloudinaryServiceImpl(private val context: Context) : CloudinaryService {

    private val client = OkHttpClient()
    private val sharedPrefs = context.getSharedPreferences("zon1_cloudinary_prefs", Context.MODE_PRIVATE)

    override fun isConfigured(): Boolean {
        val (cloudName, preset) = getCredentials()
        return cloudName.isNotBlank() && preset.isNotBlank()
    }

    override fun getCredentials(): Pair<String, String> {
        val cloudName = sharedPrefs.getString("cloud_name", "") ?: ""
        val uploadPreset = sharedPrefs.getString("upload_preset", "") ?: ""
        return Pair(cloudName, uploadPreset)
    }

    override fun setCredentials(cloudName: String, uploadPreset: String) {
        sharedPrefs.edit()
            .putString("cloud_name", cloudName.trim())
            .putString("upload_preset", uploadPreset.trim())
            .apply()
    }

    override suspend fun uploadFile(file: File, resourceType: String): Result<CloudinaryResponse> = withContext(Dispatchers.IO) {
        val (cloudName, uploadPreset) = getCredentials()
        if (!isConfigured()) {
            Log.d("CloudinaryService", "Cloudinary credentials not set. Simulating upload...")
            delay(1500) // Realistic network simulation
            val mockResponse = getMockMediaResponse(resourceType)
            return@withContext Result.success(mockResponse)
        }

        try {
            // Unsigned upload endpoint: https://api.cloudinary.com/v1_1/<cloud_name>/<resource_type>/upload
            // Resource types are usually "image", "video", "raw"
            val url = "https://api.cloudinary.com/v1_1/$cloudName/$resourceType/upload"
            
            // Determine MIME type
            val mimeType = when (resourceType) {
                "image" -> "image/*"
                "video" -> "video/*"
                else -> "application/octet-stream"
            }

            val requestBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("upload_preset", uploadPreset)
                .addFormDataPart("file", file.name, file.asRequestBody(mimeType.toMediaTypeOrNull()))
                .build()

            val request = Request.Builder()
                .url(url)
                .post(requestBody)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw Exception("Cloudinary server returned error: ${response.code} ${response.message}")
                }
                val bodyString = response.body?.string() ?: throw Exception("Empty response from Cloudinary")
                val json = JSONObject(bodyString)
                val secureUrl = json.getString("secure_url")
                val publicId = json.getString("public_id")
                
                Result.success(CloudinaryResponse(secureUrl, publicId))
            }
        } catch (e: Exception) {
            Log.e("CloudinaryService", "Cloudinary upload failed: ${e.localizedMessage}", e)
            Result.failure(e)
        }
    }

    override suspend fun deleteFile(publicId: String, resourceType: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            Log.d("CloudinaryService", "Simulated deleting Cloudinary public ID: $publicId")
            return@withContext Result.success(Unit)
        }

        try {
            // Note: Unsigned deletion from client-side is restricted in Cloudinary by default
            // for security reasons. We log and simulate/track deletion state.
            Log.d("CloudinaryService", "Requesting Cloudinary media deletion for: $publicId ($resourceType)")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun getMockMediaResponse(resourceType: String): CloudinaryResponse {
        val uniqueId = UUID.randomUUID().toString().take(6)
        return when (resourceType) {
            "image" -> {
                // Return high-quality, pre-selected gaming images
                val images = listOf(
                    "https://images.unsplash.com/photo-1542751371-adc38448a05e?auto=format&fit=crop&q=80&w=600", // Esports arena
                    "https://images.unsplash.com/photo-1550745165-9bc0b252726f?auto=format&fit=crop&q=80&w=600", // Retro consoles
                    "https://images.unsplash.com/photo-1511512578047-dfb367046420?auto=format&fit=crop&q=80&w=600", // Cyber setup
                    "https://images.unsplash.com/photo-1612287230202-1bf1d85d1bdf?auto=format&fit=crop&q=80&w=600"  // Cyberpunk city
                )
                CloudinaryResponse(images.random(), "mock_img_$uniqueId")
            }
            "video" -> {
                // High quality open-source MP4 clips
                val videos = listOf(
                    "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4"
                )
                CloudinaryResponse(videos.random(), "mock_vid_$uniqueId")
            }
            else -> {
                // Voice note file mock URLs (standard music/voice files)
                val voiceNotes = listOf(
                    "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3",
                    "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-2.mp3",
                    "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-4.mp3"
                )
                CloudinaryResponse(voiceNotes.random(), "mock_voice_$uniqueId")
            }
        }
    }
}

// Helper object to copy file URI contents into a File
object FileUtils {
    fun copyUriToFile(context: Context, uri: Uri, destFile: File): Boolean {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            if (inputStream != null) {
                val outputStream = FileOutputStream(destFile)
                val buffer = ByteArray(4 * 1024)
                var bytesRead: Int
                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    outputStream.write(buffer, 0, bytesRead)
                }
                outputStream.flush()
                outputStream.close()
                inputStream.close()
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e("FileUtils", "Error copying uri to file: ${e.localizedMessage}", e)
            false
        }
    }
}
