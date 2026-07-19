package com.example.data

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

class VoiceMessageManager(private val context: Context) {

    private val coroutineScope = CoroutineScope(Dispatchers.Main)
    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var recordFile: File? = null
    
    // Recording States
    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording

    private val _recordingDurationSec = MutableStateFlow(0)
    val recordingDurationSec: StateFlow<Int> = _recordingDurationSec

    // Playback States
    private val _playingUrl = MutableStateFlow<String?>(null)
    val playingUrl: StateFlow<String?> = _playingUrl

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _currentPositionMs = MutableStateFlow(0)
    val currentPositionMs: StateFlow<Int> = _currentPositionMs

    private val _currentDurationMs = MutableStateFlow(0)
    val currentDurationMs: StateFlow<Int> = _currentDurationMs

    private var recordingJob: Job? = null
    private var playbackJob: Job? = null

    // --- RECORDING ---
    fun startRecording(): Boolean {
        try {
            stopPlayback()
            recordFile = File(context.cacheDir, "zon1_voice_record.m4a")
            if (recordFile?.exists() == true) {
                recordFile?.delete()
            }

            @Suppress("DEPRECATION")
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(recordFile!!.absolutePath)
                prepare()
                start()
            }

            _isRecording.value = true
            _recordingDurationSec.value = 0
            
            // Start count-up timer
            recordingJob = coroutineScope.launch {
                while (_isRecording.value) {
                    delay(1000)
                    _recordingDurationSec.value += 1
                }
            }
            return true
        } catch (e: Exception) {
            Log.e("VoiceMessageManager", "Failed to start recording: ${e.localizedMessage}", e)
            _isRecording.value = false
            return false
        }
    }

    fun stopRecording(): Pair<File?, Int> {
        if (!_isRecording.value) return Pair(null, 0)
        
        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (e: Exception) {
            Log.e("VoiceMessageManager", "Stop recording failed or was too short", e)
        } finally {
            mediaRecorder = null
            _isRecording.value = false
            recordingJob?.cancel()
        }

        val duration = _recordingDurationSec.value
        _recordingDurationSec.value = 0
        
        return Pair(recordFile, duration)
    }

    // --- PLAYBACK ---
    fun playUrl(url: String) {
        if (_playingUrl.value == url) {
            if (_isPlaying.value) {
                pausePlayback()
            } else {
                resumePlayback()
            }
            return
        }

        stopPlayback()
        _playingUrl.value = url

        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(url)
                setOnPreparedListener { mp ->
                    mp.start()
                    _isPlaying.value = true
                    _currentDurationMs.value = mp.duration
                    startPlaybackPolling()
                }
                setOnCompletionListener {
                    stopPlayback()
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            Log.e("VoiceMessageManager", "MediaPlayer failed to play URL: $url", e)
            stopPlayback()
        }
    }

    fun pausePlayback() {
        mediaPlayer?.let { mp ->
            if (mp.isPlaying) {
                mp.pause()
                _isPlaying.value = false
                playbackJob?.cancel()
            }
        }
    }

    fun resumePlayback() {
        mediaPlayer?.let { mp ->
            mp.start()
            _isPlaying.value = true
            startPlaybackPolling()
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        try {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    mp.stop()
                }
                mp.release()
            }
        } catch (e: Exception) {
            Log.e("VoiceMessageManager", "MediaPlayer stop/release error", e)
        } finally {
            mediaPlayer = null
            _isPlaying.value = false
            _playingUrl.value = null
            _currentPositionMs.value = 0
            _currentDurationMs.value = 0
        }
    }

    fun seekTo(positionMs: Int) {
        mediaPlayer?.let { mp ->
            mp.seekTo(positionMs)
            _currentPositionMs.value = positionMs
        }
    }

    private fun startPlaybackPolling() {
        playbackJob?.cancel()
        playbackJob = coroutineScope.launch {
            while (_isPlaying.value) {
                mediaPlayer?.let { mp ->
                    try {
                        _currentPositionMs.value = mp.currentPosition
                    } catch (e: Exception) {
                        // ignore if player is in invalid state
                    }
                }
                delay(100)
            }
        }
    }
}
