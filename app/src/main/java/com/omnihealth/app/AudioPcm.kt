package com.omnihealth.app

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor

/** Decodes a captured AAC memo to normalized, mono 16 kHz samples. */
internal suspend fun decodeMemo(file: File): FloatArray {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(file.absolutePath)
        var track = -1
        var sourceFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) { track = i; sourceFormat = format; break }
        }
        require(track >= 0 && sourceFormat != null) { "录音中没有可解码的音轨" }
        extractor.selectTrack(track)
        val mime = sourceFormat.getString(MediaFormat.KEY_MIME)!!
        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(sourceFormat, null, null, 0)
        codec.start()

        var sampleRate = sourceFormat.getIntegerOr(MediaFormat.KEY_SAMPLE_RATE, 44100)
        var channels = sourceFormat.getIntegerOr(MediaFormat.KEY_CHANNEL_COUNT, 1).coerceAtLeast(1)
        var encoding = AudioFormat.ENCODING_PCM_16BIT
        val pcm = FloatSamples(44100 * 61)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var inputEosPts = 0L
        var framesSeen = 0L

        while (!outputDone && framesSeen < sampleRate.toLong() * 61L) {
            currentCoroutineContext().ensureActive()
            if (!inputDone) {
                val index = codec.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    val input = codec.getInputBuffer(index) ?: error("AAC 解码器输入缓冲区不可用")
                    input.clear()
                    val size = extractor.readSampleData(input, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(index, 0, 0, inputEosPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        val pts = extractor.sampleTime.coerceAtLeast(0L)
                        inputEosPts = pts
                        codec.queueInputBuffer(index, 0, size, pts, 0)
                        extractor.advance()
                    }
                }
            }

            when (val index = codec.dequeueOutputBuffer(info, 10_000)) {
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val out = codec.outputFormat
                    sampleRate = out.getIntegerOr(MediaFormat.KEY_SAMPLE_RATE, sampleRate).coerceAtLeast(1)
                    channels = out.getIntegerOr(MediaFormat.KEY_CHANNEL_COUNT, channels).coerceAtLeast(1)
                    encoding = out.getIntegerOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                }
                MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                else -> if (index >= 0) {
                    try {
                        val buffer = codec.getOutputBuffer(index)
                        if (buffer != null && info.size > 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val frames = info.size / (bytesPerSample(encoding) * channels)
                            val frameLimit = (sampleRate.toLong() * 61L - framesSeen).coerceAtLeast(0L).coerceAtMost(frames.toLong()).toInt()
                            pcm.appendMono(buffer.slice().order(ByteOrder.LITTLE_ENDIAN), frameLimit, channels, encoding)
                            framesSeen += frameLimit
                        }
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    } finally {
                        codec.releaseOutputBuffer(index, false)
                    }
                }
            }
        }
        require(pcm.size > 0) { "录音没有解码出音频" }
        currentCoroutineContext().ensureActive()
        return resampleLinear(pcm.toArray(), sampleRate, 16_000)
    } finally {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor.release() }
    }
}

private fun MediaFormat.getIntegerOr(key: String, default: Int): Int =
    if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default

private fun bytesPerSample(encoding: Int): Int = when (encoding) {
    AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
    AudioFormat.ENCODING_PCM_8BIT -> 1
    AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
    else -> 2
}

private class FloatSamples(initialCapacity: Int) {
    private var data = FloatArray(initialCapacity.coerceAtLeast(1))
    var size: Int = 0
        private set

    fun appendMono(buffer: ByteBuffer, frames: Int, channels: Int, encoding: Int) {
        ensure(size + frames)
        repeat(frames) {
            var sum = 0.0
            repeat(channels) { sum += readSample(buffer, encoding) }
            data[size++] = (sum / channels).toFloat().coerceIn(-1f, 1f)
        }
    }

    fun toArray(): FloatArray = data.copyOf(size)

    private fun ensure(required: Int) {
        if (required > data.size) data = data.copyOf(maxOf(required, data.size + data.size / 2))
    }
}

private fun readSample(buffer: ByteBuffer, encoding: Int): Double = when (encoding) {
    AudioFormat.ENCODING_PCM_FLOAT -> buffer.float.toDouble().coerceIn(-1.0, 1.0)
    AudioFormat.ENCODING_PCM_8BIT -> ((buffer.get().toInt() and 0xff) - 128) / 128.0
    AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
        var value = (buffer.get().toInt() and 0xff) or
            ((buffer.get().toInt() and 0xff) shl 8) or ((buffer.get().toInt() and 0xff) shl 16)
        if (value and 0x800000 != 0) value = value or -0x1000000
        value / 8388608.0
    }
    AudioFormat.ENCODING_PCM_32BIT -> buffer.int / 2147483648.0
    else -> buffer.short / 32768.0
}

private fun resampleLinear(input: FloatArray, inputRate: Int, outputRate: Int): FloatArray {
    if (inputRate == outputRate) return input
    val outputSize = ((input.size.toLong() * outputRate + inputRate / 2) / inputRate).coerceAtMost(16_000L * 61L).toInt()
    return FloatArray(outputSize) { i ->
        val position = i.toDouble() * inputRate / outputRate
        val left = floor(position).toInt().coerceAtMost(input.lastIndex)
        val right = (left + 1).coerceAtMost(input.lastIndex)
        val fraction = (position - left).toFloat()
        input[left] + (input[right] - input[left]) * fraction
    }
}
