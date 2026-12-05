package com.atlas.music.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atlas.music.ui.theme.BuiltinThemePalettes
import com.atlas.music.ui.theme.CustomColorRole
import com.atlas.music.ui.theme.CustomThemeCodec
import com.atlas.music.ui.theme.CustomThemeConfig
import com.atlas.music.ui.theme.DerivedThemeColors
import com.atlas.music.ui.theme.ThemeColorMath
import com.atlas.music.ui.viewmodel.SettingsViewModel
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.launch

private val QUICK_SWATCHES_DARK = listOf(
    0xFFE5A83DL, 0xFFF59E0BL, 0xFFEF4444L, 0xFFF472B6L,
    0xFFA78BFAL, 0xFF60A5FAL, 0xFF34D399L, 0xFF2DD4BFL,
)

private val QUICK_SWATCHES_LIGHT = listOf(
    0xFF9A6B12L, 0xFFB45309L, 0xFFB91C1CL, 0xFFBE185DL,
    0xFF6D28D9L, 0xFF1D4ED8L, 0xFF047857L, 0xFF0F766EL,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThemeMakerScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.collectAsState()
    var draft by remember { mutableStateOf(settings.customTheme) }
    var selectedRole by remember { mutableStateOf(CustomColorRole.ACCENT) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showRemixPresets by remember { mutableStateOf(false) }
    var nameField by remember(draft.id) { mutableStateOf(draft.name) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val derived = remember(draft) { ThemeColorMath.deriveColorRoles(draft) }
    val activeRoleArgb = roleArgb(draft, selectedRole)
    val hsl = remember(activeRoleArgb) { ThemeColorMath.argbToHsl(activeRoleArgb) }
    var hue by remember(selectedRole, draft) { mutableFloatStateOf(hsl.first) }
    var sat by remember(selectedRole, draft) { mutableFloatStateOf(hsl.second) }
    var light by remember(selectedRole, draft) { mutableFloatStateOf(hsl.third) }
    var hexInput by remember(selectedRole, activeRoleArgb) {
        mutableStateOf(ThemeColorMath.formatHex(activeRoleArgb))
    }

    LaunchedEffect(activeRoleArgb) {
        val (h, s, l) = ThemeColorMath.argbToHsl(activeRoleArgb)
        hue = h
        sat = s
        light = l
        hexInput = ThemeColorMath.formatHex(activeRoleArgb)
    }

    fun updateRoleColor(newArgb: Long) {
        draft = withRoleArgb(draft, selectedRole, newArgb)
    }

    fun applyHslSliders(newH: Float = hue, newS: Float = sat, newL: Float = light) {
        hue = newH.coerceIn(0f, 360f)
        sat = newS.coerceIn(0f, 1f)
        light = newL.coerceIn(0f, 1f)
        updateRoleColor(ThemeColorMath.hslToArgb(hue, sat, light))
    }

    val textBgRatio = remember(derived) { ThemeColorMath.contrastRatio(derived.text, derived.background) }
    val textSurfRatio = remember(derived) { ThemeColorMath.contrastRatio(derived.text, derived.surface) }
    val accentBgRatio = remember(derived) { ThemeColorMath.contrastRatio(derived.primary, derived.background) }
    val btnRatio = remember(derived) { ThemeColorMath.contrastRatio(derived.onPrimary, derived.primary) }
    val hasContrastIssue = textBgRatio < 4.5 || textSurfRatio < 4.5 || accentBgRatio < 3.0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Column {
                        Text("Theme Maker", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (settings.themeMode.name == "CUSTOM") "Active on device" else "Preview & apply when ready",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showShareDialog = true }) {
                        Icon(Icons.Filled.Share, contentDescription = "Import or export theme code")
                    }
                },
                modifier = Modifier.statusBarsPadding(),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = 140.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // ── 1. Live Atlas Studio Preview (sole contained hero plane) ─────────
                item {
                    LiveThemePreviewCard(
                        themeName = nameField.ifBlank { draft.name },
                        derived = derived,
                    )
                }

                // ── 2. WCAG Contrast Check & One-Tap Fix ─────────────────────────────
                item {
                    ContrastAuditStrip(
                        textBgRatio = textBgRatio,
                        textSurfRatio = textSurfRatio,
                        accentBgRatio = accentBgRatio,
                        btnRatio = btnRatio,
                        hasIssue = hasContrastIssue,
                        onFixContrast = {
                            val fixedText = ThemeColorMath.ensureContrast(draft.textArgb, draft.backgroundArgb, 7.0)
                            val fixedTextSurf = ThemeColorMath.ensureContrast(fixedText, draft.surfaceArgb, 4.5)
                            val fixedAccent = ThemeColorMath.ensureContrast(draft.accentArgb, draft.backgroundArgb, 4.5)
                            val fixedSec = ThemeColorMath.ensureContrast(draft.secondaryAccentArgb, draft.backgroundArgb, 4.5)
                            draft = draft.copy(
                                textArgb = fixedTextSurf,
                                accentArgb = fixedAccent,
                                secondaryAccentArgb = fixedSec,
                            )
                            scope.launch { snackbarHostState.showSnackbar("Contrast tuned for WCAG AA readability") }
                        },
                    )
                }

                // ── 3. Mode Polarity + Quick Generators ──────────────────────────────
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "BASE & QUICK START",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = !draft.isLight,
                                onClick = {
                                    if (draft.isLight) draft = ThemeColorMath.togglePolarityDefaults(draft, toLight = false)
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            ) { Text("Dark base", maxLines = 1) }
                            SegmentedButton(
                                selected = draft.isLight,
                                onClick = {
                                    if (!draft.isLight) draft = ThemeColorMath.togglePolarityDefaults(draft, toLight = true)
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            ) { Text("Light base", maxLines = 1) }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val generated = ThemeColorMath.generateHarmonious(
                                        seedHue = Random.nextFloat() * 360f,
                                        isLight = draft.isLight,
                                        name = if (draft.isLight) "Daybreak ${Random.nextInt(10, 99)}" else "Nebula ${Random.nextInt(10, 99)}",
                                    )
                                    draft = generated
                                    nameField = generated.name
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Surprise me", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { showRemixPresets = !showRemixPresets },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (showRemixPresets) "Hide presets" else "Remix preset", maxLines = 1)
                            }
                        }

                        if (showRemixPresets) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                BuiltinThemePalettes.REMIXABLE_MODES.forEach { presetMode ->
                                    AssistChip(
                                        onClick = {
                                            val remixed = BuiltinThemePalettes.starterConfig(
                                                presetMode,
                                                keepId = "custom-${presetMode.name.lowercase(Locale.US)}",
                                            )
                                            draft = remixed
                                            nameField = remixed.name
                                        },
                                        label = { Text(presetMode.label, maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }
                }

                item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }

                // ── 4. Color Role Picker & HSL Studio Sliders ────────────────────────
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "COLOR ROLES",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CustomColorRole.entries.forEach { role ->
                                val argb = roleArgb(draft, role)
                                val selected = role == selectedRole
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedRole = role },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(Color(argb))
                                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                        )
                                        Column {
                                            Text(
                                                role.shortLabel,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                            )
                                            Text(
                                                ThemeColorMath.formatHex(argb),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            "Editing ${selectedRole.label}  ·  H ${hue.roundToInt()}° · S ${(sat * 100).roundToInt()}% · L ${(light * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        // Hue Spectrum Bar
                        HslSpectrumSlider(
                            label = "Hue",
                            valueText = "${hue.roundToInt()}°",
                            fraction = hue / 360f,
                            thumbColor = Color(ThemeColorMath.hslToArgb(hue, 0.85f, 0.55f)),
                            gradientColors = remember {
                                (0..12).map { step ->
                                    Color(ThemeColorMath.hslToArgb(step * 30f, 0.88f, 0.52f))
                                }
                            },
                            onFractionChange = { f -> applyHslSliders(newH = f * 360f) },
                        )

                        // Saturation Bar
                        HslSpectrumSlider(
                            label = "Saturation",
                            valueText = "${(sat * 100).roundToInt()}%",
                            fraction = sat,
                            thumbColor = Color(activeRoleArgb),
                            gradientColors = remember(hue, light) {
                                listOf(
                                    Color(ThemeColorMath.hslToArgb(hue, 0f, light)),
                                    Color(ThemeColorMath.hslToArgb(hue, 0.5f, light)),
                                    Color(ThemeColorMath.hslToArgb(hue, 1f, light)),
                                )
                            },
                            onFractionChange = { f -> applyHslSliders(newS = f) },
                        )

                        // Lightness Bar
                        HslSpectrumSlider(
                            label = "Lightness",
                            valueText = "${(light * 100).roundToInt()}%",
                            fraction = light,
                            thumbColor = Color(activeRoleArgb),
                            gradientColors = remember(hue, sat) {
                                listOf(
                                    Color(ThemeColorMath.hslToArgb(hue, sat, 0.03f)),
                                    Color(ThemeColorMath.hslToArgb(hue, sat, 0.50f)),
                                    Color(ThemeColorMath.hslToArgb(hue, sat, 0.97f)),
                                )
                            },
                            onFractionChange = { f -> applyHslSliders(newL = f) },
                        )

                        // Direct Hex Input + Curated Swatches
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = hexInput,
                                onValueChange = { typed ->
                                    val filtered = typed.take(7)
                                    hexInput = filtered
                                    ThemeColorMath.parseHex(filtered)?.let { parsed ->
                                        updateRoleColor(parsed)
                                    }
                                },
                                label = { Text("Hex (#RRGGBB)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    val hex = ThemeColorMath.formatHex(activeRoleArgb)
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cb.setPrimaryClip(ClipData.newPlainText("atlas_color_hex", hex))
                                    scope.launch { snackbarHostState.showSnackbar("Copied $hex") }
                                },
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy hex color")
                            }
                            IconButton(
                                onClick = {
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val pasted = cb.primaryClip?.getItemAt(0)?.text?.toString()
                                    val parsed = ThemeColorMath.parseHex(pasted)
                                    if (parsed != null) {
                                        updateRoleColor(parsed)
                                    } else {
                                        scope.launch { snackbarHostState.showSnackbar("Clipboard doesn't hold a valid #RRGGBB hex") }
                                    }
                                },
                            ) {
                                Icon(Icons.Filled.ContentPaste, contentDescription = "Paste hex color")
                            }
                        }

                        val swatches = if (draft.isLight) QUICK_SWATCHES_LIGHT else QUICK_SWATCHES_DARK
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            swatches.forEach { swatchArgb ->
                                val isCurrent = (swatchArgb and 0xFFFFFFL) == (activeRoleArgb and 0xFFFFFFL)
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(swatchArgb))
                                        .border(
                                            width = if (isCurrent) 2.5.dp else 1.dp,
                                            color = if (isCurrent) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outlineVariant,
                                            shape = CircleShape,
                                        )
                                        .clickable { updateRoleColor(swatchArgb) },
                                )
                            }
                        }
                    }
                }

                item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }

                // ── 5. Theme Name + Save & Apply Actions + Saved Presets ─────────────
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "SAVE & APPLY",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        OutlinedTextField(
                            value = nameField,
                            onValueChange = { raw ->
                                nameField = raw.take(40)
                                draft = draft.copy(name = CustomThemeCodec.sanitizeName(nameField))
                            },
                            label = { Text("Theme name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val sanitized = draft.copy(
                                        id = if (draft.id == "custom-default") {
                                            "saved-${System.currentTimeMillis().toString(36)}"
                                        } else {
                                            draft.id
                                        },
                                        name = CustomThemeCodec.sanitizeName(nameField),
                                    )
                                    draft = sanitized
                                    viewModel.saveCustomThemePreset(sanitized, activate = true)
                                    scope.launch { snackbarHostState.showSnackbar("Saved & activated \"${sanitized.name}\"") }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save preset", maxLines = 1)
                            }
                            Button(
                                onClick = {
                                    val finalized = draft.copy(name = CustomThemeCodec.sanitizeName(nameField))
                                    draft = finalized
                                    viewModel.setCustomTheme(finalized, activate = true)
                                    scope.launch { snackbarHostState.showSnackbar("Applied \"${finalized.name}\"") }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Apply theme", maxLines = 1)
                            }
                        }

                        if (settings.savedCustomThemes.isNotEmpty()) {
                            Text(
                                "SAVED CUSTOM THEMES (${settings.savedCustomThemes.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                settings.savedCustomThemes.forEach { saved ->
                                    val isActive = settings.themeMode.name == "CUSTOM" && settings.customTheme.id == saved.id
                                    FilterChip(
                                        selected = isActive,
                                        onClick = {
                                            draft = saved
                                            nameField = saved.name
                                            viewModel.setCustomTheme(saved, activate = true)
                                        },
                                        leadingIcon = {
                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(saved.backgroundArgb)))
                                                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(saved.accentArgb)))
                                            }
                                        },
                                        label = { Text(saved.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        trailingIcon = {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = "Delete ${saved.name}",
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clickable { viewModel.deleteSavedCustomTheme(saved.id) },
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp),
        )
    }

    if (showShareDialog) {
        ThemeShareDialog(
            current = draft.copy(name = CustomThemeCodec.sanitizeName(nameField)),
            onDismiss = { showShareDialog = false },
            onImport = { imported ->
                draft = imported
                nameField = imported.name
                showShareDialog = false
                scope.launch { snackbarHostState.showSnackbar("Loaded \"${imported.name}\" into editor") }
            },
            onCopyCode = { code ->
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("atlas_theme_code", code))
                showShareDialog = false
                scope.launch { snackbarHostState.showSnackbar("Copied theme code to clipboard") }
            },
        )
    }
}

