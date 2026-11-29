package com.orbit.assistant.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.telecom.TelecomManager
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SherpaWakeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var spotter: KeywordSpotter? = null
    private var recorder: AudioRecord? = null
    private var running = false
    private var lastWakeAt = 0L

    override fun onCreate() {
        super.onCreate()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "RECORD_AUDIO not granted")
            stopSelf()
            return
        }
        startForegroundNotification()
        scope.launch { runWakeLoop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        running = false
        recorder?.let { runCatching { it.stop(); it.release() } }
        recorder = null
        spotter?.release()
        spotter = null
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val channelId = "orbit_wake"
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "ORBIT wake word", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("ORBIT is listening")
            .setContentText("Say Hey Diya or Hey Orbit")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(1, notification)
        }
    }

    private fun runWakeLoop() {
        val config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80, dither = 0f),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "kws/encoder.onnx",
                    decoder = "kws/decoder.onnx",
                    joiner = "kws/joiner.onnx",
                ),
                tokens = "kws/tokens.txt",
                numThreads = 1,
                provider = "cpu",
                modelingUnit = "bpe",
                bpeVocab = "kws/bpe.model",
            ),
            maxActivePaths = 4,
            keywordsFile = "kws/keywords.txt",
            keywordsScore = 1.5f,
            keywordsThreshold = 0.25f,
            numTrailingBlanks = 1,
        )
        val kws = runCatching { KeywordSpotter(assets, config) }.getOrElse {
            Log.e(TAG, "keyword spotter init failed", it)
            stopSelf()
            return
        }
        spotter = kws
        val stream = runCatching { kws.createStream() }.getOrElse {
            Log.e(TAG, "stream init failed", it)
            stopSelf()
            return
        }
        val min = AudioRecord.getMinBufferSize(
            16000,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (min <= 0) {
            Log.e(TAG, "AudioRecord buffer unavailable")
            stopSelf()
            return
        }
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, 3200) * 2,
            )
        }.getOrElse {
            Log.e(TAG, "AudioRecord init failed", it)
            stopSelf()
            return
        }
        recorder = record
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord not initialized")
            stopSelf()
            return
        }
        runCatching { record.startRecording() }.onFailure {
            Log.e(TAG, "AudioRecord start failed", it)
            stopSelf()
            return
        }
        running = true
        val buffer = ShortArray(1600)
        while (running && scope.isActive) {
            val read = record.read(buffer, 0, buffer.size)
            if (read > 0) {
                val samples = FloatArray(read) { buffer[it] / 32768f }
                stream.acceptWaveform(samples, 16000)
                while (kws.isReady(stream)) {
                    kws.decode(stream)
                    val keyword = kws.getResult(stream).keyword
                    if (keyword.isNotBlank()) {
                        kws.reset(stream)
                        val now = System.currentTimeMillis()
                        if (now - lastWakeAt > 2000L) {
                            lastWakeAt = now
                            Log.i(TAG, "wake word: $keyword")
                            onWake()
                        }
                    }
                }
            }
        }
        stream.release()
    }

    private fun onWake() {
        if (!FeatureFlags.get(this).wakeWord()) return
        if (getSystemService(TelecomManager::class.java)?.isInCall == true) return
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_VOICE_CALL, true)
        }
        runCatching { startActivity(intent) }.onFailure { Log.e(TAG, "wake launch failed", it) }
    }

    private companion object {
        const val TAG = "OrbitWake"
    }
}
