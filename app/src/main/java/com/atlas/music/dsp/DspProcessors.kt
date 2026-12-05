package com.atlas.music.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Bauer / Chu-Moy inspired stereo headphone crossfeed:
 * Simulates acoustic pinna/head-shadow bleed (~700 Hz LPF + ~260 µs interaural delay)
 * so hard-panned stereo instruments sit naturally in front of the listener.
 */
class HeadphoneCrossfeedProcessor(private var sampleRate: Int = 48000) {

    private var delaySamples = 12
    private var ringL = DoubleArray(64)
    private var ringR = DoubleArray(64)
    private var writeIdx = 0
    private var lpAlpha = 0.1
    private var lpStateL = 0.0
    private var lpStateR = 0.0

    init {
        configure(sampleRate)
    }

    fun configure(sr: Int) {
        sampleRate = sr.coerceAtLeast(8000)
        delaySamples = (sampleRate * 0.00026).toInt().coerceIn(2, 48)
        val cap = delaySamples + 8
        if (ringL.size != cap) {
            ringL = DoubleArray(cap)
            ringR = DoubleArray(cap)
        }
        writeIdx = 0
        // 1st-order low-pass at 700 Hz for contralateral head-shadow rolloff
        lpAlpha = 1.0 - exp(-2.0 * PI * 700.0 / sampleRate.toDouble())
        lpStateL = 0.0
        lpStateR = 0.0
    }

    fun reset() {
        ringL.fill(0.0)
        ringR.fill(0.0)
        writeIdx = 0
        lpStateL = 0.0
        lpStateR = 0.0
    }

    /** Process one stereo sample in-place ([out]: index 0 = L, 1 = R). */
    fun process(inL: Double, inR: Double, strengthPercent: Int, out: DoubleArray) {
        val norm = (strengthPercent.coerceIn(0, 100) / 100.0) * 0.42
        if (norm <= 0.001) {
            out[0] = inL
            out[1] = inR
            return
        }
        val cap = ringL.size
        val readIdx = (writeIdx - delaySamples + cap) % cap
        val delL = ringL[readIdx]
        val delR = ringR[readIdx]
        ringL[writeIdx] = inL
        ringR[writeIdx] = inR
        writeIdx = (writeIdx + 1) % cap

        lpStateL += lpAlpha * (delL - lpStateL)
        lpStateR += lpAlpha * (delR - lpStateR)

        // Energy-preserving crossfeed sum (slightly trims direct center summation at higher wet)
        val directGain = 1.0 / (1.0 + norm * 0.5)
        val feedGain = norm * directGain
        out[0] = inL * directGain + lpStateR * feedGain
        out[1] = inR * directGain + lpStateL * feedGain
    }
}

/** Mid/Side soundstage width & dB channel balance processor. */
object SoundstageBalanceProcessor {

    fun process(inL: Double, inR: Double, widthPercent: Int, balance: Float, out: DoubleArray) {
        var l = inL
        var r = inR
        val width = widthPercent.coerceIn(0, 100) / 100.0
        if (width > 0.005) {
            val mid = (inL + inR) * 0.5
            val side = (inL - inR) * 0.5 * (1.0 + width * 0.72)
            val norm = 1.0 / (1.0 + width * 0.16)
            l = (mid + side) * norm
            r = (mid - side) * norm
        }
        val b = balance.coerceIn(-1f, 1f).toDouble()
        if (abs(b) > 0.01) {
            val leftGain = if (b > 0.0) 10.0.pow((-b * 18.0) / 20.0) else 1.0
            val rightGain = if (b < 0.0) 10.0.pow((b * 18.0) / 20.0) else 1.0
            l *= leftGain
            r *= rightGain
        }
        out[0] = l
        out[1] = r
    }
}

/**
 * Modern ReplayGain-style real-time gated loudness normalizer targeting LUFS.
 * Smooths gain lazily over short-term blocks so quiet passages do not breathe
 * and tracks stay consistent around [targetLufs] (-18 .. -8 LUFS).
 */
class LoudnessNormalizerProcessor(private var sampleRate: Int = 48000) {

    private var meanSquare = 1e-4
    private var currentGain = 1.0
    private var alphaEnv = 0.0005
    private var alphaGain = 0.0002
    @Volatile var measuredLufs: Float = -24f
        private set

    init {
        configure(sampleRate)
    }

    fun configure(sr: Int) {
        sampleRate = sr.coerceAtLeast(8000)
        // ~400 ms RMS envelope, ~1.2 s AGC glide
        alphaEnv = 1.0 - exp(-1.0 / (sampleRate * 0.40))
        alphaGain = 1.0 - exp(-1.0 / (sampleRate * 1.20))
    }

