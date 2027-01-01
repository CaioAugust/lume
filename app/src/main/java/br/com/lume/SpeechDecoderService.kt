package br.com.lume

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.SystemClock
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A fault inside the native decoder must never close the launcher or its microphone. */
class SpeechDecoderService : Service() {
    private val model: Model by lazy { OfflineVoice.model(this) }
    private val nativeLock = Any()
    private val binder: ISpeechDecoder.Stub = object : ISpeechDecoder.Stub() {
        override fun prepare() {
            synchronized(nativeLock) { model }
        }

        override fun transcribe(clip: ByteArray): String = synchronized(nativeLock) {
            if (clip.size > 800_000) return@synchronized ""
            OfflineVoice.transcribe(model, clip)
        }

        override fun openTranscript(): ITranscript = synchronized(nativeLock) {
            Transcript(Recognizer(model, 16_000f))
        }
    }

    override fun onBind(intent: Intent): IBinder = binder

    private inner class Transcript(private var decoder: Recognizer?) : ITranscript.Stub() {
        override fun accept(block: ByteArray, progress: Boolean): String = synchronized(nativeLock) {
            val recognizer = decoder ?: return@synchronized ""
            if (block.size > 6400) return@synchronized ""
            when {
                recognizer.acceptWaveForm(block, block.size) -> recognizer.result
                progress -> recognizer.partialResult
                else -> ""
            }
        }
        override fun finalResult(): String = synchronized(nativeLock) { decoder?.finalResult.orEmpty() }

        override fun close() = synchronized(nativeLock) {
            decoder?.close()
            decoder = null
        }
    }
}

/** Shared connection. Only background audio workers wait for or call the decoder. */
object SpeechDecoder {
    @Volatile private var remote: ISpeechDecoder? = null
    @Volatile private var wakeRetryAt = 0L
    private var connection: ServiceConnection? = null
    private var connecting: CountDownLatch = CountDownLatch(1)

    private fun connect(context: Context): ISpeechDecoder? {
        remote?.let { return it }
        val app = context.applicationContext
        val ready = synchronized(this) {
            if (connection == null) {
                val client = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName, service: IBinder) {
                        synchronized(SpeechDecoder) {
                            remote = ISpeechDecoder.Stub.asInterface(service)
                            connecting.countDown()
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName) {
                        synchronized(SpeechDecoder) {
                            remote = null
                            connecting.countDown()
                            connecting = CountDownLatch(1)
                            wakeRetryAt = SystemClock.elapsedRealtime() + 20_000
                        }
                    }

                    override fun onBindingDied(name: ComponentName) = remove()
                    override fun onNullBinding(name: ComponentName) = remove()

                    private fun remove() {
                        synchronized(SpeechDecoder) {
                            if (connection !== this) return
                            app.unbindService(this)
                            connection = null
                            remote = null
                            connecting.countDown()
                            connecting = CountDownLatch(1)
                        }
                    }
                }
                if (app.bindService(Intent(app, SpeechDecoderService::class.java), client, Context.BIND_AUTO_CREATE)) {
                    connection = client
                } else return null
            }
            connecting
        }
        ready.await(1500, TimeUnit.MILLISECONDS)
        return remote
    }

    fun prepare(context: Context) {
        runCatching { connect(context)?.prepare() }
    }

    fun transcribe(context: Context, clip: ByteArray): String =
        runCatching { connect(context)?.transcribe(clip).orEmpty() }.getOrDefault("")

    fun openTranscript(context: Context): ITranscript? =
        runCatching { connect(context)?.openTranscript() }.getOrNull()
}
