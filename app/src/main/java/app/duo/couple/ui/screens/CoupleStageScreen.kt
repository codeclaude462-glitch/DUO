package app.duo.couple.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.duo.couple.avatar3d.Avatar3dConfig
import app.duo.couple.avatar3d.Avatar3dPreview

private val StageBackground = Color(0xFF16111A)
private val StageSurface = Color(0xFF2C2531)
private val StageAccent = Color(0xFFEC407A)
private val StageAccentSoft = Color(0xFFFF6B9E)
private val StageAccentDeep = Color(0xFFD81B60)
private val StageTextPrimary = Color(0xFFFFFFFF)
private val StageTextSecondary = Color(0xFFC7B8CC)

private val StageCardShape = RoundedCornerShape(22.dp)
private val StagePreviewShape = RoundedCornerShape(16.dp)

enum class StageMood(val emoji: String) {
    Idle("✨"),
    Wave("👋"),
    Heart("💖"),
    Happy("😊"),
    Wink("😉"),
}

@Composable
fun CoupleStageScreen(
    myName: String,
    partnerName: String,
    mine: Avatar3dConfig?,
    partner: Avatar3dConfig?,
    onBack: () -> Unit,
    onOpenFaceScan: () -> Unit = {},
    onOpenCustomizer: () -> Unit = {},
    onMoodChange: (StageMood) -> Unit = {},
    isSynced: Boolean = partner != null,
) {
    var selectedMood by rememberSaveable { mutableStateOf(StageMood.Idle) }
    // Remembered so a mood tap doesn't hand the 3D views a new default config instance.
    val myConfig = remember(mine) { mine ?: Avatar3dConfig() }
    val partnerConfig = remember(partner) { partner ?: Avatar3dConfig() }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = StageBackground,
        contentColor = StageTextPrimary,
    ) {
        // Add .safeDrawingPadding() here if the host doesn't already handle system bars.
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StageTopBar(isSynced = isSynced, onBack = onBack)

            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StageCard(myName, myConfig, Modifier.weight(1f))
                StageCard(partnerName, partnerConfig, Modifier.weight(1f))
            }

            StageControls(
                selectedMood = selectedMood,
                onMoodSelected = {
                    selectedMood = it
                    onMoodChange(it)
                },
                onOpenFaceScan = onOpenFaceScan,
                onOpenCustomizer = onOpenCustomizer,
            )
        }
    }
}

@Composable
private fun StageTopBar(isSynced: Boolean, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(end = 12.dp)) {
            Text("‹ Back", color = StageAccentSoft, style = MaterialTheme.typography.labelLarge)
        }
        Text(
            text = "Together in 3D",
            modifier = Modifier.weight(1f),
            color = StageTextPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(StageSurface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isSynced) StageAccentSoft else StageTextSecondary),
            )
            Text(
                text = if (isSynced) "Synced" else "Not synced",
                color = if (isSynced) StageTextPrimary else StageTextSecondary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun StageCard(name: String, config: Avatar3dConfig, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(StageCardShape)
                .background(StageSurface)
                .border(
                    width = 1.5.dp,
                    brush = Brush.verticalGradient(
                        listOf(StageAccentSoft, StageAccent.copy(alpha = 0.15f)),
                    ),
                    shape = StageCardShape,
                )
                // The inset keeps the 3D view inside the border even if it can't be clipped.
                .padding(8.dp),
        ) {
            Avatar3dPreview(
                config = config,
                modifier = Modifier.fillMaxSize().clip(StagePreviewShape),
            )
        }
        Row(
            modifier = Modifier
                .padding(top = 10.dp)
                .clip(CircleShape)
                .background(StageSurface)
                .border(1.dp, StageAccent.copy(alpha = 0.5f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("♥", color = StageAccentSoft, style = MaterialTheme.typography.labelLarge)
            Text(
                text = name,
                color = StageTextPrimary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StageControls(
    selectedMood: StageMood,
    onMoodSelected: (StageMood) -> Unit,
    onOpenFaceScan: () -> Unit,
    onOpenCustomizer: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(StageSurface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Stage mood", color = StageTextSecondary, style = MaterialTheme.typography.labelLarge)

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StageMood.entries.forEach { mood ->
                MoodChip(mood, selected = mood == selectedMood, onClick = { onMoodSelected(mood) })
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onOpenFaceScan,
                modifier = Modifier
                    .weight(1.4f)
                    .height(52.dp)
                    .background(
                        Brush.horizontalGradient(listOf(StageAccentDeep, StageAccent)),
                        CircleShape,
                    ),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    contentColor = StageTextPrimary,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Text(
                    "Scan Face (AI)",
                    color = StageTextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            OutlinedButton(
                onClick = onOpenCustomizer,
                modifier = Modifier.weight(1f).height(52.dp),
                shape = CircleShape,
                border = BorderStroke(1.dp, StageAccentSoft),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = StageAccentSoft),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Text(
                    "Customize",
                    color = StageAccentSoft,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MoodChip(mood: StageMood, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = "${mood.emoji} ${mood.name}",
        color = if (selected) StageTextPrimary else StageTextSecondary,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) StageAccent.copy(alpha = 0.3f) else StageBackground)
            .border(
                width = 1.dp,
                color = if (selected) StageAccentSoft else StageTextSecondary.copy(alpha = 0.25f),
                shape = CircleShape,
            )
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}
