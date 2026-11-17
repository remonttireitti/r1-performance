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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Mittausprojektin valinta.
 *
 * Sovellus avautuu kirjautumisen jälkeen tähän, ja valinta muistetaan, joten
 * seuraavalla käynnistyksellä sovellus aukeaa suoraan valittuun projektiin.
 * Projektin voi vaihtaa yläreunan valikosta.
 *
 * @param state sovelluksen tila
 * @param onSelectProject projektin valinta
 * @param onBack paluu mittausnäkymään, kun valinta avattiin valmiuslistasta
 */
@Composable
fun ProjectPickerPage(
    state: AppState,
    onSelectProject: (String?) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(R1Colors.BgPage)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WebBrandMark(size = 40)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                WebKicker("BestCool · kylmäpiirin analysoija")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "R1 Mittari",
                    style = MaterialTheme.typography.titleLarge,
                    color = R1Colors.Text,
                )
            }
        }

        WebCard {
            WebSectionHead(
                kicker = "Mittausprojekti",
                title = "Valitse mittausprojekti",
                subtitle = "Sovellus näyttää projektin mittauspisteet ja tallentaa mittauksen siihen. " +
                    "Projektit luodaan bc-smartappin verkkosivustolla.",
            )
            if (onBack != null) {
                Spacer(modifier = Modifier.height(8.dp))
                WebGhostButton(text = "Takaisin", onClick = onBack, modifier = Modifier.fillMaxWidth())
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (state.loading || state.projectsLoading) {
                Text(
                    "Haetaan projekteja…",
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextSubtle,
                )
            }

            state.projectError?.let { message ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = R1Colors.Danger)
            }

            if (!state.loading && !state.projectsLoading && state.projects.isEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                WebCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                    Text(
                        "Ei mittausprojekteja",
                        style = MaterialTheme.typography.titleSmall,
                        color = R1Colors.Text,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Luo mittausprojekti bc-smartappissa ja valitse se sitten tästä.",
                        style = MaterialTheme.typography.bodySmall,
                        color = R1Colors.TextMuted,
                    )
                }
            }

            state.projects.forEach { project ->
                Spacer(modifier = Modifier.height(10.dp))
                val details = listOfNotNull(
                    project.siteLabel?.takeIf { it.isNotBlank() },
                    project.equipmentType.takeIf { it.isNotBlank() },
                    project.refrigerant.takeIf { it.isNotBlank() },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(WebCardShape)
                        .background(R1Colors.BgMuted)
                        .clickable { onSelectProject(project.id) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            project.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = R1Colors.Text,
                        )
                        if (details.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                details.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = R1Colors.TextMuted,
                            )
                        }
                    }
                    WebPill("VALITSE", WebTone.Accent)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                state.hardwareId,
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
        }
    }
}
