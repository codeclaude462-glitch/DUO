@file:OptIn(ExperimentalLayoutApi::class)

package app.duo.couple.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.duo.couple.avatar.AvatarCanvas
import app.duo.couple.avatar.AvatarCrop
import app.duo.couple.avatar.AvatarCue
import app.duo.couple.avatar.AvatarState
import app.duo.couple.data.AvatarConfig
import app.duo.couple.data.AvatarOptions
import app.duo.couple.data.AvatarPalette
import app.duo.couple.data.Gender
import app.duo.couple.ui.AppViewModel
import app.duo.couple.ui.components.DuoBackground
import app.duo.couple.ui.components.DuoField
import app.duo.couple.ui.components.GradientButton
import app.duo.couple.ui.components.ScreenTopBar
import app.duo.couple.ui.components.SectionLabel
import app.duo.couple.ui.components.StepDots
import app.duo.couple.ui.theme.Duo

private enum class EditorTab(val label: String) {
    FACE("Face"), SKIN("Skin"), HAIR("Hair"), EYES("Eyes"), BROWS("Brows"),
    MOOD("Expression"), OUTFIT("Outfit"), EXTRAS("Extras"), BODY("Body"),
}

private val AvatarConfigSaver = listSaver<AvatarConfig, Int>(
    save = {
        listOf(
            it.gender.ordinal, it.faceShape, it.skinTone, it.hairStyle, it.hairColor, it.eyeStyle, it.eyeColor,
            it.eyebrows, it.expression, it.outfit, it.outfitColor, it.glasses, it.accessory, it.headSize, it.build,
        )
    },
    restore = {
        AvatarConfig(
            Gender.entries[it[0].coerceIn(0, Gender.entries.size - 1)], it[1], it[2], it[3], it[4], it[5], it[6],
            it[7], it[8], it[9], it[10], it[11], it[12], it[13], it[14],
        ).sanitized()
    },
)

