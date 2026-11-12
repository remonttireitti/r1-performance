package fi.remonttireitti.r1.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Kirjautumisnäkymä.
 *
 * Sovellusta käytetään vain kirjautuneena: näytteet tallentuvat
 * bc-smartappiin ja laite liitetään yrityksen laitteeksi. Kirjautumista
 * pyydetään siksi ennen kuin mitään muuta näytetään.
 *
 * @param state sovelluksen tila
 * @param onLogin kirjautumisen käsittely
 */
@Composable
fun LoginScreen(
    state: AppState,
    onLogin: (String, String) -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(R1Colors.Header),
        contentAlignment = Alignment.Center,
    ) {
        LoginCard(
            state = state,
            onLogin = onLogin,
            modifier = Modifier.width(420.dp).padding(24.dp),
        )
    }
}

/**
 * Kirjautumiskortti.
 *
 * Sisältää sähköposti- ja salasanakentät sekä kirjautumisnapin.
 *
 * @param state sovelluksen tila
 * @param onLogin kirjautumisen käsittely
 * @param modifier asettelu
 */
@Composable
fun LoginCard(
    state: AppState,
    onLogin: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
        modifier = modifier,
    ) {
            Column(modifier = Modifier.padding(28.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(R1Colors.BgMuted)
                        .padding(16.dp),
                ) {
                    Column {
                        Text(
                            "R1 Mittari",
                            style = MaterialTheme.typography.headlineSmall,
                            color = R1Colors.Primary,
                        )
                        Text(
                            "Kirjaudu bc-smartappiin",
                            style = MaterialTheme.typography.bodyMedium,
                            color = R1Colors.TextMuted,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Sähköposti") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Salasana") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Kirjautumisviesti (vanhentunut istunto, virheellinen salasana
                // tai rekisteröinnin virhe).
                state.sessionMessage?.let { message ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = R1Colors.Danger,
                        textAlign = TextAlign.Start,
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = { onLogin(email, password) },
                    enabled = !state.loading && email.isNotBlank() && password.isNotBlank(),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    if (state.loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = R1Colors.BgSurface,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text("Kirjaudu")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Kerrotaan käyttäjälle, mihin tiedot menevät ja miksi
                // kirjautuminen on pakollinen.
                Text(
                    "Kirjaudu bc-smartappin tunnuksilla. Mittaukset tallentuvat " +
                        "silloin yrityksen huoltohistoriaan ja näkyvät verkkosivustolla, " +
                        "ja tämä laite liitetään yrityksen laitteeksi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextSubtle,
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        state.hardwareId,
                        style = MaterialTheme.typography.labelSmall,
                        color = R1Colors.TextSubtle,
                    )
                }
            }
        }
}