    fun reset() {
        meanSquare = 1e-4
        currentGain = 1.0
        measuredLufs = -24f
    }

    fun process(inL: Double, inR: Double, enabled: Boolean, targetLufs: Float, out: DoubleArray) {
        val sq = 0.5 * (inL * inL + inR * inR)
        meanSquare += alphaEnv * (sq - meanSquare)
        val rawLufs = (-0.691 + 10.0 * log10(max(meanSquare, 1e-9))).toFloat().coerceIn(-70f, 0f)
        measuredLufs = rawLufs

        if (!enabled) {
            currentGain = 1.0
            out[0] = inL
            out[1] = inR
            return
        }

        // Gate below -50 LUFS so inter-track silence does not lift noise floor
        val desiredGain = if (rawLufs > -50f) {
            val deltaDb = (targetLufs.coerceIn(-22f, -8f) - rawLufs).coerceIn(-12f, 8.5f)
            10.0.pow(deltaDb / 20.0)
        } else {
            currentGain
        }
        currentGain += alphaGain * (desiredGain - currentGain)
        out[0] = inL * currentGain
        out[1] = inR * currentGain
    }
}

/**
 * 4x oversampled cubic-interpolated True-Peak Brickwall Limiter (`dBTP` ceiling)
 * with fast attack (0.2 ms) and smooth release (50 ms) eliminating inter-sample clipping.
 */
class TruePeakLimiterProcessor(private var sampleRate: Int = 48000) {

    private var attackCoeff = 0.5
    private var releaseCoeff = 0.999
    private var env = 0.0
    private var prevL1 = 0.0; private var prevL2 = 0.0; private var prevL3 = 0.0
    private var prevR1 = 0.0; private var prevR2 = 0.0; private var prevR3 = 0.0

    @Volatile var lastGainReductionDb: Float = 0f
        private set

    init {
        configure(sampleRate)
    }

    fun configure(sr: Int) {
        sampleRate = sr.coerceAtLeast(8000)
        attackCoeff = 1.0 - exp(-1.0 / (sampleRate * 0.0002))
        releaseCoeff = 1.0 - exp(-1.0 / (sampleRate * 0.050))
        reset()
    }

    fun reset() {
        env = 0.0
        prevL1 = 0.0; prevL2 = 0.0; prevL3 = 0.0
        prevR1 = 0.0; prevR2 = 0.0; prevR3 = 0.0
        lastGainReductionDb = 0f
    }

    private fun cubicPeak(s0: Double, s1: Double, s2: Double, s3: Double): Double {
        var maxP = max(abs(s1), abs(s2))
        // Evaluate midpoint (t = 0.5) & quarter points via Catmull-Rom spline for 4x true-peak estimate
        val c0 = s1
        val c1 = 0.5 * (s2 - s0)
        val c2 = s0 - 2.5 * s1 + 2.0 * s2 - 0.5 * s3
        val c3 = -0.5 * s0 + 1.5 * s1 - 1.5 * s2 + 0.5 * s3
        for (t in doubleArrayOf(0.25, 0.5, 0.75)) {
            val v = ((c3 * t + c2) * t + c1) * t + c0
            maxP = max(maxP, abs(v))
        }
        return maxP
    }

    fun process(inL: Double, inR: Double, ceilingDb: Float, out: DoubleArray) {
        val tpL = cubicPeak(prevL3, prevL2, prevL1, inL)
        val tpR = cubicPeak(prevR3, prevR2, prevR1, inR)
        prevL3 = prevL2; prevL2 = prevL1; prevL1 = inL
        prevR3 = prevR2; prevR2 = prevR1; prevR1 = inR

        val peak = max(tpL, tpR)
        val ceilingLin = 10.0.pow(ceilingDb.coerceIn(-6.0f, -0.1f) / 20.0)
        val neededAtten = if (peak > ceilingLin && peak > 1e-9) ceilingLin / peak else 1.0
        val targetLoss = 1.0 - neededAtten

        env = if (targetLoss > env) {
            env + attackCoeff * (targetLoss - env)
        } else {
            env + releaseCoeff * (targetLoss - env)
        }
        val gain = (1.0 - env).coerceIn(0.05, 1.0)
        lastGainReductionDb = if (gain < 0.999) (20.0 * log10(gain)).toFloat() else 0f

        out[0] = (inL * gain).coerceIn(-ceilingLin, ceilingLin)
        out[1] = (inR * gain).coerceIn(-ceilingLin, ceilingLin)
    }
}
