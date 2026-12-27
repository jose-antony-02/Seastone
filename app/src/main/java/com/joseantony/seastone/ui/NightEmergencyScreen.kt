package com.joseantony.seastone.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.joseantony.seastone.ui.theme.BigButton
import com.joseantony.seastone.ui.theme.FitText
import com.joseantony.seastone.ui.theme.HEX_WIDTH
import com.joseantony.seastone.ui.theme.HexShape
import com.joseantony.seastone.ui.theme.HexStone
import com.joseantony.seastone.ui.theme.Honeycomb
import com.joseantony.seastone.ui.theme.Label
import com.joseantony.seastone.ui.theme.Screen
import com.joseantony.seastone.ui.theme.Sea
import com.joseantony.seastone.ui.theme.body
import com.joseantony.seastone.ui.theme.display
import com.joseantony.seastone.ui.theme.largeText

/** What the night screen shows while emergency access is running. */
data class NightEmergency(
    val until: String,
    val left: String,
    /** The installed Emergency apps, as package and name. */
    val apps: List<Pair<String, String>>
)

@Composable
fun NightEmergencyScreen(
    emergency: NightEmergency,
    onOpen: (String) -> Unit,
    onCall: () -> Unit
) = Screen(Sea.Night) {
    Spacer(Modifier.height(32.dp))
    FitText("EMERGENCY", display(56, Sea.Stone), Modifier.testTag("tvNightEmergencyTitle"))
    FitText("UNTIL ${emergency.until.uppercase()}", display(64, Sea.Lime, lineHeight = 1f))
    Label("${emergency.left} left", body(18, Sea.Stone), Modifier.padding(top = 8.dp))
    Spacer(Modifier.height(24.dp))
    if (emergency.apps.isEmpty()) {
        Label("None of your Emergency apps can be opened. Calls still work.", body(18, Sea.Stone))
    } else if (largeText()) {
        Column {
            emergency.apps.forEach { (packageName, name) ->
                BigButton(
                    name, Sea.Lime, Sea.Dark, { onOpen(packageName) },
                    Modifier.padding(bottom = 12.dp).testTag("emergency:$packageName")
                )
            }
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val radius = min((maxWidth - 16.dp) / 3 / HEX_WIDTH, 66.dp)
            Honeycomb(rowsFor(emergency.apps.size), radius) {
                emergency.apps.forEach { (packageName, name) ->
                    HexStone(
                        radius, Sea.Lime,
                        Modifier.clip(HexShape).clickable(role = Role.Button) { onOpen(packageName) }
                            .testTag("emergency:$packageName")
                    ) {
                        FitText(
                            name, body(16, Sea.Dark, FontWeight.Bold), box = Modifier.padding(horizontal = 8.dp),
                            align = TextAlign.Center, maxLines = 2, smallest = 0.6f
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.weight(1f))
    Spacer(Modifier.height(24.dp))
    BigButton("Call", Sea.DarkStone, Sea.Stone, onCall, Modifier.testTag("btnNightCall"))
}
