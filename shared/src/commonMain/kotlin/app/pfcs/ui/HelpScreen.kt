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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import app.pfcs.core.Fmt
import app.pfcs.core.I18n
import app.pfcs.core.L
import app.pfcs.core.Lang

/** Help texts, shown in the Help screen and in the (i) tips next to fields. Works without internet. */
object Help {
    val REFUND: String
        get() = L(
            "Link a refund to the expense it pays back. The refund then uses the category of that expense, " +
                "cannot be dated before it and cannot be larger than what is left to refund.\n\n" +
                "Leave it as “No link” for money back that belongs to no recorded expense; then choose an Expense category.",
            "Poveži povrat sa troškom koji vraća. Povrat tada koristi kategoriju tog troška, " +
                "ne može imati datum prije njega i ne može biti veći od iznosa koji je ostao za povrat.\n\n" +
                "Ostavi „Bez veze“ za novac koji nije vezan ni za jedan uneseni trošak; tada izaberi kategoriju troška.",
        )

    val FEE: String
        get() = L(
            "A fee the bank takes for the transfer. It leaves the account you send from, together with the amount, and counts once, " +
                "as an expense in the category for transfer fees (“Settings > Money”), unless you choose another category here.\n\n" +
                "Leave it empty if there is no fee.",
            "Provizija koju banka naplati za prenos. Skida se sa računa sa kog šalješ novac, zajedno sa iznosom, i računa se jednom, " +
                "kao trošak u kategoriji za provizije („Postavke > Novac“), osim ako ovdje izabereš drugu kategoriju.\n\n" +
                "Ostavi prazno ako provizije nema.",
        )

    val BUDGET: String
        get() = L(
            "Plan one amount per category and month.\n\n" +
                "Empty means “Not budgeted”: there is no plan. 0 means you plan to spend nothing.\n\n" +
                "Typed amounts are yellow until you tap “Save budget”. “Discard” brings back the saved amounts. " +
                "“Copy previous” fills in last month's plan for you to check and save.",
            "Planiraj jedan iznos po kategoriji i mjesecu.\n\n" +
                "Prazno znači „Nije planirano“: plana nema. 0 znači da planiraš da ne potrošiš ništa.\n\n" +
                "Upisani iznosi su žuti dok ne dodirneš „Sačuvaj budžet“. „Odbaci“ vraća sačuvane iznose. " +
                "„Kopiraj prethodni“ popunjava plan prošlog mjeseca, da ga provjeriš i sačuvaš.",
        )

    data class Topic(val title: String, val text: String)

    val TOPICS: List<Topic>
        get() = if (I18n.lang.local) topicsSr().map { Topic(I18n.local(it.title), I18n.local(it.text)) } else topicsEn()

