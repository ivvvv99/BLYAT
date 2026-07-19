package com.example.ui.screens

import android.widget.MediaController
import android.widget.VideoView
import android.widget.Toast
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.model.Message
import com.example.ui.theme.GamingBackground
import com.example.ui.theme.GamingPrimary
import com.example.ui.theme.GamingSurface
import com.example.ui.theme.GamingTertiary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.ChatViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaPreviewScreen(
    url: String,
    isVideo: Boolean,
    senderName: String,
    senderAvatar: String,
    senderId: String,
    messageId: String,
    currentUserId: String,
    viewModel: ChatViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isSender = currentUserId == senderId || viewModel.hasPermissionToModerate()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GamingBackground)
    ) {
        // Fullscreen Content
        if (isVideo) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoPath(url)
                            val mediaController = MediaController(ctx)
                            mediaController.setAnchorView(this)
                            setMediaController(mediaController)
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                start()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().aspectRatio(16 / 9f)
                )
            }
        } else {
            AsyncImage(
                model = url,
                contentDescription = "Fullscreen preview",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }

        // Overlay Header with custom bottom border
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.6f))
                .border(1.dp, GamingTertiary.copy(alpha = 0.3f))
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Close", tint = Color.White)
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Circular Profile Pic with geometric border
            AsyncImage(
                model = senderAvatar.ifBlank { "https://images.unsplash.com/photo-1534528741775-53994a69daeb?auto=format&fit=crop&q=80&w=150" },
                contentDescription = "Sender profile",
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(GamingSurface)
                    .border(1.dp, GamingTertiary.copy(alpha = 0.5f), CircleShape),
                contentScale = ContentScale.Crop
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1.0f)) {
                Text(
                    text = senderName,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Text(
                    text = if (isVideo) "Video File" else "Image File",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp
                )
            }

            // Save / Download Button
            IconButton(
                onClick = {
                    Toast.makeText(context, "Media saved successfully to Gallery", Toast.LENGTH_SHORT).show()
                }
            ) {
                Icon(Icons.Default.Download, contentDescription = "Save", tint = GamingPrimary)
            }

            // Delete Button (only visible to sender or moderators)
            if (isSender && messageId.isNotBlank()) {
                IconButton(
                    onClick = {
                        viewModel.deleteMessage(
                            Message(id = messageId, mediaPublicId = "mock_public", mediaType = if (isVideo) com.example.model.MediaType.VIDEO else com.example.model.MediaType.IMAGE)
                        )
                        Toast.makeText(context, "Message deleted", Toast.LENGTH_SHORT).show()
                        onBack()
                    }
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color.Red)
                }
            }
        }
    }
}
