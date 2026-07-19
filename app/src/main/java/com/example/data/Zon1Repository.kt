package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.Message
import com.example.model.MediaType
import com.example.model.Role
import com.example.model.User
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID

enum class ModerationAction {
    MUTE, UNMUTE, KICK, BAN, SET_OWNER, SET_ADMIN, SET_MODERATOR, SET_MEMBER
}

interface Zon1Repository {
    val currentUser: StateFlow<User?>
    val allMessages: StateFlow<List<Message>>
    val allUsers: StateFlow<List<User>>
    val isGroupLocked: StateFlow<Boolean>

    suspend fun login(email: String, username: String): Result<User>
    suspend fun register(email: String, username: String, displayName: String, profilePic: String): Result<User>
    suspend fun logout()
    suspend fun updateProfile(displayName: String, profilePic: String): Result<User>
    suspend fun sendMessage(text: String, mediaUrl: String = "", mediaPublicId: String = "", mediaType: MediaType = MediaType.TEXT, voiceDurationSec: Int = 0): Result<Unit>
    suspend fun deleteMessage(messageId: String): Result<Unit>
    suspend fun setGroupLocked(locked: Boolean): Result<Unit>
    suspend fun moderateUser(userId: String, action: ModerationAction): Result<Unit>
    fun hasPermissionToModerate(userRole: Role, targetRole: Role? = null): Boolean
}