    private fun topicsEn() = listOf(
        Topic(
            "Getting started",
            "1. Accounts: check your accounts. Set each account's opening balance and the date it applies from.\n" +
                "2. “Settings > Money”: choose your currency before the first entry. After that it is locked.\n" +
                "3. Tap “Add” to record money coming in and going out.\n" +
                "4. Budget: plan the month if you want to compare plan and reality.\n" +
                "5. Dashboard: see balances, the month's income and expenses, and the last 12 months.",
        ),
        Topic(
            "The four entry types",
            "Income: money you receive, such as salary. It raises the account balance.\n\n" +
                "Expense: money you spend. It lowers the account balance.\n\n" +
                "Refund: money you get back for something you bought. It raises the balance and lowers your expenses " +
                "in the month you receive it.\n\n" +
                "Transfer: money moving between your own accounts, such as from Main Bank to Savings. " +
                "It is neither income nor expense.",
        ),
        Topic("Refunds", REFUND),
        Topic("Transfers and fees", FEE + "\n\nThe account you send from and the account you send to must be different."),
        Topic(
            "Editing, Void and Restore",
            "Tap a record in “Transactions” to see it.\n\n" +
                "“Edit”: change it. It keeps its ID; the type cannot change.\n\n" +
                "“Void”: cancel it. It stays in the history as “Voided” and no longer counts in balances and totals. " +
                "An expense with active refunds can be voided only after its refunds.\n\n" +
                "“Restore”: count a voided record again. Show “Voided” to list them.",
        ),
        Topic(
            "Search and quicker entry",
            "Search in “Transactions” finds records by payee, description, notes, category, account or amount, for example ${Fmt.amountInput(2350)}.\n\n" +
                "When you type a payee in a new entry, Sojka suggests payees you used before. Picking one also fills in the category used for it last time.",
        ),
        Topic("Budget", BUDGET),
        Topic(
            "Recurring entries",
            "For rent, salary, subscriptions and other amounts that come every month.\n\n" +
                "When you save a new entry, switch on “Repeat every month”, or add one in “Accounts” > “Recurring entries”.\n\n" +
                "When its day comes, it appears on the Dashboard under “Due for entry”. “Enter” saves it as it is. " +
                "Tap it for “Skip” (nothing is entered this month) or “Change first” (for example when the bill is different). Nothing is saved without your tap.\n\n" +
                "Tap a recurring entry in “Accounts” to change, pause or delete it. Entries already saved stay.",
        ),
        Topic(
            "Savings goals",
            "On the Dashboard, under “Savings goals”, tap “New goal”: a name, the target amount and, if you like, a deadline.\n\n" +
                "If you keep a separate account for the goal (for example savings), choose it under “Follow an account”: progress is then that account's balance. " +
                "Otherwise add what you put aside with “Put money aside”; your accounts do not change.\n\n" +
                "With a deadline, Sojka shows how much to put aside each month.",
        ),
        Topic(
            "Dashboard",
            "Choose the month with the arrows.\n\n" +
                "Total balance: all accounts today. Income, Expenses and Net: the chosen month. " +
                "Expenses are net: refunds are subtracted and transfer fees are included.\n\n" +
                "Accounts: each active account and its share of the total. Budget: plan against actual per category. " +
                "12 months: income and expenses up to the chosen month.",
        ),
        Topic(
            "Accounts and categories",
            "The “Accounts” tab lists your accounts and categories. Tap one to change it.\n\n" +
                "“Deactivate” hides it from new entries but keeps its history. “Delete” works only for one that was never used.\n\n" +
                "An account's opening date cannot move past its first transaction.",
        ),
        Topic(
            "Your data and backups",
            "Your data is stored on this phone. Sojka has no server of its own.\n\n" +
                "Google Drive (“Settings”): connect your Google account and Sojka keeps a backup on your own Google Drive, in a hidden folder " +
                "only this app can see. It saves a copy a few seconds after each change. On a new phone, connect the same account and " +
                "Sojka offers to bring your data back.\n\n" +
                "Backup file (“Settings > Data”): “Save backup” writes everything to a file; keep it somewhere safe, for example send it to yourself by e-mail. " +
                "“Restore backup” replaces all data in the app with the file.\n\n" +
                "Uninstalling the app deletes the data on the phone, so make a backup first.",
        ),
        Topic(
            "Questions",
            "Why can't I change the currency?\nIt is locked once records exist, because all amounts are in that currency.\n\n" +
                "Why is “Transfer fees” missing from the Expense categories?\nFees are recorded with the transfer they belong to.\n\n" +
                "Why was my date refused?\nA record cannot be dated before the account's opening date. Change the opening date in “Accounts” if needed.\n\n" +
                "The app warned that a balance is below zero. Was it saved?\nYes. The warning is only a reminder.\n\n" +
                "Can the month start on payday?\nYes. In “Settings > Money > Month starts on day” choose the day, for example 5. " +
                "Budget, Dashboard and the 12-month chart then count each month from the 5th to the 4th of the next month. " +
                "The month is named after the month it starts in.\n\n" +
                "How do I change the language?\n“Settings > Appearance > Language”.",
        ),
    )

