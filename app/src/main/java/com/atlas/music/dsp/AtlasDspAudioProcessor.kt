package com.atlas.music.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * ExoPlayer real-time float/16-bit PCM DSP processor executing the user's complete
 * studio rack in custom chain order without modifying ExoPlayer offload compatibility
 * or requiring microphone permissions:
 * - Multi-stage Parametric EQ + AutoEQ Headphone Calibration + Sound Check XY + Sub-Bass
 * - Automatic Anti-Clipping Preamp Headroom
 * - Bauer Acoustic Headphone Crossfeed
 * - Mid/Side Soundstage Width + L/R Balance
 * - Gated LUFS Loudness Normalization
 * - 4x Oversampled True-Peak Limiter
 * - 512-point Real-Time FFT Spectrum Telemetry
 */
class AtlasDspAudioProcessor : BaseAudioProcessor() {

    private data class CompiledSnapshot(
        val masterEnabled: Boolean,
        val config: StudioPresetConfig,
        val preampLinear: Double,
        val biquads: List<StereoBiquad>,
    )

    @Volatile private var pendingEnabled: Boolean = true
    @Volatile private var pendingConfig: StudioPresetConfig = StudioPresetConfig()
    @Volatile private var dirty: Boolean = true

    private var compiled = CompiledSnapshot(true, StudioPresetConfig(), 1.0, emptyList())
    private val crossfeed = HeadphoneCrossfeedProcessor()
    private val loudness = LoudnessNormalizerProcessor()
    private val limiter = TruePeakLimiterProcessor()

    private val workOut = DoubleArray(2)
    private val fftRing = FloatArray(SpectrumFft.FFT_SIZE)
    private var fftWriteIdx = 0
    private var framesSinceTelemetry = 0
    private var inPeakBlock = 1e-6
    private var outPeakBlock = 1e-6

    fun updateSettings(masterEnabled: Boolean, config: StudioPresetConfig) {
        pendingEnabled = masterEnabled
        pendingConfig = config
        dirty = true
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        crossfeed.configure(sr)
        loudness.configure(sr)
        limiter.configure(sr)
        dirty = true
        return inputAudioFormat
    }

    override fun isActive(): Boolean =
        inputAudioFormat != AudioFormat.NOT_SET && inputAudioFormat.channelCount in 1..2

    override fun onFlush() {
        compiled.biquads.forEach { it.reset() }
        crossfeed.reset()
        loudness.reset()
        limiter.reset()
        fftRing.fill(0f)
        fftWriteIdx = 0
        framesSinceTelemetry = 0
        inPeakBlock = 1e-6
        outPeakBlock = 1e-6
    }

    override fun onReset() {
        onFlush()
        DspTelemetryBus.publish(
            spectrum = FloatArray(SpectrumFft.BAR_COUNT),
            inputPeakDb = -60f,
            outputPeakDb = -60f,
            limiterGrDb = 0f,
            measuredLufs = -24f,
            sampleRateHz = 48000,
            channelCount = 2,
            active = false,
        )
    }

