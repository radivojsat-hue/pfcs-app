package app.pfcs.android

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.pfcs.core.AppLanguage
import app.pfcs.core.Defaults
import app.pfcs.core.I18n
import app.pfcs.core.L
import app.pfcs.core.Lang
import app.pfcs.core.NumberStyle
import app.pfcs.core.Pfcs
import app.pfcs.core.Prefs
import app.pfcs.core.PrefsStore
import app.pfcs.data.SqlStore
import app.pfcs.db.PfcsDatabase
import app.pfcs.ui.CloudBackup
import app.pfcs.ui.PfcsApp
import app.pfcs.ui.Platform
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class MainActivity : FragmentActivity(), Platform {

    private var pendingSave: String? = null
    private var pendingOpen: ((String) -> Unit)? = null

    private val createDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = pendingSave
        pendingSave = null
        if (uri == null || text == null) return@registerForActivityResult
        runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
            .onSuccess { toast(L("Backup saved.", "Kopija je sačuvana.")) }
            .onFailure { toast(L("Backup was NOT saved: ", "Kopija NIJE sačuvana: ") + it.message) }
    }

    private val openDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val callback = pendingOpen
        pendingOpen = null
        if (uri == null || callback == null) return@registerForActivityResult
        runCatching { contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            .onSuccess(callback)
            .onFailure { toast(L("The file could not be read: ", "Fajl nije mogao da se pročita: ") + it.message) }
    }

    private var consent: kotlinx.coroutines.CompletableDeferred<ActivityResult>? = null
    private val consentLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        consent?.complete(r)
        consent = null
    }

    override val cloud: CloudBackup by lazy {
        GoogleDrive(this) { request ->
            val d = kotlinx.coroutines.CompletableDeferred<ActivityResult>()
            consent = d
            consentLauncher.launch(request)
            d.await()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = SharedPrefsStore(applicationContext, phoneLanguage)
        // Android 13+: the per-app language chosen in the phone settings wins.
        if (Build.VERSION.SDK_INT >= 33) {
            val current = prefs.load()
            val fromSystem = systemAppLanguage()
            if (fromSystem != current.language) prefs.save(current.copy(language = fromSystem))
        }
        // The language is known before the first start creates the starting accounts and categories.
        I18n.lang = I18n.resolve(prefs.load().language, phoneLanguage)
        val pfcs = Engine.get(this, Defaults.currencyFor(resources.configuration.locales[0].country))
        setContent { PfcsApp(pfcs, this, prefs) }
    }

    override fun saveFile(fileName: String, text: String) {
        pendingSave = text
        createDoc.launch(fileName)
    }

    override fun openFile(onText: (String) -> Unit) {
        pendingOpen = onText
        openDoc.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }

    override val appVersion: String
        get() = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"

    override val phoneLanguage: String
        get() = resources.configuration.locales[0].toLanguageTag()

    private fun systemAppLanguage(): AppLanguage {
        if (Build.VERSION.SDK_INT < 33) return AppLanguage.System
        val locales = getSystemService(LocaleManager::class.java).applicationLocales
        if (locales.isEmpty) return AppLanguage.System
        return I18n.choiceFor(I18n.resolve(AppLanguage.System, locales[0].toLanguageTag()))
    }

    override fun setAppLanguage(choice: AppLanguage) {
        if (Build.VERSION.SDK_INT < 33) return
        val tags = when (choice) {
            AppLanguage.System -> LocaleList.getEmptyLocaleList()
            AppLanguage.English -> LocaleList.forLanguageTags("en")
            AppLanguage.Srpski -> LocaleList.forLanguageTags("sr-Latn")
            AppLanguage.SrpskiCirilica -> LocaleList.forLanguageTags("sr")
            AppLanguage.Bosanski -> LocaleList.forLanguageTags("bs")
            AppLanguage.Hrvatski -> LocaleList.forLanguageTags("hr")
        }
        getSystemService(LocaleManager::class.java).applicationLocales = tags
    }

    private val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    override val canLock: Boolean
        get() = BiometricManager.from(this).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    override fun authenticate(onResult: (Boolean) -> Unit) {
        if (!canLock) {
            // The screen lock was removed after the app lock was turned on: do not lock the person out.
            onResult(true)
            return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false)
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(L("Unlock Sojka", "Otključaj Sojku"))
                .setSubtitle(L("Use your fingerprint, face or phone PIN", "Koristi otisak prsta, lice ili PIN telefona"))
                .setAllowedAuthenticators(authenticators)
                .build(),
        )
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}

/** App preferences, kept in Android SharedPreferences (not in the backup). */
class SharedPrefsStore(context: Context, private val phoneLanguage: String) : PrefsStore {
    private val sp = context.getSharedPreferences("pfcs_prefs", Context.MODE_PRIVATE)

    /** First start: a phone in Serbian, Bosnian or Croatian gets 1.234,56 amounts. */
    override fun load(): Prefs = sp.getString("prefs", null)?.let { Prefs.decode(it) }
        ?: if (I18n.resolve(AppLanguage.System, phoneLanguage).local) Prefs(numberStyle = NumberStyle.DotComma) else Prefs()
    override fun save(p: Prefs) { sp.edit().putString("prefs", p.encode()).apply() }
}

/** One engine per app process, so screen rotation keeps the same data. */
object Engine {
    private var instance: Pfcs? = null

    fun get(activity: FragmentActivity, currency: String): Pfcs = instance ?: run {
        val driver = AndroidSqliteDriver(PfcsDatabase.Schema, activity.applicationContext, "pfcs.db")
        val now = { Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()) }
        Pfcs(SqlStore(driver), now, { Defaults.ledger(now(), currency) }).also { instance = it }
    }
}
