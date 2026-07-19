package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ModerationAction
import com.example.model.MediaType
import com.example.model.Message
import com.example.model.Role
import com.example.model.User
import com.example.ui.theme.*
import com.example.ui.viewmodel.ChatViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onNavigateToProfile: () -> Unit,
    onPreviewMedia: (url: String, isVideo: Boolean, senderName: String, senderAvatar: String, messageId: String, senderId: String) -> Unit,
    onLoggedOut: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val currentUser by viewModel.currentUser.collectAsState()
    val allMessages by viewModel.allMessages.collectAsState()
    val allUsers by viewModel.allUsers.collectAsState()
    val isGroupLocked by viewModel.isGroupLocked.collectAsState()

    val uploading by viewModel.uploading.collectAsState()
    val selectedMediaUri by viewModel.selectedMediaUri.collectAsState()
    val selectedMediaType by viewModel.selectedMediaType.collectAsState()
    val error by viewModel.error.collectAsState()

    var inputMessageText by remember { mutableStateOf("") }
    val messagesListState = rememberLazyListState()

    // Recording States
    val isRecording by viewModel.voiceManager.isRecording.collectAsState()
    val recordingDurationSec by viewModel.voiceManager.recordingDurationSec.collectAsState()

    // Audio Playback states
    val playingUrl by viewModel.voiceManager.playingUrl.collectAsState()
    val isPlaying by viewModel.voiceManager.isPlaying.collectAsState()
    val playPositionMs by viewModel.voiceManager.currentPositionMs.collectAsState()
    val playDurationMs by viewModel.voiceManager.currentDurationMs.collectAsState()

    // Moderation Target selection State
    var modTargetUser by remember { mutableStateOf<User?>(null) }
    var showModDialog by remember { mutableStateOf(false) }

    // Dropdown / Action sheets
    var showAttachmentMenu by remember { mutableStateOf(false) }

    // Media picking launchers
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.selectMedia(uri, MediaType.IMAGE)
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.selectMedia(uri, MediaType.VIDEO)
        }
    }

    // Mic record permission launcher
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasMicPermission = isGranted
        if (isGranted) {
            viewModel.startVoiceRecording()
        } else {
            Toast.makeText(context, "Microphone access denied. Cannot record voice notes.", Toast.LENGTH_SHORT).show()
        }
    }

    // Auto-scroll to bottom on new message
    LaunchedEffect(allMessages.size) {
        if (allMessages.isNotEmpty()) {
            messagesListState.animateScrollToItem(allMessages.size - 1)
        }
    }

    // Display error Toast if it pops up
    LaunchedEffect(error) {
        error?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = GamingSurface,
                modifier = Modifier.width(310.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    // Drawer Header
                    Text(
                        text = "Zon1 Servers",
                        color = GamingPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GamingSurfaceVariant, RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(GamingPrimary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Tag, contentDescription = null, tint = Color.Black)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("global-lobby", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("سلاك اجمي", color = TextSecondary, fontSize = 11.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Group Admin Actions (Lock channel etc)
                    if (viewModel.hasPermissionToModerate()) {
                        Text(
                            text = "MODERATION TOOLS",
                            color = GamingPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GamingSurfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                if (isGroupLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = null,
                                tint = if (isGroupLocked) Color.Red else GamingPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Lock Global Lobby",
                                color = TextPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1.0f)
                            )
                            Switch(
                                checked = isGroupLocked,
                                onCheckedChange = { viewModel.lockGroup(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Red,
                                    checkedTrackColor = Color.Red.copy(alpha = 0.3f)
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // Online Users List Title
                    Text(
                        text = "ONLINE MEMBERS (${allUsers.size})",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    // Members List
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1.0f)
                    ) {
                        items(allUsers) { user ->
                            val userRoleBadgeColor = Color(android.graphics.Color.parseColor(user.role.badgeColorHex))
                            
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        // Trigger moderation on long-press or click
                                        if (viewModel.hasPermissionToModerate(user.role) && user.uid != currentUser?.uid) {
                                            modTargetUser = user
                                            showModDialog = true
                                        }
                                    }
                                    .padding(8.dp)
                            ) {
                                Box(contentAlignment = Alignment.BottomEnd) {
                                    AsyncImage(
                                        model = user.profilePicture.ifBlank { "https://images.unsplash.com/photo-1534528741775-53994a69daeb?auto=format&fit=crop&q=80&w=100" },
                                        contentDescription = user.displayName,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(GamingSurfaceVariant),
                                        contentScale = ContentScale.Crop
                                    )
                                    // Status dot
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(if (user.isMuted) GamingWarning else GamingOnline)
                                            .border(1.5.dp, GamingSurface, CircleShape)
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1.0f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = user.displayName,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        
                                        Spacer(modifier = Modifier.width(6.dp))

                                        // Role Badge
                                        Box(
                                            modifier = Modifier
                                                .background(userRoleBadgeColor.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                                                .border(0.5.dp, userRoleBadgeColor, RoundedCornerShape(4.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = user.role.displayName.uppercase(),
                                                color = userRoleBadgeColor,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    
                                    if (user.isMuted) {
                                        Text("MUTED", color = GamingWarning, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Zon1", color = GamingPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                                if (isGroupLocked) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(Icons.Default.Lock, contentDescription = "Locked", tint = Color.Red, modifier = Modifier.size(14.dp))
                                }
                            }
                            Text(stringResource(id = R.string.subtitle), color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { coroutineScope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu", tint = TextPrimary)
                        }
                    },
                    actions = {
                        IconButton(onClick = onNavigateToProfile) {
                            AsyncImage(
                                model = currentUser?.profilePicture?.ifBlank { "https://images.unsplash.com/photo-1534528741775-53994a69daeb?auto=format&fit=crop&q=80&w=150" },
                                contentDescription = "Profile Settings",
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(GamingSurfaceVariant)
                                    .border(1.5.dp, GamingPrimary, CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = GamingSurface)
                )
            },
            containerColor = GamingBackground
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                HorizontalDivider(color = GamingTertiary, thickness = 1.dp)

                // Online status banner representing server metadata
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(GamingPrimary)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "GLOBAL LOBBY • ${allUsers.size} ONLINE",
                        color = GamingPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                }

                HorizontalDivider(color = GamingTertiary.copy(alpha = 0.5f), thickness = 1.dp)

                // Chat Messages Feed List
                LazyColumn(
                    state = messagesListState,
                    modifier = Modifier
                        .weight(1.0f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp)
                ) {
                    items(allMessages) { message ->
                        val senderRole = try { Role.valueOf(message.senderRole) } catch(e: Exception) { Role.MEMBER }
                        val roleBadgeColor = Color(android.graphics.Color.parseColor(senderRole.badgeColorHex))
                        
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        // Clicking on message can open fullscreen image/video preview if contains media
                                        if (message.mediaType == MediaType.IMAGE || message.mediaType == MediaType.VIDEO) {
                                            onPreviewMedia(
                                                message.mediaUrl,
                                                message.mediaType == MediaType.VIDEO,
                                                message.senderName,
                                                message.senderProfilePicture,
                                                message.id,
                                                message.senderId
                                            )
                                        }
                                    },
                                    onLongClick = {
                                        // Show options for deletion if sender or has moderation privileges
                                        if (message.senderId == currentUser?.uid || viewModel.hasPermissionToModerate()) {
                                            viewModel.deleteMessage(message)
                                            Toast.makeText(context, "Message deleted", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                ),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Circular User Avatar with Geometric Balance border
                            AsyncImage(
                                model = message.senderProfilePicture.ifBlank { "https://images.unsplash.com/photo-1534528741775-53994a69daeb?auto=format&fit=crop&q=80&w=150" },
                                contentDescription = "Sender Avatar",
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(GamingSurfaceVariant)
                                    .border(1.dp, GamingTertiary, CircleShape),
                                contentScale = ContentScale.Crop
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1.0f)) {
                                // Sender Name and Badge + Time Header
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = message.senderName,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )

                                    Spacer(modifier = Modifier.width(6.dp))

                                    // Role Badge
                                    Box(
                                        modifier = Modifier
                                            .background(roleBadgeColor.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                                            .border(0.5.dp, roleBadgeColor, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = senderRole.displayName.uppercase(),
                                            color = roleBadgeColor,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    // Time
                                    Text(
                                        text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(message.timestamp)),
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                 // Message Content Body based on type
                                when (message.mediaType) {
                                    MediaType.TEXT -> {
                                        Box(
                                            modifier = Modifier
                                                .background(GamingSurfaceVariant, RoundedCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
                                                .border(1.dp, GamingTertiary, RoundedCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = message.text,
                                                color = TextPrimary,
                                                fontSize = 14.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }
                                    MediaType.IMAGE -> {
                                        Column(
                                            modifier = Modifier
                                                .background(GamingSurfaceVariant, RoundedCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
                                                .border(1.dp, GamingTertiary, RoundedCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
                                                .padding(10.dp)
                                        ) {
                                            if (message.text.isNotBlank()) {
                                                Text(text = message.text, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.85f)
                                                    .aspectRatio(1.5f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(GamingBackground)
                                            ) {
                                                AsyncImage(
                                                    model = message.mediaUrl,
                                                    contentDescription = "Image attachment",
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            }
                                        }
                                    }
                                    MediaType.VIDEO -> {
                                        Column(
                                            modifier = Modifier
                                                .background(GamingSurfaceVariant, RoundedCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
                                                .border(1.dp, GamingTertiary, RoundedCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
                                                .padding(10.dp)
                                        ) {
                                            if (message.text.isNotBlank()) {
                                                Text(text = message.text, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.85f)
                                                    .aspectRatio(1.5f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(GamingBackground),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AsyncImage(
                                                    model = message.mediaUrl,
                                                    contentDescription = "Video preview",
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.6f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play Video", tint = GamingPrimary, modifier = Modifier.size(28.dp))
                                                }
                                            }
                                        }
                                    }
                                    MediaType.VOICE -> {
                                        val isCurrentVoicePlaying = playingUrl == message.mediaUrl
                                        
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth(0.9f)
                                                .background(GamingSurfaceVariant, RoundedCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
                                                .border(1.dp, GamingTertiary, RoundedCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            // Play / Pause Button
                                            IconButton(
                                                onClick = { viewModel.voiceManager.playUrl(message.mediaUrl) },
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(GamingPrimary)
                                            ) {
                                                Icon(
                                                    imageVector = if (isCurrentVoicePlaying && isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                    contentDescription = "Play",
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            // Slider / SeekBar progress
                                            Column(modifier = Modifier.weight(1.0f)) {
                                                val progress = if (isCurrentVoicePlaying && playDurationMs > 0) {
                                                    playPositionMs.toFloat() / playDurationMs.toFloat()
                                                } else 0.0f

                                                Slider(
                                                    value = progress,
                                                    onValueChange = { value ->
                                                        if (isCurrentVoicePlaying) {
                                                            viewModel.voiceManager.seekTo((value * playDurationMs).toInt())
                                                        }
                                                    },
                                                    colors = SliderDefaults.colors(
                                                        thumbColor = GamingPrimary,
                                                        activeTrackColor = GamingPrimary,
                                                        inactiveTrackColor = GamingSecondary.copy(alpha = 0.3f)
                                                    ),
                                                    modifier = Modifier.height(20.dp)
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    val timeStr = if (isCurrentVoicePlaying) {
                                                        val currentSec = playPositionMs / 1000
                                                        val durationSec = playDurationMs / 1000
                                                        String.format("%d:%02d / %d:%02d", currentSec / 60, currentSec % 60, durationSec / 60, durationSec % 60)
                                                    } else {
                                                        String.format("0:00 / 0:%02d", message.voiceDurationSec)
                                                    }
                                                    Text(text = timeStr, color = TextSecondary, fontSize = 10.sp)
                                                    Text(text = "Voice message", color = GamingPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Media Attachment Preview (if selected but not sent yet)
                AnimatedVisibility(visible = selectedMediaUri != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GamingSurface)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(GamingSurfaceVariant)
                        ) {
                            if (selectedMediaType == MediaType.VIDEO) {
                                Icon(Icons.Default.Movie, contentDescription = null, tint = GamingPrimary, modifier = Modifier.align(Alignment.Center))
                            } else {
                                AsyncImage(
                                    model = selectedMediaUri,
                                    contentDescription = "Selected media",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1.0f)) {
                            Text(
                                text = if (selectedMediaType == MediaType.VIDEO) "Video Selected" else "Photo Selected",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text("Ready to upload and send", color = TextSecondary, fontSize = 11.sp)
                        }

                        IconButton(onClick = { viewModel.clearMediaSelection() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear selection", tint = Color.Red)
                        }
                    }
                }

                // Input Action Bar Area
                Surface(
                    color = GamingSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, GamingTertiary, RoundedCornerShape(0.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        if (isGroupLocked && currentUser?.role == Role.MEMBER) {
                            // Locked out notification
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.Red.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                                    .border(1.dp, Color.Red, RoundedCornerShape(14.dp))
                                    .padding(14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "THE LOBBY HAS BEEN LOCKED BY MODERATORS",
                                    color = Color.Red,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        } else if (isRecording) {
                            // Voice Recording Control Overlay
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(GamingSurfaceVariant, RoundedCornerShape(14.dp))
                                    .border(1.dp, Color.Red.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Pulsing red dot animation
                                val infiniteTransition = rememberInfiniteTransition()
                                val scale by infiniteTransition.animateFloat(
                                    initialValue = 0.8f,
                                    targetValue = 1.2f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(800, easing = LinearEasing),
                                        repeatMode = RepeatMode.Reverse
                                    )
                                )

                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .scale(scale)
                                        .clip(CircleShape)
                                        .background(Color.Red)
                                )

                                Spacer(modifier = Modifier.width(12.dp))

                                Text(
                                    text = String.format("Recording Voice: %02d:%02d", recordingDurationSec / 60, recordingDurationSec % 60),
                                    color = Color.Red,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1.0f)
                                )

                                // Cancel Button
                                TextButton(
                                    onClick = { viewModel.cancelVoiceRecording() }
                                ) {
                                    Text("CANCEL", color = TextSecondary, fontWeight = FontWeight.Bold)
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Stop & Send Button
                                IconButton(
                                    onClick = { viewModel.stopAndSendVoiceMessage(context) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(GamingPrimary)
                                ) {
                                    Icon(Icons.Default.Send, contentDescription = "Send", tint = Color.Black)
                                }
                            }
                        } else {
                            // Standard Text Input and Media buttons
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                // Attach Action button
                                Box {
                                    IconButton(
                                        onClick = { showAttachmentMenu = !showAttachmentMenu },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(GamingSurfaceVariant)
                                            .border(1.dp, GamingTertiary, RoundedCornerShape(14.dp))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = "Attach Media",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = showAttachmentMenu,
                                        onDismissRequest = { showAttachmentMenu = false },
                                        modifier = Modifier.background(GamingSurfaceVariant).border(1.dp, GamingTertiary)
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Pick Image", color = TextPrimary) },
                                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, tint = GamingPrimary) },
                                            onClick = {
                                                showAttachmentMenu = false
                                                imagePickerLauncher.launch("image/*")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Pick Video", color = TextPrimary) },
                                            leadingIcon = { Icon(Icons.Default.Movie, contentDescription = null, tint = GamingPrimary) },
                                            onClick = {
                                                showAttachmentMenu = false
                                                videoPickerLauncher.launch("video/*")
                                            }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                // Text Entry Bar
                                OutlinedTextField(
                                    value = inputMessageText,
                                    onValueChange = { inputMessageText = it },
                                    placeholder = { Text("Message #global-lobby...", color = TextSecondary, fontSize = 14.sp) },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = GamingPrimary,
                                        unfocusedBorderColor = GamingTertiary,
                                        focusedContainerColor = GamingSurfaceVariant,
                                        unfocusedContainerColor = GamingSurfaceVariant,
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1.0f)
                                        .heightIn(min = 48.dp, max = 120.dp),
                                    singleLine = false,
                                    maxLines = 4
                                )

                                Spacer(modifier = Modifier.width(12.dp))

                                if (inputMessageText.isBlank() && selectedMediaUri == null) {
                                    // Voice record microphone button
                                    IconButton(
                                        onClick = {
                                            if (hasMicPermission) {
                                                viewModel.startVoiceRecording()
                                            } else {
                                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(GamingSurfaceVariant)
                                            .border(1.dp, GamingTertiary, RoundedCornerShape(14.dp))
                                    ) {
                                        Icon(Icons.Default.Mic, contentDescription = "Record Voice", tint = GamingPrimary)
                                    }
                                } else {
                                    // Send text/media button
                                    IconButton(
                                        onClick = {
                                            viewModel.sendMessage(inputMessageText, context)
                                            inputMessageText = ""
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(GamingPrimary),
                                        enabled = !uploading
                                    ) {
                                        if (uploading) {
                                            CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(20.dp))
                                        } else {
                                            Icon(Icons.Default.Send, contentDescription = "Send", tint = Color.Black)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Moderation Panel Overlay Dialog
    if (showModDialog && modTargetUser != null) {
        val target = modTargetUser!!
        AlertDialog(
            onDismissRequest = { showModDialog = false },
            containerColor = GamingSurface,
            title = {
                Text(
                    "Moderate @${target.username}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Select a moderation action to perform. You have full jurisdiction based on your role hierarchy.", color = TextSecondary, fontSize = 13.sp)
                    
                    Divider(color = GamingSurfaceVariant)

                    // Role Promotions
                    Text("ROLE MANAGEMENT", color = GamingPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                viewModel.performModeration(target.uid, ModerationAction.SET_ADMIN)
                                showModDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GamingSurfaceVariant),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.weight(1.0f)
                        ) {
                            Text("ADMIN", fontSize = 11.sp, color = GamingPrimary)
                        }

                        Button(
                            onClick = {
                                viewModel.performModeration(target.uid, ModerationAction.SET_MODERATOR)
                                showModDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GamingSurfaceVariant),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.weight(1.0f)
                        ) {
                            Text("MOD", fontSize = 11.sp, color = GamingPrimary)
                        }

                        Button(
                            onClick = {
                                viewModel.performModeration(target.uid, ModerationAction.SET_MEMBER)
                                showModDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GamingSurfaceVariant),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.weight(1.0f)
                        ) {
                            Text("MEMBER", fontSize = 11.sp, color = TextSecondary)
                        }
                    }

                    Divider(color = GamingSurfaceVariant)

                    // Mute/Ban Actions
                    Text("PUNISHMENTS & SANCTIONS", color = Color.Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                val act = if (target.isMuted) ModerationAction.UNMUTE else ModerationAction.MUTE
                                viewModel.performModeration(target.uid, act)
                                showModDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = if (target.isMuted) GamingOnline else GamingWarning),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.weight(1.0f)
                        ) {
                            Text(if (target.isMuted) "UNMUTE" else "MUTE USER", fontSize = 11.sp, color = Color.Black, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                viewModel.performModeration(target.uid, ModerationAction.BAN)
                                showModDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.weight(1.0f)
                        ) {
                            Text("BAN USER", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModDialog = false }) {
                    Text("CANCEL", color = TextSecondary)
                }
            }
        )
    }
}