    private fun rebuildIfDirty() {
        if (!dirty) return
        dirty = false
        val enabled = pendingEnabled
        val cfg = pendingConfig
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        val specs = ParametricEqMath.buildFilterStack(cfg)
        val evaluated = ParametricEqMath.evaluateCurve(cfg, sr)
        val preampLin = 10.0.pow(evaluated.effectivePreampDb / 20.0)
        val newBiquads = specs.map { spec ->
            StereoBiquad(BiquadCoefficients.compute(spec.type, spec.frequencyHz, spec.gainDb, spec.q, sr))
        }
        compiled = CompiledSnapshot(enabled, cfg, preampLin, newBiquads)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        rebuildIfDirty()

        val channels = inputAudioFormat.channelCount
        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val byteLen = inputBuffer.remaining()
        val sampleBytes = if (isFloat) 4 else 2
        val frameCount = byteLen / (channels * sampleBytes)
        if (frameCount <= 0) return

        val outBuf = replaceOutputBuffer(frameCount * channels * sampleBytes).order(ByteOrder.LITTLE_ENDIAN)
        val snap = compiled
        val cfg = snap.config
        val masterOn = snap.masterEnabled
        val sr = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        val telemetryInterval = (sr / 26).coerceIn(512, 4096)

        for (frame in 0 until frameCount) {
            var l = readSample(inputBuffer, isFloat)
            var r = if (channels == 2) readSample(inputBuffer, isFloat) else l
            inPeakBlock = max(inPeakBlock, max(abs(l), abs(r)))

            if (masterOn) {
                for (stage in cfg.chainOrder) {
                    when (stage) {
                        DspStage.PARAMETRIC_EQ -> {
                            l *= snap.preampLinear
                            r *= snap.preampLinear
                            val bqs = snap.biquads
                            for (i in bqs.indices) {
                                val bq = bqs[i]
                                l = bq.processLeft(l)
                                r = bq.processRight(r)
                            }
                        }
                        DspStage.CROSSFEED -> {
                            if (cfg.crossfeedEnabled && channels == 2) {
                                crossfeed.process(l, r, cfg.crossfeedStrength, workOut)
                                l = workOut[0]
                                r = workOut[1]
                            }
                        }
                        DspStage.SOUNDSTAGE_BALANCE -> {
                            if (channels == 2 && (cfg.virtualizerStrength > 0 || abs(cfg.channelBalance) > 0.01f)) {
                                SoundstageBalanceProcessor.process(l, r, cfg.virtualizerStrength, cfg.channelBalance, workOut)
                                l = workOut[0]
                                r = workOut[1]
                            }
                        }
                        DspStage.LOUDNESS_NORM -> {
                            loudness.process(l, r, cfg.loudnessEnabled, cfg.targetLufs, workOut)
                            l = workOut[0]
                            r = workOut[1]
                        }
                        DspStage.TRUE_PEAK_LIMITER -> {
                            if (cfg.limiterEnabled) {
                                limiter.process(l, r, cfg.limiterCeilingDb, workOut)
                                l = workOut[0]
                                r = workOut[1]
                            }
                        }
                    }
                }
            } else {
                // Keep loudness metering live silently even during bypass
                loudness.process(l, r, enabled = false, targetLufs = cfg.targetLufs, workOut)
            }

            // Hard safety clip regardless of stage ordering so DAC never wraps
            val finalL = l.coerceIn(-1.0, 1.0)
            val finalR = r.coerceIn(-1.0, 1.0)
            outPeakBlock = max(outPeakBlock, max(abs(finalL), abs(finalR)))

            writeSample(outBuf, finalL, isFloat)
            if (channels == 2) writeSample(outBuf, finalR, isFloat)

            // Mono sum into circular FFT buffer for live Spectrum Analyzer
            fftRing[fftWriteIdx] = (0.5 * (finalL + finalR)).toFloat()
            fftWriteIdx = (fftWriteIdx + 1) % SpectrumFft.FFT_SIZE
            framesSinceTelemetry++
            if (framesSinceTelemetry >= telemetryInterval) {
                framesSinceTelemetry = 0
                emitTelemetry(sr, channels, masterOn)
            }
        }
        outBuf.flip()
    }

    private fun emitTelemetry(sampleRate: Int, channels: Int, active: Boolean) {
        val ordered = FloatArray(SpectrumFft.FFT_SIZE)
        val idx = fftWriteIdx
        for (i in 0 until SpectrumFft.FFT_SIZE) {
            ordered[i] = fftRing[(idx + i) % SpectrumFft.FFT_SIZE]
        }
        val bars = SpectrumFft.computeBars(ordered, sampleRate)
        val inDb = (20.0 * log10(max(inPeakBlock, 1e-6))).toFloat().coerceIn(-72f, 0f)
        val outDb = (20.0 * log10(max(outPeakBlock, 1e-6))).toFloat().coerceIn(-72f, 0f)
        inPeakBlock = 1e-6
        outPeakBlock = 1e-6
        DspTelemetryBus.publish(
            spectrum = bars,
            inputPeakDb = inDb,
            outputPeakDb = outDb,
            limiterGrDb = if (active && compiled.config.limiterEnabled) limiter.lastGainReductionDb else 0f,
            measuredLufs = loudness.measuredLufs,
            sampleRateHz = sampleRate,
            channelCount = channels,
            active = true,
        )
    }

    private fun readSample(buf: ByteBuffer, isFloat: Boolean): Double {
        return if (isFloat) {
            val f = buf.getFloat()
            if (f.isFinite()) f.toDouble() else 0.0
        } else {
            buf.getShort().toDouble() / 32768.0
        }
    }

    private fun writeSample(buf: ByteBuffer, sample: Double, isFloat: Boolean) {
        if (isFloat) {
            buf.putFloat(sample.toFloat())
        } else {
            val s = (sample * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            buf.putShort(s)
        }
    }
}
