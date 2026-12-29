package com.headsup.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread
import org.vosk.Model
import org.vosk.android.StorageService

/** Owns the microphone. Listens for "heads up", then hands one command to [ActionService]. */
class ListenService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val change = Object()

    @Volatile private var stopping = false
    @Volatile private var appsChanged = true
    @Volatile private var otherAppRecording = false
    @Volatile private var unlocked = false
    @Volatile private var ownSession: Int? = null
    @Volatile private var apps = emptyList<AppEntry>()
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null

    private val recordings = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) = checkRecordings(configs)
    }
    private val screenEvents = receiver {
        checkLock()
        if (!unlocked) ActionService.instance?.closePanel() // The panel would stay visible over the lock screen.
        wakeWorker()
    }
    private val appEvents = receiver { appsChanged = true }
    private val bankEvents = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> appsChanged = true }
    private val bankChoices by lazy { BankChoices(this) }
    private var banks = emptySet<String>()
    private var realApps = emptySet<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Listening", NotificationManager.IMPORTANCE_LOW))
        registerReceiver(screenEvents, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        registerReceiver(appEvents, IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        bankChoices.file.registerOnSharedPreferenceChangeListener(bankEvents)
        audio.registerAudioRecordingCallback(recordings, main)
        checkRecordings(audio.activeRecordingConfigurations)
        checkLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_ACCESS_OFF) {
            ActionService.instance?.disableSelf()
            return START_NOT_STICKY
        }
        if (worker == null) status = "Getting ready. The first time takes a little longer."
        goForeground()
        if (worker == null) {
            worker = thread(name = "listening") { work() }
        }
        // Android does not let a microphone service restart by itself, so the user presses Start again.
        return START_NOT_STICKY
    }

    /** Android wants to know about the camera before the cursor can use it, and refuses if it is not allowed yet. */
    private fun goForeground() {
        val notification = notification(status.orEmpty())
        if (Build.VERSION.SDK_INT < 30) return startForeground(NOTIFICATION, notification)
        val camera = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
            if (camera) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0)
    }

    override fun onDestroy() {
        synchronized(change) {
            stopping = true
            status = null
            change.notifyAll()
        }
        unregisterReceiver(screenEvents)
        unregisterReceiver(appEvents)
        bankChoices.file.unregisterOnSharedPreferenceChangeListener(bankEvents)
        audio.unregisterAudioRecordingCallback(recordings)
        ActionService.instance?.run { stopCursor(); closePanel() }
        super.onDestroy()
    }

    private fun work() {
        val model = try {
            Model(StorageService.sync(this, "model-en-us", "model"))
        } catch (e: IOException) {
            showStatus("Could not load the speech model. Free some space, then press Stop and Start.")
            return
        }
        model.use {
            val hearing = Hearing(it, ::nextChunk)
            while (!stopping) {
                if (!micAllowed()) {
                    releaseMic()
                    sleepUntilChange()
                } else if (hearing.waitForWake()) {
                    while (takeCommand(hearing)) Unit
                }
            }
            releaseMic()
        }
    }

    private fun refreshApps() {
        if (!appsChanged) return
        appsChanged = false
        apps = installedApps(this)
        val choices = bankChoices.all()
        banks = apps.filter { isBank(it, choices) }.map { it.packageName }.toSet()
        realApps = realApps(this, apps)
    }

    /** Returns true if "heads up" was said again, so another command follows. */
    private fun takeCommand(hearing: Hearing): Boolean {
        onMain { ActionService.instance?.showDot(); true }
        beep(ToneGenerator.TONE_PROP_BEEP)
        val heard = hearing.hearCommand(knownNames(apps, learnedNames(this).all().keys))
        val done = onMain {
            val actions = ActionService.instance
            if (heard is Heard.Do) {
                actions?.closePanel()
                actions?.perform(heard.command, apps) ?: false
            } else {
                actions?.fadeDot()
                heard == null
            }
        }
        if (heard != null) lastCommand = when {
            hearing.lastWords.isBlank() -> "nothing"
            heard is Heard.Unknown -> "\"${hearing.lastWords}\", not a command"
            done -> "\"${hearing.lastWords}\", done"
            else -> "\"${hearing.lastWords}\", but it could not be done"
        }
        if (!done) beep(ToneGenerator.TONE_PROP_NACK)

        val actions = ActionService.instance ?: return false
        if (actions.waitingForChoice) {
            val choice = hearing.hearChoice { actions.waitingForChoice }
            onMain { if (actions.waitingForChoice) actions.answer(choice ?: "none"); true }
        }
        return when {
            actions.cursorOn -> cursorMode(hearing)
            done && heard is Heard.Do && (heard.command == Command.ScrollDown || heard.command == Command.ScrollUp) -> scrollMode(hearing)
            else -> false
        }
    }

    /** Runs until "exit", or until the cursor or the microphone must stop. True means "heads up": the cursor stays on. */
    private fun cursorMode(hearing: Hearing): Boolean {
        while (true) {
            val commands = hearing.hearRemote(CURSOR_PHRASES, stillOn = { ActionService.instance?.cursorOn == true },
                onSpeechStart = { ActionService.instance?.markAim() })
            if (commands?.isEmpty() == true) return true
            for (command in commands.orEmpty()) {
                onMain { ActionService.instance?.perform(command, apps) ?: false }
                Thread.sleep(GESTURE_TIME)
            }
            if (commands == null || Command.Exit in commands || Command.Stop in commands) {
                onMain { ActionService.instance?.stopCursor(); true }
                return false
            }
        }
    }

    /** Works like a remote control until "stop", "heads up", or the microphone must stop. True means "heads up". */
    private fun scrollMode(hearing: Hearing): Boolean {
        onMain { ActionService.instance?.showScrollMode(); true }
        while (true) {
            val commands = hearing.hearRemote(REMOTE_PHRASES)
            if (commands?.isEmpty() == true) return true
            for (command in commands.orEmpty()) {
                onMain { ActionService.instance?.perform(command, apps) ?: false }
                Thread.sleep(GESTURE_TIME) // A new gesture would cut off the one before it.
            }
            if (commands == null || Command.Stop in commands) {
                onMain { ActionService.instance?.closePanel(); true }
                return false
            }
        }
    }

    /** The next 100 ms of sound, or null when the microphone must stop. */
    private fun nextChunk(): ShortArray? {
        if (!micAllowed()) {
            releaseMic()
            return null
        }
        val chunk = ShortArray(CHUNK)
        if ((recorder ?: openMic())?.read(chunk, 0, CHUNK) == CHUNK) return chunk
        releaseMic()
        sleepUntilChange() // Without a pause, a broken microphone would be retried nonstop.
        return null
    }

    private fun micAllowed(): Boolean {
        refreshApps()
        ActionService.instance?.realApps = realApps
        val gate = gate(MicState(
            screenOn = unlocked,
            inCall = audio.mode != AudioManager.MODE_NORMAL,
            otherAppRecording = otherAppRecording,
            bankOpen = ActionService.instance?.openApp in banks,
        ))
        showStatus(when {
            ActionService.instance == null -> "Accessibility access is off. Tap to fix."
            gate == Gate.PAUSED_OTHER_APP -> "Paused: another app is using the microphone"
            gate == Gate.PAUSED_BANK -> PAUSED_BANK
            gate == Gate.OFF_SCREEN -> "Resting while the phone is locked"
            else -> READY
        })
        return !stopping && gate == Gate.LISTEN && ActionService.instance != null
    }

    @SuppressLint("MissingPermission") // The setup screen starts this service only after microphone access is given.
    private fun openMic(): AudioRecord? {
        val twoSeconds = Hearing.SAMPLE_RATE.toInt() * 2 * 2
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Hearing.SAMPLE_RATE.toInt(),
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, twoSeconds)
        if (mic.state != AudioRecord.STATE_INITIALIZED) {
            mic.release()
            return null
        }
        ownSession = mic.audioSessionId
        recorder = mic
        mic.startRecording()
        return mic
    }

    private fun releaseMic() {
        recorder?.release()
        recorder = null
        ownSession = null
    }

    private fun checkRecordings(configs: List<AudioRecordingConfiguration>) {
        val sessions = configs.filter { it.clientAudioSource != HOTWORD_SOURCE }.map { it.clientAudioSessionId }
        otherAppRecording = othersRecording(sessions, ownSession)
        wakeWorker()
    }

    private fun checkLock() { unlocked = power.isInteractive && !keyguard.isKeyguardLocked }

    /** Waits for an event, or one second, because the end of a call sends no event on older phones. */
    private fun sleepUntilChange() {
        synchronized(change) { if (!stopping) change.wait(1000) }
        checkLock()
    }

    private fun wakeWorker() = synchronized(change) { change.notifyAll() }

    /** A beep, or a buzz when the phone is silent: short for "go ahead", long for "not understood". */
    private fun beep(tone: Int) {
        if (audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION) > 0) return playTone(tone)
        val length = if (tone == ToneGenerator.TONE_PROP_NACK) 250L else 40L
        // Marked as accessibility feedback, because Android drops ordinary buzzes in silent mode.
        getSystemService(Vibrator::class.java).vibrate(
            VibrationEffect.createOneShot(length, VibrationEffect.DEFAULT_AMPLITUDE),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY).build(),
        )
    }

    private fun playTone(tone: Int) = try {
        val tones = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
        tones.startTone(tone, 150)
        main.postDelayed({ tones.release() }, 400)
        Unit
    } catch (e: RuntimeException) {
        Unit // No sound is free right now.
    }

    /** Runs on the main thread and waits. False if it failed, for example because access was just switched off. */
    private fun onMain(action: () -> Boolean): Boolean = try {
        FutureTask(action).also { main.post(it) }.get()
    } catch (e: ExecutionException) {
        Log.w("HeadsUp", "Action failed", e.cause)
        false
    }

    private fun showStatus(status: String) {
        if (status == Companion.status) return
        // Locked, so a late update cannot bring the status back after Stop.
        synchronized(change) {
            if (stopping) return
            Companion.status = status
            notifications.notify(NOTIFICATION, notification(status))
        }
    }

    private fun notification(status: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 0, Intent(this, ListenService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Heads Up")
            .setContentText(status)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .apply { if (status == PAUSED_BANK) addAction(Notification.Action.Builder(null, "Turn off access", accessOff()).build()) }
            .build()
    }

    /** Some banks refuse to work while any app has Accessibility access. Only the user can turn it on again. */
    private fun accessOff() = PendingIntent.getService(this, 1, Intent(this, ListenService::class.java).setAction(ACTION_ACCESS_OFF),
        PendingIntent.FLAG_IMMUTABLE)

    private fun receiver(action: () -> Unit) = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = action()
    }

    companion object {
        /** What the service is doing now, or null while it is off. */
        @Volatile var status: String? = null
            private set
        /** What was heard last and what came of it, so a problem can be seen on the phone. */
        @Volatile var lastCommand: String? = null
            private set
        const val READY = "Say \"heads up\", then a command"
        private const val PAUSED_BANK = "Paused: a bank app is open"
        private const val ACTION_STOP = "stop"
        private const val ACTION_ACCESS_OFF = "access_off"
        private const val CHANNEL = "listening"
        private const val NOTIFICATION = 1
        private const val CHUNK = 1600
        private const val GESTURE_TIME = 450L
        private const val HOTWORD_SOURCE = 1999 // The phone's own assistant waiting for its wake phrase. It shares the microphone.

        fun start(context: Context) { context.startForegroundService(Intent(context, ListenService::class.java)) }
        fun stop(context: Context) { context.stopService(Intent(context, ListenService::class.java)) }
    }
}