    private fun topicsSr() = listOf(
        Topic(
            "Prvi koraci",
            "1. Računi: provjeri svoje račune. Za svaki unesi početno stanje i datum od kojeg važi.\n" +
                "2. „Postavke > Novac“: izaberi valutu prije prvog unosa. Poslije toga je zaključana.\n" +
                "3. Dodirni „Dodaj“ da uneseš novac koji dolazi i odlazi.\n" +
                "4. Budžet: isplaniraj mjesec ako želiš da porediš plan i stvarnost.\n" +
                "5. Pregled: stanja računa, prihodi i troškovi mjeseca u posljednjih 12 mjeseci.",
        ),
        Topic(
            "Četiri tipa unosa",
            "Prihod: novac koji primaš, npr. plata. Povećava stanje računa.\n\n" +
                "Trošak: novac koji potrošiš. Smanjuje stanje računa.\n\n" +
                "Povrat: novac koji dobiješ nazad za nešto što si kupio. Povećava stanje i smanjuje troškove " +
                "u mjesecu kada ga primiš.\n\n" +
                "Prenos: novac koji ide između tvojih računa, npr. sa tekućeg na štednju. " +
                "Nije ni prihod ni trošak.",
        ),
        Topic("Povrati", REFUND),
        Topic("Prenosi i provizije", FEE + "\n\nRačun sa kog šalješ i račun na koji šalješ moraju biti različiti."),
        Topic(
            "Izmjena, poništavanje i vraćanje",
            "Dodirni zapis u „Transakcijama“ da ga vidiš.\n\n" +
                "„Izmijeni“: promijeni ga. Zadržava isti ID; tip se ne može promijeniti.\n\n" +
                "„Poništi“: otkaži ga. Ostaje u istoriji kao poništen i više se ne računa u stanja i zbirove. " +
                "Trošak sa aktivnim povratima može se poništiti tek kada se ponište povrati.\n\n" +
                "„Vrati“: ponovo računaj poništen zapis. Izaberi „Poništeni“ da ih vidiš.",
        ),
        Topic(
            "Pretraga i brži unos",
            "Pretraga u „Transakcijama“ nalazi zapise po primaocu, opisu, napomeni, kategoriji, računu ili iznosu, npr. ${Fmt.amountInput(2350)}.\n\n" +
                "Kad u novom unosu kucaš primaoca, Sojka predlaže ranije primaoce. Kad izabereš jednog, popuni se i kategorija korištena zadnji put.",
        ),
        Topic("Budžet", BUDGET),
        Topic(
            "Ponavljajući unosi",
            "Za kiriju, platu, pretplate i druge iznose koji dolaze svaki mjesec.\n\n" +
                "Kad čuvaš novi unos, uključi „Ponavljaj svaki mjesec“, ili ga dodaj u „Računi“ > „Ponavljajući unosi“.\n\n" +
                "Kad dođe njegov dan, pojavi se na Pregledu pod „Za unos“. „Unesi“ ga čuva kakav jeste. " +
                "Dodirni ga za „Preskoči“ (ovaj mjesec se ne unosi) ili „Izmijeni prvo“ (npr. kad je račun drugačiji). Ništa se ne čuva bez tvog dodira.\n\n" +
                "Dodirni ponavljajući unos u „Računima“ da ga izmijeniš, pauziraš ili obrišeš. Već sačuvani unosi ostaju.",
        ),
        Topic(
            "Ciljevi štednje",
            "Na Pregledu, pod „Ciljevi štednje“, dodirni „Novi cilj“: naziv, ciljani iznos i, ako želiš, rok.\n\n" +
                "Ako za cilj imaš poseban račun (npr. štednju), izaberi ga pod „Prati račun“: napredak je tada stanje tog računa. " +
                "Inače ono što odvojiš dodaješ sa „Dodaj ušteđevinu“; računi se ne mijenjaju.\n\n" +
                "Sa rokom, Sojka pokazuje koliko treba odvajati mjesečno.",
        ),
        Topic(
            "Pregled",
            "Mjesec biraš strelicama.\n\n" +
                "Ukupno stanje: svi računi danas. Prihodi, troškovi i razlika: izabrani mjesec. " +
                "Troškovi su neto: povrati se oduzimaju, a provizije za prenos se uračunavaju.\n\n" +
                "Računi: svaki aktivni račun i njegov udio u ukupnom. Budžet: plan i stvarno po kategoriji. " +
                "12 mjeseci: prihodi i troškovi do izabranog mjeseca.",
        ),
        Topic(
            "Računi i kategorije",
            "Kartica „Računi“ prikazuje tvoje račune i kategorije. Dodirni jedan da ga promijeniš.\n\n" +
                "„Deaktiviraj“ ga sklanja iz novih unosa, ali čuva istoriju. „Obriši“ radi samo za ono što nikad nije korišteno.\n\n" +
                "Datum početnog stanja računa ne može biti poslije njegove prve transakcije.",
        ),
        Topic(
            "Tvoji podaci i rezervne kopije",
            "Podaci se čuvaju na ovom telefonu. Sojka nema svoj server.\n\n" +
                "Google Drive („Postavke“): poveži Google nalog i Sojka čuva rezervnu kopiju na tvom Google Drive-u, u skrivenom folderu " +
                "koji vidi samo ova aplikacija. Kopija se pravi nekoliko sekundi poslije svake izmjene. Na novom telefonu poveži isti nalog " +
                "i Sojka će ponuditi da vrati podatke.\n\n" +
                "Kopija u fajlu („Postavke > Podaci“): „Sačuvaj kopiju“ upisuje sve u fajl. Kopiju čuvaj na sigurnom, npr. pošalji je sebi mejlom. " +
                "„Vrati kopiju“ zamjenjuje sve podatke u aplikaciji podacima iz fajla.\n\n" +
                "Deinstaliranjem aplikacije brišu se podaci sa telefona, zato prvo napravi kopiju.",
        ),
        Topic(
            "Česta pitanja",
            "Zašto ne mogu promijeniti valutu?\nZaključana je čim postoje zapisi, jer su svi iznosi u toj valuti.\n\n" +
                "Zašto „Provizije za prenos“ nema među kategorijama troška?\nProvizija se unosi zajedno sa prenosom kojem pripada.\n\n" +
                "Zašto datum nije prihvaćen?\nZapis ne može imati datum prije datuma početnog stanja računa. Po potrebi ga promijeni u „Računima“.\n\n" +
                "Aplikacija je upozorila da je stanje ispod nule. Da li je sačuvano?\nJeste. Upozorenje je samo podsjetnik.\n\n" +
                "Može li mjesec počinjati od dana plate?\nMože. U „Postavke > Novac > Mjesec počinje od dana“ izaberi dan, npr. 5. " +
                "Budžet, pregled i grafikon za 12 mjeseci tada računaju svaki mjesec od 5. do 4. u sljedećem mjesecu. " +
                "Mjesec nosi ime mjeseca u kojem počinje.\n\n" +
                "Kako da promijenim jezik?\n„Postavke > Izgled > Jezik“.",
        ),
    )
}

@Composable
fun HelpScreen(modifier: Modifier = Modifier, onIntro: (() -> Unit)? = null, onTips: (() -> Unit)? = null) {
    var open by rememberSaveable { mutableStateOf(0) }
    ScreenColumn(modifier) {
        Text(L("How Sojka works", "Kako Sojka radi"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (onIntro != null) androidx.compose.material3.OutlinedButton(onClick = onIntro) { Text(L("Show the intro again", "Ponovo prikaži uvod")) }
        if (onTips != null) androidx.compose.material3.OutlinedButton(onClick = onTips) { Text(L("Show the tips again", "Ponovo prikaži savjete")) }
        Help.TOPICS.forEachIndexed { i, t ->
            SectionCard(null, Modifier.animateContentSize()) {
                Row(Modifier.fillMaxWidth().clickable { open = if (open == i) -1 else i }, verticalAlignment = Alignment.CenterVertically) {
                    Text(t.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Icon(if (open == i) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                }
                if (open == i) Column { Text(t.text, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
