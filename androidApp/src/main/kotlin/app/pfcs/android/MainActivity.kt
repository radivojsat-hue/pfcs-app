package app.pfcs.android

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.pfcs.core.Pfcs
import app.pfcs.core.Prefs
import app.pfcs.core.PrefsStore
import app.pfcs.data.SqlStore
import app.pfcs.db.PfcsDatabase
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
            .onSuccess { toast("Backup saved.") }
            .onFailure { toast("Backup was NOT saved: ${it.message}") }
    }

    private val openDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val callback = pendingOpen
        pendingOpen = null
        if (uri == null || callback == null) return@registerForActivityResult
        runCatching { contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            .onSuccess(callback)
            .onFailure { toast("The file could not be read: ${it.message}") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pfcs = Engine.get(this)
        val prefs = SharedPrefsStore(applicationContext)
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
                .setTitle("Unlock PFCS")
                .setSubtitle("Use your fingerprint, face or phone PIN")
                .setAllowedAuthenticators(authenticators)
                .build(),
        )
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}

/** App preferences, kept in Android SharedPreferences (not in the backup). */
class SharedPrefsStore(context: Context) : PrefsStore {
    private val sp = context.getSharedPreferences("pfcs_prefs", Context.MODE_PRIVATE)
    override fun load() = Prefs.decode(sp.getString("prefs", null))
    override fun save(p: Prefs) { sp.edit().putString("prefs", p.encode()).apply() }
}

/** One engine per app process, so screen rotation keeps the same data. */
object Engine {
    private var instance: Pfcs? = null

    fun get(activity: FragmentActivity): Pfcs = instance ?: run {
        val driver = AndroidSqliteDriver(PfcsDatabase.Schema, activity.applicationContext, "pfcs.db")
        Pfcs(SqlStore(driver), { Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()) }).also { instance = it }
    }
}