/** Step 1 of onboarding: which body type to start from. Everything can be changed in the editor. */
@Composable
fun GenderScreen(name: String, onPick: (Gender) -> Unit) {
    val c = Duo.colors
    var selected by rememberSaveable { mutableStateOf(Gender.FEMALE) }
    var cueF by remember { mutableStateOf<AvatarCue?>(null) }
    var cueM by remember { mutableStateOf<AvatarCue?>(null) }
    DuoBackground {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(20.dp))
            StepDots(3, 0)
            Spacer(Modifier.height(20.dp))
            Text(
                if (name.isBlank()) "Who's joining?" else "Hi ${name.trim()}, who's joining?",
                style = MaterialTheme.typography.headlineLarge,
                color = c.ink,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Pick a starting point. You'll customize every detail next.",
                style = MaterialTheme.typography.bodyLarge,
                color = c.inkSoft,
            )
            Spacer(Modifier.height(24.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                GenderCard("Female", Gender.FEMALE, selected == Gender.FEMALE, cueF, Modifier.weight(1f)) {
                    selected = Gender.FEMALE
                    cueF = AvatarCue(AvatarState.RECEIVED)
                }
                GenderCard("Male", Gender.MALE, selected == Gender.MALE, cueM, Modifier.weight(1f)) {
                    selected = Gender.MALE
                    cueM = AvatarCue(AvatarState.RECEIVED)
                }
            }
            Spacer(Modifier.height(20.dp))
            GradientButton("Continue", { onPick(selected) }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun GenderCard(label: String, gender: Gender, selected: Boolean, cue: AvatarCue?, modifier: Modifier, onClick: () -> Unit) {
    val c = Duo.colors
    val shape = RoundedCornerShape(32.dp)
    val config = remember(gender) { AvatarConfig.defaultFor(gender) }
    Column(
        modifier
            .fillMaxHeight()
            .clip(shape)
            .background(if (selected) Brush.verticalGradient(listOf(c.surfaceAlt, c.surface)) else Brush.verticalGradient(listOf(c.surface, c.surface)))
            .border(if (selected) 2.dp else 1.dp, if (selected) c.rose else c.line, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AvatarCanvas(config, Modifier.weight(1f).fillMaxWidth(), cue = cue)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = c.ink)
            if (selected) Icon(Icons.Rounded.Check, null, tint = c.rose, modifier = Modifier.size(18.dp))
        }
    }
}

/** Onboarding: gender first, then the editor. Saving moves the app on to pairing automatically. */
@Composable
fun OnboardingAvatarScreen(vm: AppViewModel, uid: String, name: String) {
    var gender by rememberSaveable { mutableStateOf<Gender?>(null) }
    val g = gender
    if (g == null) {
        GenderScreen(name) { gender = it }
    } else {
        AvatarEditorScreen(
            initial = AvatarConfig.defaultFor(g),
            title = "Design your character",
            saveLabel = "Looks like me",
            saving = vm.busy,
            error = vm.error,
            onSave = { vm.saveAvatar(uid, name, it) },
            onBack = { gender = null },
        )
    }
}

@Composable
private fun PillChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = Duo.colors
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(if (selected) c.ink else c.surface)
            .border(1.dp, if (selected) c.ink else c.line, shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(label, color = if (selected) c.bg else c.ink, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun OptionTile(selected: Boolean, label: String?, onClick: () -> Unit, content: @Composable () -> Unit) {
    val c = Duo.colors
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(76.dp)
                .clip(shape)
                .background(if (selected) c.surfaceAlt else c.surface)
                .border(if (selected) 2.dp else 1.dp, if (selected) c.rose else c.line, shape)
                .clickable(role = Role.RadioButton, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { content() }
        if (label != null) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) c.ink else c.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun Swatch(color: Int, selected: Boolean, onClick: () -> Unit) {
    val c = Duo.colors
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .border(if (selected) 3.dp else 1.dp, if (selected) c.rose else c.line, CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(Color(color))
            .clickable(role = Role.RadioButton, onClick = onClick),
    )
}

@Composable
private fun TileSection(
    title: String,
    count: Int,
    selected: Int,
    labels: List<String>?,
    onSelect: (Int) -> Unit,
    preview: @Composable (Int) -> Unit,
) {
    SectionLabel(title)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in 0 until count) OptionTile(selected == i, labels?.getOrNull(i), { onSelect(i) }) { preview(i) }
    }
}

@Composable
private fun SwatchSection(title: String, colors: IntArray, selected: Int, onSelect: (Int) -> Unit) {
    SectionLabel(title)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEachIndexed { i, col -> Swatch(col, selected == i) { onSelect(i) } }
    }
}

@Composable
private fun Thumb(config: AvatarConfig, crop: AvatarCrop) {
    AvatarCanvas(config, Modifier.size(68.dp), crop = crop, animate = false)
}

@Composable
private fun EditorBody(tab: EditorTab, cfg: AvatarConfig, extra: @Composable () -> Unit, onChange: (AvatarConfig) -> Unit) {
    when (tab) {
        EditorTab.FACE -> TileSection("Face shape", AvatarOptions.FACE_SHAPES, cfg.faceShape, AvatarOptions.faceShapeNames,
            { onChange(cfg.copy(faceShape = it)) }) { Thumb(cfg.copy(faceShape = it), AvatarCrop.HEAD) }

        EditorTab.SKIN -> SwatchSection("Skin tone", AvatarPalette.skin, cfg.skinTone) { onChange(cfg.copy(skinTone = it)) }

        EditorTab.HAIR -> {
            TileSection("Hair style", AvatarOptions.HAIR_STYLES, cfg.hairStyle, AvatarOptions.hairStyleNames,
                { onChange(cfg.copy(hairStyle = it)) }) { Thumb(cfg.copy(hairStyle = it), AvatarCrop.HEAD) }
            SwatchSection("Hair color", AvatarPalette.hair, cfg.hairColor) { onChange(cfg.copy(hairColor = it)) }
        }

        EditorTab.EYES -> {
            TileSection("Eye style", AvatarOptions.EYE_STYLES, cfg.eyeStyle, AvatarOptions.eyeStyleNames,
                { onChange(cfg.copy(eyeStyle = it)) }) { Thumb(cfg.copy(eyeStyle = it), AvatarCrop.HEAD) }
            SwatchSection("Eye color", AvatarPalette.eye, cfg.eyeColor) { onChange(cfg.copy(eyeColor = it)) }
        }

        EditorTab.BROWS -> TileSection("Eyebrows", AvatarOptions.EYEBROWS, cfg.eyebrows, AvatarOptions.eyebrowNames,
            { onChange(cfg.copy(eyebrows = it)) }) { Thumb(cfg.copy(eyebrows = it), AvatarCrop.HEAD) }

        EditorTab.MOOD -> TileSection("Everyday expression", AvatarOptions.EXPRESSIONS, cfg.expression, AvatarOptions.expressionNames,
            { onChange(cfg.copy(expression = it)) }) { Thumb(cfg.copy(expression = it), AvatarCrop.HEAD) }

        EditorTab.OUTFIT -> {
            TileSection("Outfit", AvatarOptions.OUTFITS, cfg.outfit, AvatarOptions.outfitNames,
                { onChange(cfg.copy(outfit = it)) }) { Thumb(cfg.copy(outfit = it), AvatarCrop.BUST) }
            SwatchSection("Outfit color", AvatarPalette.outfit, cfg.outfitColor) { onChange(cfg.copy(outfitColor = it)) }
        }

        EditorTab.EXTRAS -> {
            TileSection("Glasses", AvatarOptions.GLASSES, cfg.glasses, AvatarOptions.glassesNames,
                { onChange(cfg.copy(glasses = it)) }) { Thumb(cfg.copy(glasses = it), AvatarCrop.HEAD) }
            TileSection("Accessories", AvatarOptions.ACCESSORIES, cfg.accessory, AvatarOptions.accessoryNames,
                { onChange(cfg.copy(accessory = it)) }) { Thumb(cfg.copy(accessory = it), AvatarCrop.HEAD) }
        }

        EditorTab.BODY -> {
            TileSection("Head size", AvatarOptions.HEAD_SIZES, cfg.headSize, AvatarOptions.headSizeNames,
                { onChange(cfg.copy(headSize = it)) }) { Thumb(cfg.copy(headSize = it), AvatarCrop.BUST) }
            TileSection("Build", AvatarOptions.BUILDS, cfg.build, AvatarOptions.buildNames,
                { onChange(cfg.copy(build = it)) }) { Thumb(cfg.copy(build = it), AvatarCrop.BUST) }
            TileSection("Body type", 2, cfg.gender.ordinal, listOf("Male", "Female"),
                { onChange(cfg.copy(gender = if (it == 0) Gender.MALE else Gender.FEMALE)) }) {
                Thumb(cfg.copy(gender = if (it == 0) Gender.MALE else Gender.FEMALE), AvatarCrop.BUST)
            }
            extra()
        }
    }
}

/**
 * The avatar editor with a live, animated preview. Tap a state chip to preview any of the ten animations
 * on exactly the character that will appear on your partner's phone.
 */
@Composable
fun AvatarEditorScreen(
    initial: AvatarConfig,
    title: String,
    saveLabel: String,
    saving: Boolean,
    error: String?,
    onSave: (AvatarConfig) -> Unit,
    onBack: (() -> Unit)?,
    extraBody: @Composable () -> Unit = {},
    extraFooter: @Composable () -> Unit = {},
) {
    val c = Duo.colors
    var cfg by rememberSaveable(stateSaver = AvatarConfigSaver) { mutableStateOf(initial) }
    var tab by rememberSaveable { mutableStateOf(EditorTab.FACE) }
    var previewState by remember { mutableStateOf(AvatarState.IDLE) }
    var cue by remember { mutableStateOf<AvatarCue?>(null) }

    DuoBackground {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            ScreenTopBar(title, onBack) {
                IconButton(onClick = { cfg = AvatarConfig.random(cfg.gender) }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = "Randomize", tint = c.ink)
                }
            }
            val stageShape = RoundedCornerShape(32.dp)
            Box(
                Modifier
                    .weight(0.85f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(stageShape)
                    .background(Brush.verticalGradient(listOf(c.surfaceAlt, c.surface)))
                    .border(1.dp, c.line, stageShape),
                contentAlignment = Alignment.BottomCenter,
            ) {
                AvatarCanvas(
                    cfg,
                    Modifier.fillMaxHeight().aspectRatio(200f / 280f).padding(vertical = 8.dp),
                    state = previewState,
                    cue = cue,
                )
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AvatarState.entries.toList()) { s ->
                    PillChip(s.label, previewState == s && s.loops) {
                        if (s.loops) previewState = s else cue = AvatarCue(s)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EditorTab.entries.toList()) { t -> PillChip(t.label, tab == t) { tab = t } }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            ) {
                EditorBody(tab, cfg, extraBody) { cfg = it }
                Spacer(Modifier.height(16.dp))
            }
            if (error != null) {
                Text(
                    error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
            extraFooter()
            Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                GradientButton(saveLabel, { onSave(cfg) }, Modifier.fillMaxWidth(), loading = saving)
            }
        }
    }
}

/** Editing the avatar later from settings, plus the display name. */
@Composable
fun AvatarSettingsScreen(
    vm: AppViewModel,
    uid: String,
    currentName: String,
    current: AvatarConfig,
    onBack: () -> Unit,
    onOpen3d: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(currentName) }
    AvatarEditorScreen(
        initial = current,
        title = "My character",
        saveLabel = "Save and sync",
        saving = vm.busy,
        error = vm.error,
        onSave = { vm.saveAvatar(uid, name, it, onDone = onBack) },
        onBack = onBack,
        extraBody = {
            SectionLabel("Display name")
            DuoField(name, { name = it.take(40) }, "Name your partner sees", capitalization = KeyboardCapitalization.Words)
        },
        extraFooter = {
            androidx.compose.material3.TextButton(onClick = onOpen3d) { Text("Open 3D avatar studio") }
        },
    )
}
