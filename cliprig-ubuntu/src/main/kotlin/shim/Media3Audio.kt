@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package androidx.media3.common.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

interface AudioProcessor {
    class AudioFormat(@JvmField val sampleRate: Int, @JvmField val channelCount: Int, @JvmField val encoding: Int) {
        @JvmField val bytesPerFrame = channelCount * 2
        companion object { @JvmField val NOT_SET = AudioFormat(-1, -1, -1) }
    }
}

abstract class BaseAudioProcessor : AudioProcessor {
    @JvmField protected var inputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var out: ByteBuffer = ByteBuffer.allocate(0)
    protected abstract fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat
    abstract fun queueInput(input: ByteBuffer)
    protected open fun onFlush() {}
    protected open fun onReset() {}
    protected fun replaceOutputBuffer(n: Int): ByteBuffer { out = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN); return out }

    /** Runs a whole piece of sound through at once. */
    fun run(pcm: ByteArray, f: AudioProcessor.AudioFormat): ByteArray {
        onConfigure(f); inputAudioFormat = f; onFlush()
        queueInput(ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN))
        return ByteArray(out.remaining()).also { out.get(it) }
    }
}

class ChannelMixingMatrix private constructor(val gain: Float) {
    fun scaleBy(v: Float) = ChannelMixingMatrix(gain * v)
    companion object { @JvmStatic fun create(i: Int, o: Int) = ChannelMixingMatrix(1f) }
}

class ChannelMixingAudioProcessor : BaseAudioProcessor() {
    private var gain = 1f
    fun putChannelMixingMatrix(m: ChannelMixingMatrix) { gain = m.gain }
    override fun onConfigure(f: AudioProcessor.AudioFormat) = f
    override fun queueInput(input: ByteBuffer) {
        val o = replaceOutputBuffer(input.remaining())
        while (input.remaining() >= 2) o.putShort((input.short * gain).toInt().coerceIn(-32768, 32767).toShort())
        o.flip()
    }
}

interface SpeedProvider { fun getSpeed(timeUs: Long): Float; fun getNextSpeedChangeTimeUs(timeUs: Long): Long }
/** ffmpeg already read the sound at this speed, so it passes through. */
class SpeedChangingAudioProcessor(val speed: SpeedProvider) : AudioProcessor
