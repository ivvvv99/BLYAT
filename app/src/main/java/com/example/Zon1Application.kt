package com.example

import android.app.Application
import com.example.data.CloudinaryService
import com.example.data.CloudinaryServiceImpl
import com.example.data.VoiceMessageManager
import com.example.data.Zon1Repository
import com.example.data.Zon1RepositoryImpl

class Zon1Application : Application() {
    lateinit var repository: Zon1Repository
    lateinit var cloudinaryService: CloudinaryService
    lateinit var voiceMessageManager: VoiceMessageManager

    override fun onCreate() {
        super.onCreate()
        repository = Zon1RepositoryImpl(this)
        cloudinaryService = CloudinaryServiceImpl(this)
        voiceMessageManager = VoiceMessageManager(this)
    }
}
