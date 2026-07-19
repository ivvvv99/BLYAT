package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.MediaPreviewScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RegisterScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.ChatViewModel
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        // Retrieve services from Zon1Application locator
        val app = application as Zon1Application
        val repository = app.repository
        val cloudinaryService = app.cloudinaryService
        val voiceMessageManager = app.voiceMessageManager

        setContent {
            MyApplicationTheme {
                val navController = rememberNavController()
                
                // Initialize ViewModels with standard factories
                val authViewModel: AuthViewModel = viewModel(
                    factory = AuthViewModel.Factory(repository)
                )
                val chatViewModel: ChatViewModel = viewModel(
                    factory = ChatViewModel.Factory(repository, cloudinaryService, voiceMessageManager)
                )

                val currentUser by authViewModel.currentUser.collectAsState()
                
                // Determine start destination based on persistence state
                val startDestination = if (currentUser != null) "chat" else "login"

                NavHost(navController = navController, startDestination = startDestination) {
                    composable("login") {
                        LoginScreen(
                            viewModel = authViewModel,
                            onNavigateToRegister = { navController.navigate("register") },
                            onLoginSuccess = {
                                navController.navigate("chat") {
                                    popUpTo("login") { inclusive = true }
                                }
                            }
                        )
                    }

                    composable("register") {
                        RegisterScreen(
                            viewModel = authViewModel,
                            onNavigateToLogin = { navController.navigate("login") },
                            onRegisterSuccess = {
                                navController.navigate("chat") {
                                    popUpTo("register") { inclusive = true }
                                }
                            }
                        )
                    }

                    composable("chat") {
                        ChatScreen(
                            viewModel = chatViewModel,
                            onNavigateToProfile = { navController.navigate("profile") },
                            onPreviewMedia = { url, isVideo, senderName, senderAvatar, messageId, senderId ->
                                val encodedUrl = URLEncoder.encode(url, StandardCharsets.UTF_8.toString())
                                val encodedAvatar = URLEncoder.encode(senderAvatar.ifBlank { " " }, StandardCharsets.UTF_8.toString())
                                navController.navigate("media_preview?url=$encodedUrl&isVideo=$isVideo&senderName=$senderName&senderAvatar=$encodedAvatar&messageId=$messageId&senderId=$senderId")
                            },
                            onLoggedOut = {
                                navController.navigate("login") {
                                    popUpTo("chat") { inclusive = true }
                                }
                            }
                        )
                    }

                    composable("profile") {
                        ProfileScreen(
                            viewModel = chatViewModel,
                            onBack = { navController.popBackStack() },
                            onLogout = {
                                authViewModel.logout()
                                navController.navigate("login") {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable(
                        route = "media_preview?url={url}&isVideo={isVideo}&senderName={senderName}&senderAvatar={senderAvatar}&messageId={messageId}&senderId={senderId}",
                        arguments = listOf(
                            navArgument("url") { type = NavType.StringType },
                            navArgument("isVideo") { type = NavType.BoolType },
                            navArgument("senderName") { type = NavType.StringType },
                            navArgument("senderAvatar") { type = NavType.StringType },
                            navArgument("messageId") { type = NavType.StringType },
                            navArgument("senderId") { type = NavType.StringType }
                        )
                    ) { backStackEntry ->
                        val encodedUrl = backStackEntry.arguments?.getString("url") ?: ""
                        val isVideo = backStackEntry.arguments?.getBoolean("isVideo") ?: false
                        val senderName = backStackEntry.arguments?.getString("senderName") ?: ""
                        val encodedAvatar = backStackEntry.arguments?.getString("senderAvatar") ?: ""
                        val messageId = backStackEntry.arguments?.getString("messageId") ?: ""
                        val senderId = backStackEntry.arguments?.getString("senderId") ?: ""

                        val decodedUrl = URLDecoder.decode(encodedUrl, StandardCharsets.UTF_8.toString())
                        val decodedAvatar = URLDecoder.decode(encodedAvatar, StandardCharsets.UTF_8.toString()).trim()

                        MediaPreviewScreen(
                            url = decodedUrl,
                            isVideo = isVideo,
                            senderName = senderName,
                            senderAvatar = decodedAvatar,
                            senderId = senderId,
                            messageId = messageId,
                            currentUserId = currentUser?.uid ?: "",
                            viewModel = chatViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
