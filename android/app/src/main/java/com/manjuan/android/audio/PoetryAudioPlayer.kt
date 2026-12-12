package com.manjuan.android.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

data class AudioTrack(
    val id: String,
    val title: String,
    val author: String,
    val audioUrl: String,
    val fallbackText: String
)

data class PlayerState(
    val current: AudioTrack? = null,
    val isPlaying: Boolean = false,
    val isTtsMode: Boolean = false,
    val speed: Float = 1.0f,
    val playlist: List<AudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val statusText: String = "未播放",
    /** 播放进度（秒），用于进度条与时间显示 */
    val positionSec: Int = 0,
    /** 总时长（秒） */
    val durationSec: Int = 0
)

/**
 * 漫卷朗读播放器：优先播古文岛名家 MP3，无音频自动无缝回退系统中文 TTS，支持倍速与连播。
 */
class PoetryAudioPlayer(private val context: Context) {

    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    private val progressScope = CoroutineScope(Dispatchers.Default)
    private var progressJob: Job? = null

    private fun startProgressPolling() {
        if (progressJob?.isActive == true) return
        progressJob = progressScope.launch {
        while (true) {
            delay(500)
            val cur = _state.value
            val mp = mediaPlayer
            if (cur.isPlaying && !cur.isTtsMode && mp != null) {
                try {
                    _state.value = cur.copy(
                        positionSec = mp.currentPosition / 1000,
                        durationSec = if (mp.duration > 0) mp.duration / 1000 else 0
                    )
                } catch (_: Exception) {}
            }
        }
        }
    }

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.SIMPLIFIED_CHINESE
                ttsReady = true
            }
        }
    }

    fun playTrack(track: AudioTrack, queue: List<AudioTrack> = emptyList()) {
        stopInternal()
        val list = if (queue.isNotEmpty()) queue else listOf(track)
        val idx = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

        if (track.audioUrl.isNotBlank()) {
            try {
                _state.value = _state.value.copy(
                    current = track,
                    playlist = list,
                    currentIndex = idx,
                    isPlaying = true,
                    isTtsMode = false,
                    positionSec = 0,
                    durationSec = 0,
                    statusText = "缓冲名家朗读..."
                )
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    setDataSource(track.audioUrl)
                    setOnPreparedListener {
                        try {
                            playbackParams = playbackParams.setSpeed(_state.value.speed)
                        } catch (_: Exception) {}
                        start()
                        _state.value = _state.value.copy(isPlaying = true, statusText = "名家朗读播放中")
                    }
                    setOnCompletionListener {
                        playNext()
                    }
                    setOnErrorListener { _, _, _ ->
                        playViaTts(track, list, idx)
                        true
                    }
                    prepareAsync()
                }
                mediaPlayer = mp
                startProgressPolling()
            } catch (_: Exception) {
                playViaTts(track, list, idx)
            }
        } else {
            playViaTts(track, list, idx)
        }
    }

    private fun playViaTts(track: AudioTrack, list: List<AudioTrack>, idx: Int) {
        stopInternal()
        if (!ttsReady) {
            _state.value = _state.value.copy(
                current = track,
                playlist = list,
                currentIndex = idx,
                isPlaying = false,
                isTtsMode = true,
                statusText = "系统语音引擎未就绪"
            )
            return
        }
        tts?.setSpeechRate(_state.value.speed)
        tts?.speak("${track.title}，${track.author}。${track.fallbackText}", TextToSpeech.QUEUE_FLUSH, null, track.id)
        _state.value = _state.value.copy(
            current = track,
            playlist = list,
            currentIndex = idx,
            isPlaying = true,
            isTtsMode = true,
            statusText = "系统语音朗读中"
        )
    }

    fun togglePlayPause() {
        val cur = _state.value
        if (cur.current == null) return
        if (cur.isTtsMode) {
            if (cur.isPlaying) {
                tts?.stop()
                _state.value = cur.copy(isPlaying = false, statusText = "已暂停")
            } else {
                playViaTts(cur.current, cur.playlist, cur.currentIndex)
            }
            return
        }
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            mp.pause()
            _state.value = cur.copy(isPlaying = false, statusText = "已暂停")
        } else {
            mp.start()
            _state.value = cur.copy(isPlaying = true, statusText = "名家朗读播放中")
        }
    }

    fun playNext() {
        val cur = _state.value
        if (cur.playlist.isEmpty()) return
        val nextIdx = (cur.currentIndex + 1) % cur.playlist.size
        playTrack(cur.playlist[nextIdx], cur.playlist)
    }

    fun playPrev() {
        val cur = _state.value
        if (cur.playlist.isEmpty()) return
        val prevIdx = if (cur.currentIndex - 1 < 0) cur.playlist.lastIndex else cur.currentIndex - 1
        playTrack(cur.playlist[prevIdx], cur.playlist)
    }

    fun cycleSpeed() {
        val speeds = listOf(0.8f, 1.0f, 1.25f, 1.5f)
        val next = speeds[(speeds.indexOf(_state.value.speed) + 1) % speeds.size]
        _state.value = _state.value.copy(speed = next)
        try {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.playbackParams = mp.playbackParams.setSpeed(next)
            }
        } catch (_: Exception) {}
        tts?.setSpeechRate(next)
    }

    private fun stopInternal() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {}
        mediaPlayer = null
        tts?.stop()
    }

    fun release() {
        progressJob?.cancel()
        stopInternal()
        tts?.shutdown()
    }
}
