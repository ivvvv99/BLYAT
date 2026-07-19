package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.Zon1Repository
import com.example.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuthViewModel(private val repository: Zon1Repository) : ViewModel() {
    val currentUser = repository.currentUser

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun login(email: String, username: String, onSuccess: () -> Unit) {
        if (username.isBlank()) {
            _error.value = "Username cannot be blank"
            return
        }
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            repository.login(email, username)
                .onSuccess {
                    _loading.value = false
                    onSuccess()
                }
                .onFailure {
                    _loading.value = false
                    _error.value = it.localizedMessage ?: "Login failed"
                }
        }
    }

    fun register(email: String, username: String, displayName: String, profilePic: String, onSuccess: () -> Unit) {
        if (username.isBlank()) {
            _error.value = "Username cannot be blank"
            return
        }
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            repository.register(email, username, displayName, profilePic)
                .onSuccess {
                    _loading.value = false
                    onSuccess()
                }
                .onFailure {
                    _loading.value = false
                    _error.value = it.localizedMessage ?: "Registration failed"
                }
        }
    }

    fun logout() {
        viewModelScope.launch {
            repository.logout()
        }
    }

    fun clearError() {
        _error.value = null
    }

    class Factory(private val repository: Zon1Repository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(AuthViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return AuthViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
