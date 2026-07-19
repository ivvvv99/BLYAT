package com.example.model

enum class Role(val displayName: String, val badgeColorHex: String) {
    OWNER("Owner", "#FFD700"),       // Gold
    ADMIN("Admin", "#E91E63"),       // Pink/Red
    MODERATOR("Moderator", "#00E676"), // Neon Green
    MEMBER("Member", "#8E9297")       // Discord Gray
}

enum class MediaType {
    TEXT, IMAGE, VIDEO, VOICE
}

data class User(
    val uid: String = "",
    val username: String = "",
    val displayName: String = "",
    val profilePicture: String = "", // Cloudinary secureUrl
    val role: Role = Role.MEMBER,
    val isMuted: Boolean = false,
    val isBanned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class Message(
    val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderProfilePicture: String = "",
    val senderRole: String = "MEMBER",
    val text: String = "",
    val mediaUrl: String = "",
    val mediaPublicId: String = "",
    val mediaType: MediaType = MediaType.TEXT,
    val voiceDurationSec: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)
