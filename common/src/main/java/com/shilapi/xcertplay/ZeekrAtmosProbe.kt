package com.shilapi.xcertplay

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecList
import android.os.Build

/**
 * Zeekr: can this car play Dolby Atmos from an app? Report only (nothing is played).
 *
 * The 001 firmware has the Dolby Car Experience decoder (c2.dolby.dcx.decoder: ac3, eac3, eac3-joc), which decodes
 * to PCM 7.1.4 (dolby_dcx_config.xml). Atmos from CarPlay would also need a multichannel output to the car's
 * amplifier and the iPhone to send E-AC-3 JOC, which it does only to receivers that advertise it.
 */
internal object ZeekrAtmosProbe {
    private val MIMES = listOf("audio/eac3-joc", "audio/eac3", "audio/ac3", "audio/ac4")

    fun report(context: Context): String = buildString {
        val codecs = runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.filter { !it.isEncoder } }
            .getOrElse { appendLine("decoders: query failed ${it.javaClass.simpleName}"); emptyList() }
        for (mime in MIMES) {
            val names = codecs.filter { c -> c.supportedTypes.any { it.equals(mime, true) } }.map { it.name }
            appendLine("decoder $mime: ${names.ifEmpty { listOf("none") }.joinToString(",")}")
            for (name in names) {
                val info = codecs.first { it.name == name }
                runCatching {
                    val caps = info.getCapabilitiesForType(mime).audioCapabilities
                    appendLine("  $name maxChannels=${caps?.maxInputChannelCount} rates=${caps?.supportedSampleRates?.joinToString()}")
                }
            }
        }
        // Whether the app may open the Dolby decoder at all (vendor codecs can be restricted).
        runCatching {
            val codec = MediaCodec.createByCodecName("c2.dolby.dcx.decoder")
            appendLine("open c2.dolby.dcx.decoder: ok (${codec.codecInfo.name})")
            codec.release()
        }.onFailure { appendLine("open c2.dolby.dcx.decoder: ${it.javaClass.simpleName} ${it.message?.take(80)}") }

        val am = context.getSystemService(AudioManager::class.java)
        runCatching {
            for (d in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                appendLine("output type=${d.type} addr=${d.address} name=${d.productName} " +
                    "channels=${d.channelCounts.joinToString(",").ifEmpty { "any" }} " +
                    "masks=${d.channelMasks.joinToString(",") { "0x" + Integer.toHexString(it) }.ifEmpty { "any" }} " +
                    "encodings=${d.encodings.joinToString(",").ifEmpty { "any" }} " +
                    "rates=${d.sampleRates.joinToString(",").ifEmpty { "any" }}")
            }
        }.onFailure { appendLine("outputs: ${it.javaClass.simpleName}") }

        val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        fun direct(label: String, encoding: Int, mask: Int) = runCatching {
            val f = AudioFormat.Builder().setEncoding(encoding).setSampleRate(48000).setChannelMask(mask).build()
            appendLine("direct $label: ${AudioTrack.isDirectPlaybackSupported(f, media)}")
        }.onFailure { appendLine("direct $label: ${it.javaClass.simpleName}") }
        direct("E-AC-3 JOC", AudioFormat.ENCODING_E_AC3_JOC, AudioFormat.CHANNEL_OUT_STEREO)
        direct("E-AC-3", AudioFormat.ENCODING_E_AC3, AudioFormat.CHANNEL_OUT_STEREO)
        val pcm714 = if (Build.VERSION.SDK_INT >= 32) AudioFormat.CHANNEL_OUT_7POINT1POINT4 else 0
        if (pcm714 != 0) direct("PCM 7.1.4", AudioFormat.ENCODING_PCM_16BIT, pcm714)
        direct("PCM 7.1", AudioFormat.ENCODING_PCM_16BIT, AudioFormat.CHANNEL_OUT_7POINT1_SURROUND)
        direct("PCM 5.1", AudioFormat.ENCODING_PCM_16BIT, AudioFormat.CHANNEL_OUT_5POINT1)

        // A mixed (not direct) 7.1.4 track: built and released at once, never played.
        if (pcm714 != 0) runCatching {
            val f = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48000)
                .setChannelMask(pcm714).build()
            val size = AudioTrack.getMinBufferSize(48000, pcm714, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
            val t = AudioTrack.Builder().setAudioAttributes(media).setAudioFormat(f).setBufferSizeInBytes(size).build()
            appendLine("track PCM 7.1.4: state=${t.state} channels=${t.channelCount} routed=${t.routedDevice?.let { "${it.type}/${it.address}" }}")
            t.release()
        }.onFailure { appendLine("track PCM 7.1.4: ${it.javaClass.simpleName} ${it.message?.take(80)}") }
    }
}
