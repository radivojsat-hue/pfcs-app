package app.pfcs.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.pfcs.core.L
import app.pfcs.resources.Res
import org.jetbrains.compose.resources.ExperimentalResourceApi

/** An open-source part of the app and the licence it comes under. */
data class OpenSourcePart(val name: String, val author: String, val license: License)

enum class License(val title: String, val file: String?, val url: String) {
    Apache("Apache License 2.0", "files/apache-2.0.txt", "https://www.apache.org/licenses/LICENSE-2.0"),
    Ofl("SIL Open Font License 1.1", "files/ofl-1.1-poppins.txt", "https://openfontlicense.org"),
    AndroidSdk("Android Software Development Kit License", null, "https://developer.android.com/studio/terms"),
}

/** What the Android app ships with (see androidApp and shared build files). */
val OPEN_SOURCE_PARTS = listOf(
    OpenSourcePart("Kotlin, kotlinx.coroutines, kotlinx.serialization, kotlinx-datetime", "JetBrains s.r.o.", License.Apache),
    OpenSourcePart("Compose Multiplatform, Material 3, Material Icons", "JetBrains s.r.o., The Android Open Source Project", License.Apache),
    OpenSourcePart("AndroidX (Activity, Biometric, Core)", "The Android Open Source Project", License.Apache),
    OpenSourcePart("SQLDelight", "Square, Inc. / Block, Inc.", License.Apache),
    OpenSourcePart("Google Play services (Auth)", "Google LLC", License.AndroidSdk),
    OpenSourcePart("Poppins (font)", "The Poppins Project Authors, Indian Type Foundry", License.Ofl),
)

@OptIn(ExperimentalResourceApi::class)
@Composable
fun LicensesScreen(modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    ScreenColumn(modifier) {
        Text(L("Sojka is built with these open-source parts. Thank you to their authors.",
            "Sojka je napravljena uz pomoć ovih dijelova otvorenog koda. Hvala njihovim autorima."), style = MaterialTheme.typography.bodyMedium)
        SectionCard(L("PARTS", "DIJELOVI")) {
            OPEN_SOURCE_PARTS.forEach { p ->
                Column(Modifier.fillMaxWidth()) {
                    Text(p.name, fontWeight = FontWeight.SemiBold)
                    Text(p.author + " · " + p.license.title, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        License.entries.forEach { lic ->
            SectionCard(null, Modifier.animateContentSize()) {
                Row(Modifier.fillMaxWidth().clickable { open = if (open == lic.name) null else lic.name }, verticalAlignment = Alignment.CenterVertically) {
                    Text(lic.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Icon(if (open == lic.name) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                }
                Text(lic.url, style = MaterialTheme.typography.bodySmall)
                if (open == lic.name) {
                    if (lic.file == null) {
                        Text(L("The terms are published by Google at the address above.", "Uslove objavljuje Google na adresi iznad."),
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        var text by remember(lic) { mutableStateOf("") }
                        LaunchedEffect(lic) { text = runCatching { Res.readBytes(lic.file).decodeToString() }.getOrDefault("") }
                        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                    }
                }
            }
        }
    }
}
