package app.pfcs.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pfcs.core.L
import app.pfcs.core.Pfcs
import app.pfcs.resources.Res
import app.pfcs.resources.sojka_logo
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

private class IntroPage(val title: String, val text: String, val icon: ImageVector?, val color: Color)

private fun pages(withCloud: Boolean) = listOfNotNull(
    IntroPage(
        L("Why Sojka?", "Zašto Sojka?"),
        L("In autumn the jay hides acorns, so it has food for the winter. The ones it forgets grow into oaks.\n\n" +
            "Money works the same way: put a little aside today and tomorrow is safer. Sojka helps you see where your money goes and plan ahead.",
            "Sojka u jesen sakriva žireve, da bi imala hrane za zimu. Od onih koje zaboravi izrastu hrastovi.\n\n" +
                "Tako je i sa novcem: malo odvojiš danas, pa je sutra sigurnije. Sojka ti pomaže da vidiš gdje ti novac odlazi i da planiraš unaprijed."),
        null, BrandBlue,
    ),
    IntroPage(
        L("Four kinds of entries", "Četiri vrste unosa"),
        L("Income: money coming in.\nExpense: money going out.\nRefund: money returned for an earlier expense.\nTransfer: money moving between your own accounts, with an optional bank fee.\n\n" +
            "Tap “Add” to record one. Tap an entry in “Transactions” to edit, copy or void it.",
            "Prihod: novac koji dolazi.\nTrošak: novac koji odlazi.\nPovrat: novac vraćen za raniji trošak.\nPrenos: novac između tvojih računa, uz eventualnu proviziju banke.\n\n" +
                "Dodirni „Dodaj“ za novi unos. Dodirni unos u „Transakcijama“ da ga izmijeniš, kopiraš ili poništiš."),
        Icons.Filled.SwapVert, TransferColor,
    ),
    IntroPage(
        L("Budget and overview", "Budžet i pregled"),
        L("In “Budget”, plan how much you want to spend in each category this month and see how much of your income is allocated.\n\n" +
            "The “Dashboard” shows your balances, the month's income and expenses, a chart of expenses by category and the last 12 months.",
            "U „Budžetu“ isplaniraj koliko želiš da potrošiš po kategorijama ovog mjeseca i vidi koliko je prihoda raspodijeljeno.\n\n" +
                "„Pregled“ pokazuje stanja računa, prihode i troškove mjeseca, grafikon troškova po kategorijama, kao i prihode i troškove u posljednjih 12 mjeseci."),
        Icons.Filled.PieChart, Coral,
    ),
    IntroPage(
        L("Getting started", "Za početak"),
        L("1. Accounts: set each account's opening balance.\n2. “Settings > Money”: choose your currency. It is locked after the first entry.\n3. Add your first entry.\n\n" +
            "Your data stays on your phone. “Help” (?) explains everything in more detail.",
            "1. Računi: unesi početno stanje svakog računa.\n2. „Postavke > Novac“: izaberi valutu. Ona se zaključava poslije prvog unosa.\n3. Dodaj prvi unos.\n\n" +
                "Podaci ostaju na tvom telefonu. „Pomoć“ (?) sve objašnjava detaljnije."),
        Icons.Filled.Flag, IncomeColor,
    ),
    if (!withCloud) null else IntroPage(
        L("Back up to Google Drive", "Kopija na Google Drive-u"),
        L("Connect your Google account and Sojka keeps a backup on your own Google Drive. If you change phones, connect the same account and your data comes back.\n\n" +
            "You can also do this later in “Settings”.",
            "Poveži Google nalog i Sojka će čuvati rezervnu kopiju na tvom Google Drive-u. Ako promijeniš telefon, poveži isti nalog i podaci se vraćaju.\n\n" +
                "Ovo možeš uraditi i kasnije, u „Postavkama“."),
        Icons.Filled.CloudUpload, BrandBlue,
    ),
)

/** Pages shown at the first start (and from Help). [onDone] closes them. */
@Composable
fun IntroScreen(pfcs: Pfcs, runner: Runner, platform: Platform, update: PrefsUpdate, onDone: () -> Unit) {
    val cloud = platform.cloud
    val list = remember { pages(cloud != null) }
    val pager = rememberPagerState { list.size }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val last = pager.currentPage == list.size - 1
    SystemBack(pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }

    Column(Modifier.fillMaxSize().background(Color.White).padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (!last) TextButton(onClick = onDone) { Text(L("Skip", "Preskoči"), color = BrandNavy) }
            else Spacer(Modifier.height(48.dp))
        }
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            val p = list[i]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (p.icon == null) {
                    Image(painterResource(Res.drawable.sojka_logo), "Sojka", Modifier.fillMaxWidth(0.8f))
                } else {
                    Box(Modifier.size(120.dp).clip(CircleShape).background(p.color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        Icon(p.icon, null, Modifier.size(60.dp), tint = p.color)
                    }
                }
                Spacer(Modifier.height(32.dp))
                Text(p.title, fontFamily = brandFont(), fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = BrandNavy, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(p.text, style = MaterialTheme.typography.bodyLarge, color = Color(0xFF3A4458), lineHeight = 24.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
            list.indices.forEach { i ->
                Box(Modifier.padding(4.dp).size(if (i == pager.currentPage) 10.dp else 8.dp).clip(CircleShape)
                    .background(if (i == pager.currentPage) BrandBlue else BrandNavy.copy(alpha = 0.2f)))
            }
        }
        if (last && cloud != null) {
            Button(onClick = {
                if (busy) return@Button
                busy = true
                scope.launch {
                    try {
                        connectGoogle(cloud, pfcs, runner, update)
                    } finally { busy = false }
                    onDone()
                }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(L("Connect Google account", "Poveži Google nalog")) }
            OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(52.dp)) { Text(L("Later", "Kasnije")) }
        } else {
            Button(onClick = {
                if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (last) L("Start", "Počni") else L("Next", "Dalje"))
            }
        }
    }
}