@Composable
private fun LiveThemePreviewCard(
    themeName: String,
    derived: DerivedThemeColors,
) {
    val bg = Color(derived.background)
    val surf = Color(derived.surface)
    val surfHigh = Color(derived.surfaceElevated)
    val txt = Color(derived.text)
    val txtMuted = Color(derived.textMuted)
    val accent = Color(derived.primary)
    val onAccent = Color(derived.onPrimary)
    val subAccent = Color(derived.secondary)
    val outline = Color(derived.outline)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bg,
        border = BorderStroke(1.dp, outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(surfHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Palette, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    }
                    Column {
                        Text(themeName, color = txt, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (derived.isLight) "LIGHT PREVIEW" else "DARK PREVIEW",
                            color = accent,
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.2.sp,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("Action", color = onAccent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }

            // Sample track + spectrum mini preview inside live theme colors
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = surf,
                border = BorderStroke(1.dp, Color(derived.outlineVariant)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.85f), subAccent.copy(alpha = 0.85f)))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = onAccent, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Midnight City", color = txt, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text("M83  ·  Hurry Up", color = txtMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(surfHigh),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.58f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accent),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = onAccent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContrastAuditStrip(
    textBgRatio: Double,
    textSurfRatio: Double,
    accentBgRatio: Double,
    btnRatio: Double,
    hasIssue: Boolean,
    onFixContrast: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "CONTRAST AUDIT (WCAG 2.1)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (hasIssue) {
                TextButton(onClick = onFixContrast) {
                    Text("Auto-fix contrast", maxLines = 1)
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ContrastBadge("Text/Bg", textBgRatio, minPass = 4.5)
            ContrastBadge("Text/Card", textSurfRatio, minPass = 4.5)
            ContrastBadge("Accent/Bg", accentBgRatio, minPass = 3.0)
            ContrastBadge("Btn label", btnRatio, minPass = 4.5)
        }
    }
}

