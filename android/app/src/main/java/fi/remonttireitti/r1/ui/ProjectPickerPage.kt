package fi.remonttireitti.r1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Projektin valinta ensimmäisellä käyttökerralla.
 *
 * Sovellus toimii projektin ympärillä: mittauspisteet, anturit ja tallennus
 * liittyvät aina yhteen mittausprojektiin. Siksi ensimmäisen kirjautumisen
 * jälkeen valitaan projekti, ja vasta sitten pääsee itse sovellukseen.
 *
 * Valinta muistetaan, joten seuraavalla käynnistyksellä sovellus aukeaa
 * suoraan valittuun projektiin. Projektin voi vaihtaa yläreunan valikosta.
 *
 * @param state sovelluksen tila
 * @param onSelectProject projektin valinta
 */
@Composable
fun ProjectPickerPage(
    state: AppState,
    onSelectProject: (String?) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(R1Colors.BgPage)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("R1 Mittari", style = MaterialTheme.typography.headlineSmall, color = R1Colors.PrimaryText)
        Text(
            "Valitse mittausprojekti",
            style = MaterialTheme.typography.titleMedium,
            color = R1Colors.Text,
        )
        Text(
            "Sovellus näyttää projektin mittauspisteet ja tallentaa mittauksen " +
                "siihen. Projektit luodaan bc-smartappin verkkosivustolla.",
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )

        if (state.loading) {
            Text("Haetaan projekteja…", style = MaterialTheme.typography.bodySmall, color = R1Colors.TextSubtle)
        }

        state.projectError?.let { message ->
            Text(message, style = MaterialTheme.typography.bodySmall, color = R1Colors.Danger)
        }

        if (!state.loading && state.projects.isEmpty()) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Ei mittausprojekteja", style = MaterialTheme.typography.titleSmall, color = R1Colors.Text)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Luo mittausprojekti bc-smartappissa ja valitse se sitten tästä.",
                        style = MaterialTheme.typography.bodySmall,
                        color = R1Colors.TextMuted,
                    )
                }
            }
        }

        state.projects.forEach { project ->
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectProject(project.id) },
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(project.name, style = MaterialTheme.typography.titleSmall, color = R1Colors.Text)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOfNotNull(
                                project.siteLabel?.takeIf { it.isNotBlank() },
                                project.equipmentType.takeIf { it.isNotBlank() },
                                project.refrigerant.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = R1Colors.TextMuted,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "VALITSE",
                            style = MaterialTheme.typography.labelSmall,
                            color = R1Colors.PrimaryText,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                state.hardwareId,
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
        }
    }
}
