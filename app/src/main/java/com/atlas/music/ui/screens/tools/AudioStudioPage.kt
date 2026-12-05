package com.atlas.music.ui.screens.tools

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atlas.music.dsp.AorBSlot
import com.atlas.music.dsp.AudioStudioPresets
import com.atlas.music.dsp.DspTelemetryBus
import com.atlas.music.dsp.ParametricBand
import com.atlas.music.dsp.ParametricEqMath
import com.atlas.music.dsp.ParametricFilterType
import com.atlas.music.dsp.SpectralSuggestion
import com.atlas.music.dsp.SpectrumFft
import com.atlas.music.playback.AtlasPlaybackService
import com.atlas.music.ui.viewmodel.ToolsUiState
import com.atlas.music.ui.viewmodel.ToolsViewModel
import com.atlas.music.util.HeadphoneProfiles
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioStudioPage(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    outputLabel: String,
    onShowOutputPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = state.settings
    val cfg = s.activeStudioConfig
    val telemetry by DspTelemetryBus.telemetry.collectAsState()
    val activeOutput by AtlasPlaybackService.ActiveOutput.collectAsState()

    var showHeadphoneSheet by remember { mutableStateOf(false) }
    var showImportExport by remember { mutableStateOf(false) }
    var showSoundCheckXy by remember { mutableStateOf(false) }
    var showSpectrumBars by remember { mutableStateOf(true) }
    var suggestion by remember { mutableStateOf<SpectralSuggestion?>(null) }

    var selectedBandId by remember(cfg.parametricBands) {
        mutableStateOf(cfg.parametricBands.firstOrNull()?.id)
    }
    val selectedBand = cfg.parametricBands.firstOrNull { it.id == selectedBandId }
        ?: cfg.parametricBands.firstOrNull()

    val evaluatedCurve = remember(cfg, telemetry.sampleRateHz) {
        ParametricEqMath.evaluateCurve(cfg, telemetry.sampleRateHz)
    }
    val selectedBuiltin = remember(cfg.headphoneProfileId) { HeadphoneProfiles.byId(cfg.headphoneProfileId) }
    val activeHpId = cfg.customHeadphone?.id ?: cfg.headphoneProfileId
    val activeHpName = cfg.customHeadphone?.name ?: selectedBuiltin?.displayName
    val activeHpSummary = cfg.customHeadphone?.source ?: selectedBuiltin?.summary
    val activePreset = AudioStudioPresets.matchingName(cfg.parametricBands)
    val savedForCurrentOutput = s.deviceProfiles.containsKey(activeOutput.key)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ---------- BOX 1: MASTER RACK (A/B COMPARE + PER-OUTPUT PROFILE + IMPORT/EXPORT) ----------
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioHeader(
                    "SOUND ENGINE",
                    trailing = if (!s.equalizerEnabled) "bypassed (raw)" else "${telemetry.sampleRateHz / 1000}kHz PCM · Slot ${s.studioActiveSlot.name}",
                )

                // A / B / Bypass Instant Switcher
                val modeIndex = when {
                    !s.equalizerEnabled -> 2
                    s.studioActiveSlot == AorBSlot.B -> 1
                    else -> 0
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = modeIndex == 0,
                        onClick = { viewModel.switchAbSlot(AorBSlot.A) },
                        shape = SegmentedButtonDefaults.itemShape(0, 3),
                        label = { Text("Slot A", maxLines = 1) },
                    )
                    SegmentedButton(
                        selected = modeIndex == 1,
                        onClick = { viewModel.switchAbSlot(AorBSlot.B) },
                        shape = SegmentedButtonDefaults.itemShape(1, 3),
                        label = { Text("Slot B", maxLines = 1) },
                    )
                    SegmentedButton(
                        selected = modeIndex == 2,
                        onClick = { viewModel.setEqualizerEnabled(false) },
                        shape = SegmentedButtonDefaults.itemShape(2, 3),
                        label = { Text("Bypass", maxLines = 1) },
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = viewModel::copyActiveSlotToOther,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            if (s.studioActiveSlot == AorBSlot.A) "Copy A -> B" else "Copy B -> A",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    OutlinedButton(
                        onClick = { showImportExport = true },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.ImportExport, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Import / Export",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))

                // Per-Output Device Routing & Profile Link
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            activeOutput.label.ifBlank { outputLabel },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (savedForCurrentOutput) "Custom profile saved for this output"
                            else "Using active studio profile",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (savedForCurrentOutput) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onShowOutputPicker) { Text("Switch") }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = s.perOutputProfilesEnabled,
                        onClick = { viewModel.setPerOutputProfiles(!s.perOutputProfilesEnabled) },
                        label = { Text("Auto-switch output", maxLines = 1, softWrap = false) },
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { viewModel.saveStudioForCurrentOutput(activeOutput.key, activeOutput.label) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Text(if (savedForCurrentOutput) "Update saved" else "Save to device", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // ---------- BOX 2: PARAMETRIC EQ + LIVE FFT SPECTRUM + AUTOEQ ----------
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioHeader(
                    "PARAMETRIC EQ & ANALYZER",
                    trailing = buildString {
                        append("trim ${"%+.1f".format(evaluatedCurve.effectivePreampDb)} dB")
                        if (telemetry.active) {
                            append(" · ${"%.1f".format(telemetry.measuredLufs)} LUFS")
                        }
                    },
                )

                ParametricSpectrumGraph(
                    evaluated = evaluatedCurve,
                    bands = cfg.parametricBands,
                    selectedBandId = selectedBand?.id,
                    spectrumBars = telemetry.spectrumBars,
                    showSpectrum = showSpectrumBars,
                    enabled = s.equalizerEnabled,
                    hasHeadphoneProfile = activeHpName != null,
                    onSelectBand = { id -> selectedBandId = id },
                    onMoveBand = viewModel::updateParametricBand,
                )

                // Spectrum Controls & Live Mix Suggestion
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = showSpectrumBars,
                        onClick = { showSpectrumBars = !showSpectrumBars },
                        leadingIcon = { Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Spectrum") },
                    )
                    FilterChip(
                        selected = suggestion != null,
                        onClick = {
                            suggestion = if (suggestion != null) null
                            else SpectrumFft.suggestCorrectiveEq(telemetry.avgSpectrumBars.toFloatArray())
                        },
                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Analyze & Suggest EQ") },
                    )
                }

                AnimatedVisibility(visible = suggestion != null) {
                    suggestion?.let { sug ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.11f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(sug.diagnosis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (sug.suggestedBands.isNotEmpty()) {
                                    Button(onClick = {
                                        viewModel.applySpectralSuggestion(sug)
                                        suggestion = null
                                    }) {
                                        val count = sug.suggestedBands.size
                                        Text("Apply $count ${if (count == 1) "band" else "bands"}")
                                    }
                                }
                                TextButton(onClick = { suggestion = null }) { Text("Dismiss") }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                // Unlimited Parametric Band Rail
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Bands (${cfg.parametricBands.size}) · drag dots or pick below",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::addParametricBand) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add band")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    cfg.parametricBands.forEachIndexed { idx, band ->
                        val freqLabel = if (band.frequencyHz >= 1000f) "${"%.1f".format(band.frequencyHz / 1000f)}k" else "${band.frequencyHz.toInt()}"
                        val isSel = band.id == selectedBand?.id
                        FilterChip(
                            selected = isSel,
                            onClick = { selectedBandId = band.id },
                            label = {
                                Text(
                                    "B${idx + 1} ${band.type.apoCode} $freqLabel (${"%+.1f".format(band.gainDb)})",
                                    maxLines = 1,
                                )
                            },
                        )
                    }
                }

                selectedBand?.let { band ->
                    ParametricBandEditor(
                        band = band,
                        canDelete = cfg.parametricBands.size > 1,
                        onUpdate = viewModel::updateParametricBand,
                        onDelete = {
                            val remaining = cfg.parametricBands.firstOrNull { it.id != band.id }
                            selectedBandId = remaining?.id
                            viewModel.removeParametricBand(band.id)
                        },
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                // Headphone AutoEQ Selector Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f))
                        .clickable { showHeadphoneSheet = true }
                        .padding(12.dp),
                ) {
                    Icon(
                        Icons.Filled.Headphones,
                        contentDescription = null,
                        tint = if (activeHpName != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(activeHpName ?: "Headphone calibration (AutoEQ)", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            activeHpSummary ?: "Built-in Harman targets + import any AutoEQ .txt curve",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (activeHpName != null) {
                        IconButton(onClick = { viewModel.setHeadphoneProfile("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear headphone calibration")
                        }
                    } else {
                        Icon(Icons.Filled.ChevronRight, contentDescription = null)
                    }
                }

                // Tonal Presets + Collapsible Sound Check XY
                Text("QUICK PRESETS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AudioStudioPresets.PRESET_NAMES.forEach { preset ->
                        EqPresetTile(name = preset, selected = activePreset == preset, onClick = { viewModel.applyEqPreset(preset) })
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showSoundCheckXy = !showSoundCheckXy }
                        .padding(vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Find Your Sound (2D Pad)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (abs(cfg.soundCheckWarmth) > 0.04f || abs(cfg.soundCheckPunch) > 0.04f) "Custom tonal tilt active" else "Bright/Warm vs Relaxed/Punchy XY pad",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (abs(cfg.soundCheckWarmth) > 0.04f || abs(cfg.soundCheckPunch) > 0.04f) {
                        TextButton(onClick = viewModel::resetSoundCheck) { Text("Center") }
                    }
                    Icon(if (showSoundCheckXy) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
                }
                AnimatedVisibility(visible = showSoundCheckXy) {
                    SoundCheckXyPad(
                        warmth = cfg.soundCheckWarmth,
                        punch = cfg.soundCheckPunch,
                        onUpdate = viewModel::setSoundCheck,
                    )
                }
            }
        }

        // ---------- SECTION 3: HEADPHONE ACOUSTICS, LOUDNESS & TRUE-PEAK PROTECTION ----------
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioHeader(
                "ACOUSTICS & DYNAMICS",
                trailing = if (telemetry.limiterGrDb < -0.1f) "GR ${"%.1f".format(telemetry.limiterGrDb)} dB" else "clean headroom",
            )

            // Crossfeed for headphones
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Hearing, contentDescription = null, tint = if (cfg.crossfeedEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Headphone crossfeed", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (cfg.crossfeedEnabled) "${cfg.crossfeedStrength}% Bauer speaker-field blend (700 Hz LPF)" else "Off — discrete stereo left/right",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = cfg.crossfeedEnabled, onCheckedChange = viewModel::setCrossfeed)
            }
            if (cfg.crossfeedEnabled) {
                Slider(
                    value = cfg.crossfeedStrength.toFloat(),
                    onValueChange = { viewModel.setCrossfeedStrength(it.toInt()) },
                    valueRange = 0f..100f,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))

            // Soundstage Width & L/R Balance
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SurroundSound, contentDescription = null, tint = if (cfg.virtualizerStrength > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Soundstage width (M/S)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (cfg.virtualizerStrength > 0) "${cfg.virtualizerStrength}% wider stereo image" else "Off — natural stereo width",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Slider(
                value = cfg.virtualizerStrength.toFloat(),
                onValueChange = { viewModel.setVirtualizerStrength(it.toInt()) },
                valueRange = 0f..100f,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Balance, contentDescription = null, tint = if (abs(cfg.channelBalance) > 0.03f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Left / Right balance", style = MaterialTheme.typography.titleSmall)
                    val balPct = (abs(cfg.channelBalance) * 100).toInt()
                    Text(
                        when {
                            cfg.channelBalance < -0.04f -> "$balPct% Left"
                            cfg.channelBalance > 0.04f -> "$balPct% Right"
                            else -> "Centered"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (abs(cfg.channelBalance) > 0.03f) {
                    TextButton(onClick = { viewModel.setChannelBalance(0f) }) { Text("Center") }
                }
            }
            CenterZeroSlider(
                value = cfg.channelBalance,
                onValueChange = { v -> viewModel.setChannelBalance(if (abs(v) < 0.06f) 0f else v) },
                valueRange = -1f..1f,
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))

            // Sub-bass + LUFS Loudness + True-Peak Limiter
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = if (cfg.loudnessEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("LUFS Loudness normalization", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (cfg.loudnessEnabled) "Target ${"%.1f".format(cfg.targetLufs)} LUFS (live ${"%.1f".format(telemetry.measuredLufs)} LUFS)" else "Off — original track dynamics",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = cfg.loudnessEnabled, onCheckedChange = viewModel::setNormalization)
            }
            if (cfg.loudnessEnabled) {
                Slider(
                    value = cfg.targetLufs,
                    onValueChange = { viewModel.setTargetLufs(it) },
                    valueRange = -20f..-9f,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = if (cfg.limiterEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("4x True-Peak limiter & headroom", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (cfg.limiterEnabled) "Ceiling ${"%.1f".format(cfg.limiterCeilingDb)} dBTP · auto-trim ${"%.1f".format(evaluatedCurve.autoHeadroomCutDb)} dB" else "Limiter off — raw digital peaks",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = cfg.limiterEnabled, onCheckedChange = viewModel::setLimiterEnabled)
            }
            if (cfg.limiterEnabled) {
                Slider(
                    value = cfg.limiterCeilingDb,
                    onValueChange = { viewModel.setLimiterCeilingDb(it) },
                    valueRange = -3.0f..-0.1f,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto anti-clipping headroom", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Switch(checked = cfg.autoHeadroomEnabled, onCheckedChange = viewModel::setAutoHeadroom)
                }
            }
        }

        // ---------- SECTION 4: CUSTOM REORDERABLE DSP CHAIN ----------
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    StudioHeader("DSP CHAIN ORDER", trailing = "${cfg.chainOrder.size} stages")
                    Text("Audio flows top to bottom — reorder processors freely.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = viewModel::resetDspChainOrder) { Text("Reset") }
            }
            cfg.chainOrder.forEachIndexed { idx, stage ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
                        Text(
                            "${idx + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stage.title, style = MaterialTheme.typography.titleSmall)
                        Text(stage.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { viewModel.moveDspStage(idx, -1) }, enabled = idx > 0) {
                        Icon(Icons.Filled.ArrowUpward, contentDescription = "Move stage up", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { viewModel.moveDspStage(idx, 1) }, enabled = idx < cfg.chainOrder.lastIndex) {
                        Icon(Icons.Filled.ArrowDownward, contentDescription = "Move stage down", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // ---------- SECTION 5: PLAYBACK FEEL & RESET ----------
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioHeader("PLAYBACK FEEL", trailing = "transitions & speed")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Crossfade between tracks", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (s.crossfadeEnabled) "Smoothly blends across ${s.crossfadeSeconds}s" else "Gapless — zero pause between songs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.crossfadeEnabled, onCheckedChange = viewModel::setCrossfade)
            }
            if (s.crossfadeEnabled) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(2, 5, 8, 12).forEach { sec ->
                        FilterChip(selected = s.crossfadeSeconds == sec, onClick = { viewModel.setCrossfadeSeconds(sec) }, label = { Text("${sec}s") })
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Playback speed", style = MaterialTheme.typography.titleSmall)
                    Text("Tempo without changing pitch", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("%.1f×".format(state.playerState.playbackSpeed), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Slider(value = state.playerState.playbackSpeed, onValueChange = { viewModel.setPlaybackSpeed(it) }, valueRange = 0.5f..2f, steps = 14)

            Button(
                onClick = viewModel::resetAudio,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Icon(Icons.Filled.Cached, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Reset Slot ${s.studioActiveSlot.name} to flat")
            }
        }
        Spacer(Modifier.navigationBarsPadding().height(24.dp))
    }

    if (showHeadphoneSheet) {
        HeadphonePickerSheet(
            selectedId = activeHpId,
            customProfiles = s.importedHeadphones,
            onSelect = { profileId ->
                viewModel.setHeadphoneProfile(profileId)
                showHeadphoneSheet = false
            },
            onOpenImportAutoEq = { showImportExport = true },
            onRemoveCustom = viewModel::removeImportedHeadphone,
            onDismiss = { showHeadphoneSheet = false },
        )
    }

    if (showImportExport) {
        StudioImportExportDialog(
            exportApoText = viewModel.exportEqualizerApo(),
            exportBundleText = viewModel.exportStudioJson(),
            onImportText = viewModel::importStudioText,
            onDismiss = { showImportExport = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParametricBandEditor(
    band: ParametricBand,
    canDelete: Boolean,
    onUpdate: (ParametricBand) -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${band.type.label} · ${if (band.frequencyHz >= 1000f) "${"%.2f".format(band.frequencyHz / 1000f)} kHz" else "${band.frequencyHz.toInt()} Hz"} · ${"%+.1f".format(band.gainDb)} dB · Q ${"%.2f".format(band.q)}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = band.enabled, onCheckedChange = { onUpdate(band.copy(enabled = it)) })
            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove band", tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        // Filter type chips (Peak, Low Shelf, High Shelf, Low Pass, High Pass, Band Pass, Notch)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ParametricFilterType.entries.forEach { t ->
                FilterChip(
                    selected = band.type == t,
                    onClick = { onUpdate(band.copy(type = t)) },
                    label = { Text(t.label, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }

        // Logarithmic Frequency slider (20 Hz .. 20 kHz)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Freq", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(42.dp))
            Slider(
                value = ParametricEqMath.freqToNormalizedX(band.frequencyHz),
                onValueChange = { norm -> onUpdate(band.copy(frequencyHz = ParametricEqMath.normalizedXToFreq(norm))) },
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f).height(32.dp),
            )
        }

        if (band.type in setOf(ParametricFilterType.PEAK, ParametricFilterType.LOW_SHELF, ParametricFilterType.HIGH_SHELF)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Gain", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(42.dp))
                CenterZeroSlider(
                    value = band.gainDb,
                    onValueChange = { g -> onUpdate(band.copy(gainDb = if (abs(g) < 0.25f) 0f else g)) },
                    valueRange = -15f..15f,
                    modifier = Modifier.weight(1f).height(32.dp),
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Q", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(42.dp))
            Slider(
                value = band.q,
                onValueChange = { q -> onUpdate(band.copy(q = q)) },
                valueRange = 0.25f..12f,
                modifier = Modifier.weight(1f).height(32.dp),
            )
        }
    }
}