@Composable
private fun ContrastBadge(label: String, ratio: Double, minPass: Double) {
    val grade = when {
        ratio >= 7.0 -> "AAA"
        ratio >= minPass -> "AA"
        else -> "Low"
    }
    val ok = ratio >= minPass
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(
            1.dp,
            if (ok) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.error,
        ),
    ) {
        Text(
            "$label ${String.format(Locale.US, "%.1f", ratio)}:1 $grade",
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun HslSpectrumSlider(
    label: String,
    valueText: String,
    fraction: Float,
    thumbColor: Color,
    gradientColors: List<Color>,
    onFractionChange: (Float) -> Unit,
) {
    val outlineColor = MaterialTheme.colorScheme.onBackground
    val currentFraction by rememberUpdatedState(fraction)
    val currentCallback by rememberUpdatedState(onFractionChange)
    var widthPx by remember { mutableFloatStateOf(1f) }
    val dragState = rememberDraggableState { delta ->
        if (widthPx > 1f) {
            currentCallback((currentFraction + delta / widthPx).coerceIn(0f, 1f))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .onSizeChanged { size -> if (size.width > 0) widthPx = size.width.toFloat() }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = dragState,
                )
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        if (size.width > 0) {
                            currentCallback((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                },
        ) {
            val barH = 18.dp.toPx()
            val top = (size.height - barH) / 2f
            drawRoundRect(
                brush = Brush.horizontalGradient(gradientColors),
                topLeft = Offset(0f, top),
                size = androidx.compose.ui.geometry.Size(size.width, barH),
                cornerRadius = CornerRadius(barH / 2f, barH / 2f),
            )
            val thumbX = (fraction.coerceIn(0f, 1f) * size.width).coerceIn(12.dp.toPx(), size.width - 12.dp.toPx())
            val center = Offset(thumbX, size.height / 2f)
            drawCircle(color = thumbColor, radius = 12.dp.toPx(), center = center)
            drawCircle(color = outlineColor, radius = 12.dp.toPx(), center = center, style = Stroke(width = 2.dp.toPx()))
        }
    }
}

@Composable
private fun ThemeShareDialog(
    current: CustomThemeConfig,
    onDismiss: () -> Unit,
    onImport: (CustomThemeConfig) -> Unit,
    onCopyCode: (String) -> Unit,
) {
    val currentCode = remember(current) { CustomThemeCodec.encodeTheme(current) }
    var importText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import / Export Theme") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Current theme code", style = MaterialTheme.typography.labelLarge)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        currentCode,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                OutlinedButton(
                    onClick = { onCopyCode(currentCode) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy theme code")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedTextField(
                    value = importText,
                    onValueChange = {
                        importText = it.take(512)
                        errorMsg = null
                    },
                    label = { Text("Paste atlastheme1|... code") },
                    isError = errorMsg != null,
                    supportingText = errorMsg?.let { msg -> { Text(msg) } },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val decoded = CustomThemeCodec.decodeTheme(importText)
                    if (decoded != null) {
                        onImport(decoded)
                    } else {
                        errorMsg = "Invalid theme code (expected atlastheme1|...)"
                    }
                },
                enabled = importText.isNotBlank(),
            ) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

private fun roleArgb(cfg: CustomThemeConfig, role: CustomColorRole): Long = when (role) {
    CustomColorRole.BACKGROUND -> cfg.backgroundArgb
    CustomColorRole.SURFACE -> cfg.surfaceArgb
    CustomColorRole.TEXT -> cfg.textArgb
    CustomColorRole.ACCENT -> cfg.accentArgb
    CustomColorRole.SECONDARY -> cfg.secondaryAccentArgb
}

private fun withRoleArgb(cfg: CustomThemeConfig, role: CustomColorRole, argb: Long): CustomThemeConfig = when (role) {
    CustomColorRole.BACKGROUND -> cfg.copy(backgroundArgb = argb)
    CustomColorRole.SURFACE -> cfg.copy(surfaceArgb = argb)
    CustomColorRole.TEXT -> cfg.copy(textArgb = argb)
    CustomColorRole.ACCENT -> cfg.copy(accentArgb = argb)
    CustomColorRole.SECONDARY -> cfg.copy(secondaryAccentArgb = argb)
}
