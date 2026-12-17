package app.pfcs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pfcs.core.Confirm
import app.pfcs.core.L
import app.pfcs.core.Outcome
import app.pfcs.core.Pfcs
import app.pfcs.core.Prefs
import kotlinx.coroutines.launch

/** A readable message for a failed Google step. */
fun cloudProblem(f: CloudResult.Failed): String = when {
    f.notSetUp -> L("Google sign-in is not set up in this test version yet. Your data is safe on the phone.",
        "Google prijava još nije podešena u ovoj probnoj verziji. Podaci su ti bezbjedni na telefonu.")
    else -> L("Google Drive did not answer. Check the internet connection and try again.\nDetails: ",
        "Google Drive se nije javio. Provjeri internet vezu i pokušaj ponovo.\nDetalji: ") + f.message
}

/**
 * Connects the account, then looks for an earlier backup and offers to restore it (a new phone).
 */
suspend fun connectGoogle(cloud: CloudBackup, pfcs: Pfcs, runner: Runner, update: PrefsUpdate) {
    when (val r = cloud.connect()) {
        is CloudResult.Failed -> if (!r.cancelled) runner.dialog = DialogState(L("Google account", "Google nalog"), cloudProblem(r))
        is CloudResult.Ok -> {
            update { it.copy(googleAccount = r.value, lastCloudHash = null) }
            val found = (cloud.latest() as? CloudResult.Ok)?.value ?: return
            offerRestore(cloud, found, pfcs, runner, update, onlyIfEmpty = true)
        }
    }
}

/** Asks before replacing everything with the backup on Drive. */
fun offerRestore(cloud: CloudBackup, file: CloudFile, pfcs: Pfcs, runner: Runner, update: PrefsUpdate, onlyIfEmpty: Boolean = false) {
    val l = pfcs.ledger.value
    if (onlyIfEmpty && (l.transactions.isNotEmpty() || l.transfers.isNotEmpty() || l.budget.isNotEmpty())) return
    runner.ask(
        L("Backup found", "Pronađena rezervna kopija"),
        L("Google Drive has a backup from ${cloudTime(file.modified)}.\nReplace the data in the app with it?",
            "Na Google Drive-u postoji rezervna kopija od ${cloudTime(file.modified)}.\nDa li da njom zamijenim podatke u aplikaciji?"),
    ) {
        runner.launch {
            when (val d = cloud.download(file)) {
                is CloudResult.Failed -> runner.dialog = DialogState(L("Restore backup", "Vrati kopiju"), cloudProblem(d))
                is CloudResult.Ok -> runner.run({ pfcs.importBackup(d.value) }) {
                    update { it.copy(lastCloudBackup = file.modified, lastCloudHash = pfcs.exportBackup().hashCode()) }
                }
            }
        }
    }
}

/** Changes the saved preferences from their current value (safe after slow network steps). */
typealias PrefsUpdate = ((Prefs) -> Prefs) -> Unit

/** Uploads when the data changed since the last backup. Gives true when a backup was written, or the problem. */
suspend fun backupIfChanged(cloud: CloudBackup, pfcs: Pfcs, prefs: Prefs, update: PrefsUpdate, force: Boolean = false): CloudResult<Boolean> {
    val json = pfcs.exportBackup()
    val hash = json.hashCode()
    if (!force && hash == prefs.lastCloudHash) return CloudResult.Ok(false)
    return when (val r = cloud.upload(json)) {
        is CloudResult.Ok -> { update { it.copy(lastCloudBackup = r.value, lastCloudHash = hash) }; CloudResult.Ok(true) }
        is CloudResult.Failed -> r
    }
}

@Composable
fun GoogleDriveCard(pfcs: Pfcs, runner: Runner, cloud: CloudBackup, prefs: Prefs, update: PrefsUpdate) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { block() } finally { busy = false } }
    }

    SectionCard(L("GOOGLE DRIVE", "GOOGLE DRIVE"), accent = BrandBlue) {
        val account = prefs.googleAccount
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(if (account != null) Icons.Filled.CloudDone else Icons.Filled.CloudOff, if (account != null) BrandBlue else MaterialTheme.colorScheme.outline)
            Column(Modifier.weight(1f)) {
                Text(account ?: L("Not connected", "Nije povezano"), fontWeight = FontWeight.SemiBold)
                Text(
                    if (account == null) L("Connect your Google account to keep a backup on your own Google Drive and get it back on a new phone.",
                        "Poveži Google nalog da se rezervna kopija čuva na tvom Google Drive-u i da je vratiš na novom telefonu.")
                    else L("Last backup: ", "Posljednja kopija: ") + (prefs.lastCloudBackup?.let { cloudTime(it) } ?: L("none yet", "još nema")),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        if (account == null) {
            Button(onClick = { work { connectGoogle(cloud, pfcs, runner, update) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(L("Connect Google account", "Poveži Google nalog"))
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(L("Automatic backup", "Automatska kopija"), fontWeight = FontWeight.SemiBold)
                    Text(L("Saves a copy to Drive a few seconds after each change.", "Čuva kopiju na Drive-u nekoliko sekundi poslije svake izmjene."),
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(prefs.cloudAuto, { on -> update { it.copy(cloudAuto = on) } })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    work {
                        when (val r = backupIfChanged(cloud, pfcs, prefs, update, force = true)) {
                            is CloudResult.Ok -> runner.dialog = DialogState(L("Backup saved", "Kopija sačuvana"), L("The backup is on your Google Drive.", "Kopija je na tvom Google Drive-u."))
                            is CloudResult.Failed -> runner.dialog = DialogState(L("Backup", "Rezervna kopija"), cloudProblem(r))
                        }
                    }
                }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(L("Back up now", "Napravi kopiju")) }
                OutlinedButton(onClick = {
                    work {
                        when (val r = cloud.latest()) {
                            is CloudResult.Failed -> runner.dialog = DialogState(L("Restore backup", "Vrati kopiju"), cloudProblem(r))
                            is CloudResult.Ok -> r.value?.let { offerRestore(cloud, it, pfcs, runner, update) }
                                ?: run { runner.dialog = DialogState(L("Restore backup", "Vrati kopiju"), L("There is no backup on Google Drive yet.", "Na Google Drive-u još nema kopije.")) }
                        }
                    }
                }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(L("Restore", "Vrati kopiju")) }
            }
            TextButton(onClick = {
                runner.ask(L("Disconnect", "Odjava"), L("Disconnect $account? The backups stay on your Google Drive.", "Odjaviti $account? Kopije ostaju na tvom Google Drive-u.")) {
                    work { cloud.disconnect(); update { it.copy(googleAccount = null, lastCloudHash = null) } }
                }
            }, enabled = !busy) { Text(L("Disconnect Google account", "Odjavi Google nalog")) }
        }
    }
}
