package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.CloudinaryService
import com.example.data.FileUtils
import com.example.data.VoiceMessageManager
import com.example.data.Zon1Repository
import com.example.data.ModerationAction
import com.example.model.MediaType
import com.example.model.Message
import com.example.model.Role
import com.example.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class ChatViewModel(
    private val repository: Zon1Repository,
    private val cloudinaryService: CloudinaryService,
    val voiceManager: VoiceMessageManager
) : ViewModel() {

    val currentUser = repository.currentUser
    val allMessages = repository.allMessages
    val allUsers = repository.allUsers
    val isGroupLocked = repository.isGroupLocked

    // Media attachment states
    private val _selectedMediaUri = MutableStateFlow<Uri?>(null)
    val selectedMediaUri: StateFlow<Uri?> = _selectedMediaUri.asStateFlow()

    private val _selectedMediaType = MutableStateFlow<MediaType?>(null)
    val selectedMediaType: StateFlow<MediaType?> = _selectedMediaType.asStateFlow()

    private val _uploading = MutableStateFlow(false)
    val uploading: StateFlow<Boolean> = _uploading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // Configuration preferences
    val cloudinaryCredentials = MutableStateFlow(cloudinaryService.getCredentials())

    fun updateCloudinaryConfig(cloudName: String, preset: String) {
        cloudinaryService.setCredentials(cloudName, preset)
        cloudinaryCredentials.value = Pair(cloudName, preset)
    }

    fun isCloudinaryConfigured(): Boolean {
        return cloudinaryService.isConfigured()
    }

    // --- ATTACHMENTS ---
    fun selectMedia(uri: Uri?, type: MediaType) {
        _selectedMediaUri.value = uri
        _selectedMediaType.value = if (uri != null) type else null
    }

    fun clearMediaSelection() {
        _selectedMediaUri.value = null
        _selectedMediaType.value = null
    }

    // --- PROFILE UPDATE ---
    fun updateProfile(displayName: String, profilePicUri: Uri?, context: Context, onComplete: () -> Unit) {
        viewModelScope.launch {
            _uploading.value = true
            _error.value = null
            var finalPicUrl = currentUser.value?.profilePicture ?: ""

            if (profilePicUri != null) {
                try {
                    val file = File(context.cacheDir, "temp_profile_pic.jpg")
                    if (FileUtils.copyUriToFile(context, profilePicUri, file)) {
                        val uploadResult = cloudinaryService.uploadFile(file, "image")
                        uploadResult.onSuccess {
                            finalPicUrl = it.secureUrl
                        }.onFailure {
                            _error.value = "Failed to upload avatar: ${it.localizedMessage}"
                        }
                    }
                } catch (e: Exception) {
                    _error.value = "Failed to process avatar image: ${e.localizedMessage}"
                }
            }

            repository.updateProfile(displayName, finalPicUrl)
                .onSuccess {
                    _uploading.value = false
                    onComplete()
                }
                .onFailure {
                    _uploading.value = false
                    _error.value = it.localizedMessage ?: "Failed to update profile"
                }
        }
    }

    // --- MESSAGE ACTIONS ---
    fun sendMessage(text: String, context: Context) {
        val uri = _selectedMediaUri.value
        val type = _selectedMediaType.value ?: MediaType.TEXT

        viewModelScope.launch {
            _uploading.value = true
            _error.value = null

            var mediaUrl = ""
            var mediaPublicId = ""

            if (uri != null && type != MediaType.TEXT) {
                val resourceType = if (type == MediaType.VIDEO) "video" else "image"
                val fileSuffix = if (type == MediaType.VIDEO) "mp4" else "jpg"
                val file = File(context.cacheDir, "temp_upload_media.$fileSuffix")
                
                if (FileUtils.copyUriToFile(context, uri, file)) {
                    val uploadResult = cloudinaryService.uploadFile(file, resourceType)
                    uploadResult.onSuccess {
                        mediaUrl = it.secureUrl
                        mediaPublicId = it.publicId
                    }.onFailure {
                        _error.value = "Media upload failed: ${it.localizedMessage}"
                        _uploading.value = false
                        return@launch
                    }
                } else {
                    _error.value = "Failed to prepare file for upload"
                    _uploading.value = false
                    return@launch
                }
            }

            repository.sendMessage(text, mediaUrl, mediaPublicId, type)
                .onSuccess {
                    _uploading.value = false
                    clearMediaSelection()
                }
                .onFailure {
                    _uploading.value = false
                    _error.value = it.localizedMessage ?: "Failed to send message"
                }
        }
    }

    fun deleteMessage(message: Message) {
        viewModelScope.launch {
            _error.value = null
            // Also attempt to delete from Cloudinary if it contains media
            if (message.mediaPublicId.isNotBlank() && message.mediaType != MediaType.TEXT) {
                val resourceType = when (message.mediaType) {
                    MediaType.VIDEO -> "video"
                    MediaType.VOICE -> "raw"
                    else -> "image"
                }
                cloudinaryService.deleteFile(message.mediaPublicId, resourceType)
            }
            repository.deleteMessage(message.id)
                .onFailure {
                    _error.value = it.localizedMessage ?: "Failed to delete message"
                }
        }
    }

    // --- VOICE MESSAGE RECORDING ---
    fun startVoiceRecording() {
        _error.value = null
        val started = voiceManager.startRecording()
        if (!started) {
            _error.value = "Microphone failed to initialize. Ensure RECORD_AUDIO permission is granted."
        }
    }

    fun stopAndSendVoiceMessage(context: Context) {
        viewModelScope.launch {
            _uploading.value = true
            val (file, duration) = voiceManager.stopRecording()
            if (file == null || duration <= 0) {
                _error.value = "Voice message too short or recording failed."
                _uploading.value = false
                return@launch
            }

            // Upload voice message to Cloudinary raw or video
            val uploadResult = cloudinaryService.uploadFile(file, "video") // Cloudinary handles raw/voice best as "video" or "raw"
            uploadResult.onSuccess { response ->
                repository.sendMessage(
                    text = "🎤 Voice Message (${duration}s)",
                    mediaUrl = response.secureUrl,
                    mediaPublicId = response.publicId,
                    mediaType = MediaType.VOICE,
                    voiceDurationSec = duration
                ).onFailure {
                    _error.value = "Failed to send voice message: ${it.localizedMessage}"
                }
            }.onFailure {
                _error.value = "Voice upload failed: ${it.localizedMessage}"
            }
            _uploading.value = false
        }
    }

    fun cancelVoiceRecording() {
        voiceManager.stopRecording() // Discards file
    }

    // --- MODERATION ACTIONS ---
    fun lockGroup(lock: Boolean) {
        viewModelScope.launch {
            _error.value = null
            repository.setGroupLocked(lock)
                .onFailure {
                    _error.value = it.localizedMessage ?: "Lock action failed"
                }
        }
    }

    fun performModeration(userId: String, action: ModerationAction) {
        viewModelScope.launch {
            _error.value = null
            repository.moderateUser(userId, action)
                .onFailure {
                    _error.value = it.localizedMessage ?: "Moderation failed"
                }
        }
    }

    fun hasPermissionToModerate(targetRole: Role? = null): Boolean {
        val userRole = currentUser.value?.role ?: Role.MEMBER
        return repository.hasPermissionToModerate(userRole, targetRole)
    }

    fun clearError() {
        _error.value = null
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.stopPlayback()
    }

    class Factory(
        private val repository: Zon1Repository,
        private val cloudinaryService: CloudinaryService,
        private val voiceManager: VoiceMessageManager
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return ChatViewModel(repository, cloudinaryService, voiceManager) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
