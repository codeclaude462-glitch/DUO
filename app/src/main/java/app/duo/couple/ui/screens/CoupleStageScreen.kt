package app.duo.couple.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.duo.couple.avatar3d.Avatar3dConfig
import app.duo.couple.avatar3d.Avatar3dPreview

@Composable
fun CoupleStageScreen(
    myName: String,
    partnerName: String,
    mine: Avatar3dConfig?,
    partner: Avatar3dConfig?,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TextButton(onClick = onBack) { Text("Back to chat") }
        Text("Together in 3D", style = MaterialTheme.typography.headlineSmall)
        Row(
            Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar3dPreview(mine ?: Avatar3dConfig(), Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)))
                Text(myName, style = MaterialTheme.typography.labelLarge)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar3dPreview(partner ?: Avatar3dConfig(), Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)))
                Text(partnerName, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