class Zon1RepositoryImpl(
    private val context: Context,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) : Zon1Repository {

    private val _currentUser = MutableStateFlow<User?>(null)
    override val currentUser: StateFlow<User?> = _currentUser

    private val _allMessages = MutableStateFlow<List<Message>>(emptyList())
    override val allMessages: StateFlow<List<Message>> = _allMessages

    private val _allUsers = MutableStateFlow<List<User>>(emptyList())
    override val allUsers: StateFlow<List<User>> = _allUsers

    private val _isGroupLocked = MutableStateFlow(false)
    override val isGroupLocked: StateFlow<Boolean> = _isGroupLocked

    // Firebase state flags
    private var isFirebaseEnabled = false
    private var auth: FirebaseAuth? = null
    private var firestore: FirebaseFirestore? = null

    init {
        detectAndInitializeFirebase()
        if (!isFirebaseEnabled) {
            setupMockData()
        }
    }

    private fun detectAndInitializeFirebase() {
        try {
            // Check if Firebase is initialized. In AI Studio, googleServices WARN prevents build errors
            // but Firebase.initializeApp might fail or not be called if google-services.json is missing or invalid.
            val app = if (FirebaseApp.getApps(context).isNotEmpty()) {
                FirebaseApp.getInstance()
            } else {
                FirebaseApp.initializeApp(context)
            }
            if (app != null) {
                auth = FirebaseAuth.getInstance()
                firestore = FirebaseFirestore.getInstance()
                isFirebaseEnabled = true
                Log.d("Zon1Repository", "Firebase successfully initialized and enabled.")
                observeFirebaseRealtime()
            }
        } catch (e: Exception) {
            isFirebaseEnabled = false
            Log.w("Zon1Repository", "Firebase initialization bypassed (falling back to Local Sandbox Engine): ${e.localizedMessage}")
        }
    }

    // --- FIREBASE IMPLEMENTATIONS ---
    private fun observeFirebaseRealtime() {
        val fs = firestore ?: return
        
        // Listen to Messages in Realtime
        fs.collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("Zon1Repository", "Messages snapshot error", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val messagesList = snapshot.documents.mapNotNull { doc ->
                        try {
                            val id = doc.id
                            val senderId = doc.getString("senderId") ?: ""
                            val senderName = doc.getString("senderName") ?: ""
                            val senderProfilePicture = doc.getString("senderProfilePicture") ?: ""
                            val senderRole = doc.getString("senderRole") ?: "MEMBER"
                            val text = doc.getString("text") ?: ""
                            val mediaUrl = doc.getString("mediaUrl") ?: ""
                            val mediaPublicId = doc.getString("mediaPublicId") ?: ""
                            val mediaTypeStr = doc.getString("mediaType") ?: "TEXT"
                            val mediaType = try { MediaType.valueOf(mediaTypeStr) } catch (e: Exception) { MediaType.TEXT }
                            val voiceDurationSec = doc.getLong("voiceDurationSec")?.toInt() ?: 0
                            val timestamp = doc.getLong("timestamp") ?: System.currentTimeMillis()
                            
                            Message(id, senderId, senderName, senderProfilePicture, senderRole, text, mediaUrl, mediaPublicId, mediaType, voiceDurationSec, timestamp)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    _allMessages.value = messagesList
                }
            }

        // Listen to Users in Realtime
        fs.collection("users")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("Zon1Repository", "Users snapshot error", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val usersList = snapshot.documents.mapNotNull { doc ->
                        try {
                            val uid = doc.id
                            val username = doc.getString("username") ?: ""
                            val displayName = doc.getString("displayName") ?: ""
                            val profilePicture = doc.getString("profilePicture") ?: ""
                            val roleStr = doc.getString("role") ?: "MEMBER"
                            val role = try { Role.valueOf(roleStr) } catch (e: Exception) { Role.MEMBER }
                            val isMuted = doc.getBoolean("isMuted") ?: false
                            val isBanned = doc.getBoolean("isBanned") ?: false
                            val createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                            
                            User(uid, username, displayName, profilePicture, role, isMuted, isBanned, createdAt)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    _allUsers.value = usersList
                    
                    // Update current user state if updated in Firestore
                    val currentUid = auth?.currentUser?.uid
                    if (currentUid != null) {
                        usersList.find { it.uid == currentUid }?.let { updatedSelf ->
                            _currentUser.value = updatedSelf
                        }
                    }
                }
            }

        // Listen to Group Metadata (Locked Status)
        fs.collection("metadata").document("group_config")
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null && snapshot.exists()) {
                    _isGroupLocked.value = snapshot.getBoolean("isLocked") ?: false
                }
            }
    }

    override suspend fun login(email: String, username: String): Result<User> {
        if (!isFirebaseEnabled) {
            // Find existing mock user or login
            val existing = _allUsers.value.find { it.username.lowercase() == username.lowercase() }
            return if (existing != null) {
                if (existing.isBanned) {
                    Result.failure(Exception("You have been banned from this chat app."))
                } else {
                    _currentUser.value = existing
                    Result.success(existing)
                }
            } else {
                // Auto register in sandbox mode
                register(email, username, username, "")
            }
        }

        return try {
            val fAuth = auth ?: throw Exception("Auth not initialized")
            val sanitizedEmail = email.ifBlank { "${username.lowercase()}@zon1.com" }
            
            // Try signing in
            val authResult = try {
                fAuth.signInWithEmailAndPassword(sanitizedEmail, "zon1pass").await()
            } catch (e: Exception) {
                // If fails because user doesn't exist, register them
                fAuth.createUserWithEmailAndPassword(sanitizedEmail, "zon1pass").await()
            }
            
            val firebaseUser = authResult.user ?: throw Exception("Firebase user login failed")
            
            // Check if user document exists in Firestore, if not create it
            val docRef = firestore!!.collection("users").document(firebaseUser.uid)
            val doc = docRef.get().await()
            val user = if (doc.exists()) {
                val roleStr = doc.getString("role") ?: "MEMBER"
                val role = try { Role.valueOf(roleStr) } catch (e: Exception) { Role.MEMBER }
                
                User(
                    uid = firebaseUser.uid,
                    username = doc.getString("username") ?: username,
                    displayName = doc.getString("displayName") ?: username,
                    profilePicture = doc.getString("profilePicture") ?: "",
                    role = role,
                    isMuted = doc.getBoolean("isMuted") ?: false,
                    isBanned = doc.getBoolean("isBanned") ?: false,
                    createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                )
            } else {
                // Create user
                val isFirstUser = firestore!!.collection("users").get().await().isEmpty
                val assignedRole = if (isFirstUser) Role.OWNER else Role.MEMBER
                val newUser = User(
                    uid = firebaseUser.uid,
                    username = username,
                    displayName = username,
                    profilePicture = "",
                    role = assignedRole,
                    createdAt = System.currentTimeMillis()
                )
                docRef.set(newUser).await()
                newUser
            }
            
            if (user.isBanned) {
                fAuth.signOut()
                throw Exception("You have been banned from Zon1.")
            }
            
            _currentUser.value = user
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun register(email: String, username: String, displayName: String, profilePic: String): Result<User> {
        if (!isFirebaseEnabled) {
            val isDuplicate = _allUsers.value.any { it.username.lowercase() == username.lowercase() }
            if (isDuplicate) {
                return Result.failure(Exception("Username already taken in local sandbox."))
            }
            val isFirstUser = _allUsers.value.isEmpty()
            val assignedRole = if (isFirstUser) Role.OWNER else Role.MEMBER
            val newUser = User(
                uid = UUID.randomUUID().toString(),
                username = username,
                displayName = displayName.ifBlank { username },
                profilePicture = profilePic,
                role = assignedRole,
                createdAt = System.currentTimeMillis()
            )
            val updatedList = _allUsers.value.toMutableList().apply { add(newUser) }
            _allUsers.value = updatedList
            _currentUser.value = newUser
            return Result.success(newUser)
        }

        return try {
            val fAuth = auth ?: throw Exception("Auth not initialized")
            val sanitizedEmail = email.ifBlank { "${username.lowercase()}@zon1.com" }
            val authResult = fAuth.createUserWithEmailAndPassword(sanitizedEmail, "zon1pass").await()
            val firebaseUser = authResult.user ?: throw Exception("Registration failed")
            
            // Check if first user
            val usersSnap = firestore!!.collection("users").limit(1).get().await()
            val assignedRole = if (usersSnap.isEmpty) Role.OWNER else Role.MEMBER
            
            val newUser = User(
                uid = firebaseUser.uid,
                username = username,
                displayName = displayName.ifBlank { username },
                profilePicture = profilePic,
                role = assignedRole,
                createdAt = System.currentTimeMillis()
            )
            
            firestore!!.collection("users").document(firebaseUser.uid).set(newUser).await()
            _currentUser.value = newUser
            Result.success(newUser)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun logout() {
        if (isFirebaseEnabled) {
            auth?.signOut()
        }
        _currentUser.value = null
    }

    override suspend fun updateProfile(displayName: String, profilePic: String): Result<User> {
        val current = _currentUser.value ?: return Result.failure(Exception("Not logged in"))
        val updated = current.copy(
            displayName = displayName.ifBlank { current.displayName },
            profilePicture = profilePic.ifBlank { current.profilePicture }
        )
        
        if (!isFirebaseEnabled) {
            // Update all local states
            _currentUser.value = updated
            _allUsers.value = _allUsers.value.map { if (it.uid == current.uid) updated else it }
            // Update sender info in all historical messages
            _allMessages.value = _allMessages.value.map { msg ->
                if (msg.senderId == current.uid) {
                    msg.copy(
                        senderName = updated.displayName,
                        senderProfilePicture = updated.profilePicture
                    )
                } else msg
            }
            return Result.success(updated)
        }

        return try {
            firestore!!.collection("users").document(current.uid).update(
                "displayName", updated.displayName,
                "profilePicture", updated.profilePicture
            ).await()
            
            _currentUser.value = updated
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun sendMessage(
        text: String,
        mediaUrl: String,
        mediaPublicId: String,
        mediaType: MediaType,
        voiceDurationSec: Int
    ): Result<Unit> {
        val user = _currentUser.value ?: return Result.failure(Exception("Not logged in"))
        if (user.isMuted) {
            return Result.failure(Exception("You are muted and cannot send messages."))
        }
        if (_isGroupLocked.value && user.role == Role.MEMBER) {
            return Result.failure(Exception("Group is locked by moderation. Members cannot message."))
        }

        val newMessage = Message(
            id = UUID.randomUUID().toString(),
            senderId = user.uid,
            senderName = user.displayName,
            senderProfilePicture = user.profilePicture,
            senderRole = user.role.name,
            text = text,
            mediaUrl = mediaUrl,
            mediaPublicId = mediaPublicId,
            mediaType = mediaType,
            voiceDurationSec = voiceDurationSec,
            timestamp = System.currentTimeMillis()
        )

        if (!isFirebaseEnabled) {
            _allMessages.value = _allMessages.value + newMessage
            return Result.success(Unit)
        }

        return try {
            firestore!!.collection("messages").document(newMessage.id).set(newMessage).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteMessage(messageId: String): Result<Unit> {
        if (!isFirebaseEnabled) {
            _allMessages.value = _allMessages.value.filter { it.id != messageId }
            return Result.success(Unit)
        }

        return try {
            firestore!!.collection("messages").document(messageId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun setGroupLocked(locked: Boolean): Result<Unit> {
        val user = _currentUser.value ?: return Result.failure(Exception("Not logged in"))
        if (!hasPermissionToModerate(user.role)) {
            return Result.failure(Exception("Unauthorized: Role ${user.role} cannot lock the group."))
        }

        if (!isFirebaseEnabled) {
            _isGroupLocked.value = locked
            return Result.success(Unit)
        }

        return try {
            firestore!!.collection("metadata").document("group_config").set(mapOf("isLocked" to locked)).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun moderateUser(userId: String, action: ModerationAction): Result<Unit> {
        val admin = _currentUser.value ?: return Result.failure(Exception("Not logged in"))
        val targetUser = _allUsers.value.find { it.uid == userId } 
            ?: return Result.failure(Exception("Target user not found"))

        if (!hasPermissionToModerate(admin.role, targetUser.role)) {
            return Result.failure(Exception("Unauthorized: Cannot moderate user with role ${targetUser.role}."))
        }

        if (!isFirebaseEnabled) {
            // Apply mock modification
            val updatedUsers = _allUsers.value.map { user ->
                if (user.uid == userId) {
                    when (action) {
                        ModerationAction.MUTE -> user.copy(isMuted = true)
                        ModerationAction.UNMUTE -> user.copy(isMuted = false)
                        ModerationAction.KICK -> user.copy(isBanned = false) // Simulated kick removes from current session if we wanted, let's keep in list
                        ModerationAction.BAN -> user.copy(isBanned = true)
                        ModerationAction.SET_OWNER -> user.copy(role = Role.OWNER)
                        ModerationAction.SET_ADMIN -> user.copy(role = Role.ADMIN)
                        ModerationAction.SET_MODERATOR -> user.copy(role = Role.MODERATOR)
                        ModerationAction.SET_MEMBER -> user.copy(role = Role.MEMBER)
                    }
                } else user
            }
            _allUsers.value = updatedUsers
            
            // If kicked/banned and user matches target, log them out
            if ((action == ModerationAction.BAN || action == ModerationAction.KICK) && _currentUser.value?.uid == userId) {
                logout()
            }
            return Result.success(Unit)
        }

        return try {
            val userRef = firestore!!.collection("users").document(userId)
            when (action) {
                ModerationAction.MUTE -> userRef.update("isMuted", true).await()
                ModerationAction.UNMUTE -> userRef.update("isMuted", false).await()
                ModerationAction.BAN -> userRef.update("isBanned", true).await()
                ModerationAction.KICK -> {
                    // Kick is simulated by resetting some fields or letting admin know. We can ban temporarily, 
                    // or delete message histories. Let's delete message history as simulation:
                    val batch = firestore!!.batch()
                    val userMessages = firestore!!.collection("messages")
                        .whereEqualTo("senderId", userId).get().await()
                    userMessages.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                }
                ModerationAction.SET_OWNER -> userRef.update("role", Role.OWNER.name).await()
                ModerationAction.SET_ADMIN -> userRef.update("role", Role.ADMIN.name).await()
                ModerationAction.SET_MODERATOR -> userRef.update("role", Role.MODERATOR.name).await()
                ModerationAction.SET_MEMBER -> userRef.update("role", Role.MEMBER.name).await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun hasPermissionToModerate(userRole: Role, targetRole: Role?): Boolean {
        // Hierarchy: Owner > Admin > Moderator > Member
        if (userRole == Role.MEMBER) return false
        if (targetRole == null) {
            // General actions like Locking Group
            return userRole == Role.OWNER || userRole == Role.ADMIN || userRole == Role.MODERATOR
        }
        
        // Target specific moderation
        return when (userRole) {
            Role.OWNER -> targetRole != Role.OWNER
            Role.ADMIN -> targetRole == Role.MODERATOR || targetRole == Role.MEMBER
            Role.MODERATOR -> targetRole == Role.MEMBER
            Role.MEMBER -> false
        }
    }

    private fun setupMockData() {
        // Prepopulate users and messages so the app has beautiful gaming chats on launch
        val systemUser = User(
            uid = "sys-01",
            username = "ajmi_master",
            displayName = "Ajmi Master 👑",
            profilePicture = "https://images.unsplash.com/photo-1566492031773-4f4e44671857?auto=format&fit=crop&q=80&w=200",
            role = Role.OWNER,
            createdAt = System.currentTimeMillis() - 100000
        )
        val adminUser = User(
            uid = "sys-02",
            username = "gamerslayer",
            displayName = "Gamer Slayer ⚡",
            profilePicture = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?auto=format&fit=crop&q=80&w=200",
            role = Role.ADMIN,
            createdAt = System.currentTimeMillis() - 90000
        )
        val modUser = User(
            uid = "sys-03",
            username = "neon_moderator",
            displayName = "Neon Mod 🤖",
            profilePicture = "https://images.unsplash.com/photo-1570295999919-56ceb5ecca61?auto=format&fit=crop&q=80&w=200",
            role = Role.MODERATOR,
            createdAt = System.currentTimeMillis() - 80000
        )
        val memberUser = User(
            uid = "sys-04",
            username = "pixel_warrior",
            displayName = "Pixel Warrior 🎮",
            profilePicture = "https://images.unsplash.com/photo-1527980965255-d3b416303d12?auto=format&fit=crop&q=80&w=200",
            role = Role.MEMBER,
            createdAt = System.currentTimeMillis() - 70000
        )

        _allUsers.value = listOf(systemUser, adminUser, modUser, memberUser)

        _allMessages.value = listOf(
            Message(
                id = "m1",
                senderId = systemUser.uid,
                senderName = systemUser.displayName,
                senderProfilePicture = systemUser.profilePicture,
                senderRole = Role.OWNER.name,
                text = "سلاك اجمي! Welcome to Zon1, the ultimate gaming chat experience. 🎮🔥",
                timestamp = System.currentTimeMillis() - 3600000
            ),
            Message(
                id = "m2",
                senderId = adminUser.uid,
                senderName = adminUser.displayName,
                senderProfilePicture = adminUser.profilePicture,
                senderRole = Role.ADMIN.name,
                text = "Zon1 is locked and loaded! Voice notes, media previews, real-time channels... it's all here.",
                timestamp = System.currentTimeMillis() - 3000000
            ),
            Message(
                id = "m3",
                senderId = memberUser.uid,
                senderName = memberUser.displayName,
                senderProfilePicture = memberUser.profilePicture,
                senderRole = Role.MEMBER.name,
                text = "Wow! The dark gaming interface is pristine. The green neon highlight fits perfectly. 🟩🤘",
                timestamp = System.currentTimeMillis() - 2400000
            ),
            Message(
                id = "m4",
                senderId = modUser.uid,
                senderName = modUser.displayName,
                senderProfilePicture = modUser.profilePicture,
                senderRole = Role.MODERATOR.name,
                text = "Keep it clean, team. All rules are fully active. No spamming!",
                timestamp = System.currentTimeMillis() - 1800000
            )
        )
    }
}
