package br.com.lume

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.MicrophoneInfo
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect

// Read only this recorder after the route has settled. Never log sample data,
// hardware identifiers or microphone addresses. Missing HAL data stays unknown.
internal interface DiagnosableInput {
    fun report(context: Context): MicReport
}

internal data class MicReport(
    val mode: Int,
    val route: String,
    val signal: String,
    val internal: Int?,
    val active: Int?,
    val mapping: String,
    val echo: String,
    val direction: String,
    val zoom: String
)

internal class MicRequests(val mode: Int) {
    private var direction: Boolean? = null
    private var zoom: Boolean? = null
    private var available: Boolean? = null
    private var enableStatus: Int? = null

    fun configure(mic: AudioRecord): AcousticEchoCanceler? {
        if (mode == 0) return null
        direction = runCatching {
            mic.setPreferredMicrophoneDirection(android.media.MicrophoneDirection.MIC_DIRECTION_TOWARDS_USER)
        }.getOrNull()
        if (direction == true) zoom = runCatching {
            mic.setPreferredMicrophoneFieldDimension(if (mode == 2) .65f else .3f)
        }.getOrNull()
        available = runCatching { AcousticEchoCanceler.isAvailable() }.getOrNull()
        if (available != true) return null
        val effect = runCatching { AcousticEchoCanceler.create(mic.audioSessionId) }.getOrNull()
        if (effect != null) enableStatus = runCatching { effect.setEnabled(true) }.getOrNull()
        return effect
    }

    fun snapshot(context: Context, mic: AudioRecord, effect: AcousticEchoCanceler?): MicReport {
        val builtIn = AudioDeviceInfo.TYPE_BUILTIN_MIC
        val internal = runCatching {
            context.getSystemService(AudioManager::class.java).microphones.count { it.type == builtIn }
        }.getOrNull()
        val microphones = runCatching { mic.activeMicrophones }.getOrNull()
        val active = microphones?.takeIf { it.isNotEmpty() }?.count { it.type == builtIn }
        // Some Android 11 HALs expose a logical active input but return an
        // empty or incomplete inventory. Never show ratios such as 1/0.
        val total = internal?.takeIf { it > 0 && (active == null || it >= active) }
        val mapping = microphones.orEmpty().flatMap { it.channelMapping }.map {
            when (it.second) {
                MicrophoneInfo.CHANNEL_MAPPING_PROCESSED -> "processado"
                MicrophoneInfo.CHANNEL_MAPPING_DIRECT -> "direto"
                else -> "desconhecido"
            }
        }.distinct().joinToString(" + ").ifEmpty { "sem mapa" }
        val routed = runCatching { mic.routedDevice?.type }.getOrNull()
        val route = when (routed) {
            builtIn -> "Interna"
            null -> "Sem rota"
            else -> "Outra entrada"
        }
        val source = if (mic.audioSource == MediaRecorder.AudioSource.VOICE_RECOGNITION) "Voz" else "Mic"
        val config = runCatching { mic.activeRecordingConfiguration }.getOrNull()
        val signal = if (config?.isClientSilenced == true) "Silenciada pelo Android"
            else "$source · " + mic.channelCount + " canal · " + mic.sampleRate + " Hz"
        val enabled = runCatching { effect?.enabled }.getOrNull()
        val control = runCatching { effect?.hasControl() }.getOrNull()
        val echo = when {
            mode == 0 -> "Sem pedido do Lume"
            enabled == true && control == true -> "Ativo · controle do Lume"
            enabled == true -> "Ativo · sem controle local"
            available == false -> "API indisponível"
            available == true && effect == null -> "Falha ao criar"
            enableStatus != null && enableStatus != AudioEffect.SUCCESS -> "Ativação recusada"
            enabled == false -> "Inativo na sessão"
            else -> "Sem confirmação"
        }
        fun status(value: Boolean?, asked: Boolean) = when {
            !asked -> "Sem pedido"
            value == true -> "Aceito"
            value == false -> "Recusado"
            else -> "Sem confirmação"
        }
        return MicReport(mode,route,signal,total,active,mapping,echo,
            status(direction,mode != 0),status(zoom,direction == true))
    }
}
