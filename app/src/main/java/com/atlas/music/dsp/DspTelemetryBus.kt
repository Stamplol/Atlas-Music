package com.atlas.music.dsp

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Real-time DSP & FFT telemetry pushed from ExoPlayer's audio processor at ~25 Hz. */
data class DspTelemetry(
    val spectrumBars: List<Float> = List(SpectrumFft.BAR_COUNT) { 0f },
    val avgSpectrumBars: List<Float> = List(SpectrumFft.BAR_COUNT) { 0f },
    val inputPeakDb: Float = -60f,
    val outputPeakDb: Float = -60f,
    val limiterGrDb: Float = 0f,
    val measuredLufs: Float = -24f,
    val sampleRateHz: Int = 48000,
    val channelCount: Int = 2,
    val active: Boolean = false,
)

object DspTelemetryBus {
    private val _telemetry = MutableStateFlow(DspTelemetry())
    val telemetry: StateFlow<DspTelemetry> = _telemetry.asStateFlow()

    private val avgBars = FloatArray(SpectrumFft.BAR_COUNT)
    private var samplesCaptured = 0

    fun publish(
        spectrum: FloatArray,
        inputPeakDb: Float,
        outputPeakDb: Float,
        limiterGrDb: Float,
        measuredLufs: Float,
        sampleRateHz: Int,
        channelCount: Int,
        active: Boolean,
    ) {
        val alpha = if (samplesCaptured < 20) 0.15f else 0.04f
        samplesCaptured++
        for (i in avgBars.indices) {
            val s = spectrum.getOrElse(i) { 0f }
            avgBars[i] = avgBars[i] * (1f - alpha) + s * alpha
        }
        _telemetry.value = DspTelemetry(
            spectrumBars = spectrum.toList(),
            avgSpectrumBars = avgBars.toList(),
            inputPeakDb = inputPeakDb,
            outputPeakDb = outputPeakDb,
            limiterGrDb = limiterGrDb,
            measuredLufs = measuredLufs,
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
            active = active,
        )
    }

    fun resetAverages() {
        avgBars.fill(0f)
        samplesCaptured = 0
    }
}
