package com.example.intervaltimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.SoundPool
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class TimerService : Service() {
    
    private val binder = TimerBinder()
    private var timerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var soundPool: SoundPool? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsInitialized = false
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    
    private var beepSoundId: Int = 0
    private var workSoundId: Int = 0
    private var restSoundId: Int = 0
    private var soundsLoaded = false
    private var isPaused = false
    var isCountdown = false
        private set
    
    var currentRound = 1
        private set
    var isWorkPhase = true
        private set
    var timeRemaining = 0
        private set
    var totalTimeInPhase = 0
        private set
    
    private var workTimeInSeconds = 0
    private var restTimeInSeconds = 0
    private var totalRounds = 0
    private var onTimerUpdate: ((Int, Int, Boolean) -> Unit)? = null
    private var onTimerFinish: (() -> Unit)? = null
    
    inner class TimerBinder : Binder() {
        fun getService(): TimerService = this@TimerService
    }
    
    override fun onBind(intent: Intent?): IBinder = binder
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Start foreground immediately to avoid crashes
        try {
            startForeground(NOTIFICATION_ID, createInitialNotification())
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return START_NOT_STICKY
    }
    
    override fun onCreate() {
        super.onCreate()
        try {
            createNotificationChannel()
            acquireWakeLock()
            
            audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            
            soundPool = SoundPool.Builder()
                .setMaxStreams(3)
                .setAudioAttributes(audioAttributes)
                .build()
            
            soundPool?.setOnLoadCompleteListener { _, _, status ->
                if (status == 0) {
                    soundsLoaded = true
                }
            }
            
            // Release audio focus when sound completes playing
            soundPool?.setOnLoadCompleteListener { soundPool, sampleId, status ->
                if (status == 0) {
                    soundsLoaded = true
                    // Set up completion callback
                    CoroutineScope(Dispatchers.Main).launch {
                        // Sounds are short (~500ms), release after 600ms
                        delay(600L)
                        releaseAudioFocus()
                    }
                }
            }
            
            // Use system notification sounds
            try {
                val notificationSoundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                val afd = contentResolver.openAssetFileDescriptor(notificationSoundUri, "r")
                if (afd != null) {
                    beepSoundId = soundPool?.load(afd, 1) ?: 0
                    workSoundId = beepSoundId
                    restSoundId = beepSoundId
                    afd.close()
                    soundsLoaded = true
                }
            } catch (e: Exception) {
                e.printStackTrace()
                soundsLoaded = true // Continue even if sound loading fails
            }
            
            textToSpeech = TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    textToSpeech?.language = Locale.US
                    textToSpeech?.setPitch(1.0f)
                    textToSpeech?.setSpeechRate(1.0f)
                    // Set audio attributes for better playback
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        val audioAttributes = AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                        textToSpeech?.setAudioAttributes(audioAttributes)
                    }
                    
                    // Release audio focus when speech completes (only for sequence-ending utterances)
                    textToSpeech?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            // Only release for utterances that END a sequence
                            // Don't release for "get_ready" or countdown numbers (part of ongoing sequence)
                            if (utteranceId == "work" || utteranceId == "rest" || utteranceId == "complete") {
                                CoroutineScope(Dispatchers.Main).launch {
                                    delay(100L) // Small delay to ensure sound finishes
                                    releaseAudioFocus()
                                }
                            }
                        }
                        override fun onError(utteranceId: String?) {
                            releaseAudioFocus()
                        }
                    })
                    
                    ttsInitialized = true
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        timerJob?.cancel()
        releaseWakeLock()
        releaseAudioFocus()
        soundPool?.release()
        soundPool = null
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
    }
    
    private fun acquireWakeLock() {
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "IntervalTimer::TimerWakeLock"
            )
            wakeLock?.acquire(60 * 60 * 1000L) // 1 hour max
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) {
                    it.release()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun requestAudioFocus() {
        try {
            audioManager?.let { am ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    
                    audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(audioAttributes)
                        .setWillPauseWhenDucked(false)
                        .build()
                    
                    audioFocusRequest?.let { am.requestAudioFocus(it) }
                } else {
                    @Suppress("DEPRECATION")
                    am.requestAudioFocus(
                        null,
                        AudioManager.STREAM_NOTIFICATION,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun releaseAudioFocus() {
        try {
            audioManager?.let { am ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                } else {
                    @Suppress("DEPRECATION")
                    am.abandonAudioFocus(null)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    fun startTimer(
        workTime: Int,
        restTime: Int,
        rounds: Int,
        onUpdate: (timeRemaining: Int, round: Int, isWork: Boolean) -> Unit,
        onFinish: () -> Unit
    ) {
        workTimeInSeconds = workTime
        restTimeInSeconds = restTime
        totalRounds = rounds
        onTimerUpdate = onUpdate
        onTimerFinish = onFinish
        
        currentRound = 1
        isWorkPhase = true
        timeRemaining = 3 // Start with countdown
        totalTimeInPhase = 3
        isCountdown = true
        
        updateNotification()
        
        timerJob = CoroutineScope(Dispatchers.Main).launch {
            // Give screen time to change and ensure TTS is ready
            delay(500L)
            
            // Wait for TTS to be initialized (max 3 seconds)
            var waitCount = 0
            while (!ttsInitialized && waitCount < 30) {
                delay(100L)
                waitCount++
            }
            
            // Show and announce "Get ready" 
            timeRemaining = 0 // Display "Get ready" on screen
            onTimerUpdate?.invoke(0, currentRound, isWorkPhase)
            updateNotification()
            
            // Request audio focus for the entire startup sequence
            requestAudioFocus()
            
            // Speak "Get ready" and wait for it to complete
            if (ttsInitialized) {
                val params = android.os.Bundle()
                params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "get_ready")
                textToSpeech?.speak("Get ready", TextToSpeech.QUEUE_FLUSH, params, "get_ready")
                delay(1200L) // Wait for "Get ready" to finish speaking
            } else {
                delay(1200L)
            }
            
            // Now start the 3-second countdown (audio focus still held)
            var countdown = 3
            while (countdown > 0) {
                playCountdownBeep(holdAudioFocus = true)
                speakCountdown(countdown, holdAudioFocus = true)
                timeRemaining = countdown
                onTimerUpdate?.invoke(countdown, currentRound, isWorkPhase)
                updateNotification()
                delay(1000L)
                countdown--
            }
            
            // Countdown complete, start the actual timer
            isCountdown = false
            timeRemaining = workTime
            totalTimeInPhase = workTime
            playWorkStartSound(isInitialStart = true) // This will release audio focus after "Work"
            onTimerUpdate?.invoke(timeRemaining, currentRound, isWorkPhase)
            updateNotification()
            
            while (true) {
                if (isPaused) {
                    delay(100L) // Check pause state more frequently
                } else if (timeRemaining > 0) {
                    delay(1000L)
                    if (!isPaused) { // Check again after delay
                        timeRemaining--
                        
                        // Announce "Get ready" at 4 seconds before rest ends (request audio focus for entire sequence)
                        if (!isWorkPhase && timeRemaining == 4) {
                            requestAudioFocus() // Hold for "Get ready" + countdown sequence
                            if (ttsInitialized) {
                                val params = android.os.Bundle()
                                params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "get_ready_rest")
                                textToSpeech?.speak("Get ready", TextToSpeech.QUEUE_FLUSH, params, "get_ready_rest")
                            }
                        }
                        
                        // Play countdown beep and speak during last 3 seconds of rest phase (audio focus already held)
                        if (!isWorkPhase && timeRemaining in 1..3) {
                            playCountdownBeep(holdAudioFocus = true)
                            speakCountdown(timeRemaining, holdAudioFocus = true)
                        }
                        
                        // Play countdown beep and speak during last 3 seconds of work phase
                        if (isWorkPhase && timeRemaining in 1..3) {
                            if (timeRemaining == 3) {
                                requestAudioFocus() // Hold for countdown sequence
                            }
                            playCountdownBeep(holdAudioFocus = true)
                            speakCountdown(timeRemaining, holdAudioFocus = true)
                        }
                        
                        onTimerUpdate?.invoke(timeRemaining, currentRound, isWorkPhase)
                        updateNotification()
                    }
                } else {
                    // Phase complete
                    if (isWorkPhase) {
                        // Check if this is the last round
                        if (currentRound >= totalRounds) {
                            // Last work session complete - finish immediately
                            playCompletionSound()
                            delay(3000L) // Give time for completion message to play
                            onTimerFinish?.invoke()
                            // Explicitly cancel the notification
                            val notificationManager = getSystemService(NotificationManager::class.java)
                            notificationManager.cancel(NOTIFICATION_ID)
                            // Stop foreground service and remove notification
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                stopForeground(STOP_FOREGROUND_REMOVE)
                            } else {
                                @Suppress("DEPRECATION")
                                stopForeground(true)
                            }
                            stopSelf()
                            break
                        } else {
                            // Switch to rest phase
                            isWorkPhase = false
                            timeRemaining = restTimeInSeconds
                            totalTimeInPhase = restTimeInSeconds
                            playRestStartSound()
                            onTimerUpdate?.invoke(timeRemaining, currentRound, isWorkPhase)
                            updateNotification()
                        }
                    } else {
                        // Rest complete, move to next round
                        currentRound++
                        isWorkPhase = true
                        timeRemaining = workTimeInSeconds
                        totalTimeInPhase = workTimeInSeconds
                        playWorkStartSound()
                        onTimerUpdate?.invoke(timeRemaining, currentRound, isWorkPhase)
                        updateNotification()
                    }
                }
            }
        }
    }
    
    fun stopTimer() {
        timerJob?.cancel()
        // Explicitly cancel the notification
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.cancel(NOTIFICATION_ID)
        // Stop foreground service
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }
    
    fun pauseTimer() {
        isPaused = true
        updateNotification()
    }
    
    fun resumeTimer() {
        isPaused = false
        updateNotification()
    }
    
    private fun playCountdownBeep(holdAudioFocus: Boolean = false) {
        try {
            if (soundsLoaded) {
                if (!holdAudioFocus) {
                    requestAudioFocus()
                }
                soundPool?.play(beepSoundId, 0.7f, 0.7f, 1, 0, 1.0f)
                // Only release if we're not holding for a sequence
                if (!holdAudioFocus) {
                    CoroutineScope(Dispatchers.Main).launch {
                        delay(500L)
                        releaseAudioFocus()
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun speakCountdown(number: Int, holdAudioFocus: Boolean = false) {
        try {
            if (ttsInitialized) {
                if (!holdAudioFocus) {
                    requestAudioFocus()
                }
                val params = android.os.Bundle()
                params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "countdown_$number")
                textToSpeech?.speak(number.toString(), TextToSpeech.QUEUE_FLUSH, params, "countdown_$number")
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun playWorkStartSound(isInitialStart: Boolean = false) {
        try {
            if (!isInitialStart) {
                requestAudioFocus()
            }
            if (soundsLoaded) {
                soundPool?.play(workSoundId, 1.0f, 1.0f, 1, 0, 1.0f)
            }
            if (ttsInitialized) {
                // TTS will handle audio focus release via utterance listener
                val params = android.os.Bundle()
                params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "work")
                textToSpeech?.speak("Work", TextToSpeech.QUEUE_ADD, params, "work")
            } else {
                // No TTS, release after sound
                CoroutineScope(Dispatchers.Main).launch {
                    delay(600L)
                    releaseAudioFocus()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun playRestStartSound() {
        try {
            if (soundsLoaded) {
                requestAudioFocus()
                soundPool?.play(restSoundId, 1.0f, 1.0f, 1, 0, 0.8f)
            }
            if (ttsInitialized) {
                // TTS will handle audio focus release via utterance listener
                val params = android.os.Bundle()
                params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "rest")
                textToSpeech?.speak("Rest", TextToSpeech.QUEUE_ADD, params, "rest")
            } else {
                // No TTS, release after sound
                CoroutineScope(Dispatchers.Main).launch {
                    delay(600L)
                    releaseAudioFocus()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun playCompletionSound() {
        try {
            if (soundsLoaded) {
                requestAudioFocus()
                // Play completion beep
                soundPool?.play(workSoundId, 1.0f, 1.0f, 1, 0, 1.2f)
            }
            if (ttsInitialized) {
                // TTS will handle audio focus release via utterance listener
                val params = android.os.Bundle()
                params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "complete")
                textToSpeech?.speak("Workout complete! Great job!", TextToSpeech.QUEUE_FLUSH, params, "complete")
            } else {
                // No TTS, release after sound
                CoroutineScope(Dispatchers.Main).launch {
                    delay(600L)
                    releaseAudioFocus()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Interval Timer",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows running interval timer"
                setSound(null, null)
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    private fun createInitialNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Interval Timer")
            .setContentText("Starting...")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
    
    private fun createNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        
        val titleText = if (isCountdown) {
            "Starting in $timeRemaining..."
        } else {
            val phaseText = if (isWorkPhase) "Work" else "Rest"
            val timeText = formatTime(timeRemaining)
            val pausedText = if (isPaused) " (Paused)" else ""
            "$phaseText - $timeText$pausedText"
        }
        
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(titleText)
            .setContentText("Round $currentRound of $totalRounds")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
    
    private fun updateNotification() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID, createNotification())
    }
    
    private fun formatTime(seconds: Int): String {
        val minutes = seconds / 60
        val secs = seconds % 60
        return String.format("%02d:%02d", minutes, secs)
    }
    
    companion object {
        private const val CHANNEL_ID = "interval_timer_channel"
        private const val NOTIFICATION_ID = 1
    }
}
