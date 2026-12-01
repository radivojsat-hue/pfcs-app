package app.pfcs.android

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.pfcs.core.Pfcs
import app.pfcs.data.SqlStore
import app.pfcs.db.PfcsDatabase
import app.pfcs.ui.PfcsApp
import app.pfcs.ui.Platform
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class MainActivity : ComponentActivity(), Platform {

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
        setContent { PfcsApp(pfcs, this) }
    }

    override fun saveFile(fileName: String, text: String) {
        pendingSave = text
        createDoc.launch(fileName)
    }

    override fun openFile(onText: (String) -> Unit) {
        pendingOpen = onText
        openDoc.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}

/** One engine per app process, so screen rotation keeps the same data. */
object Engine {
    private var instance: Pfcs? = null

    fun get(activity: ComponentActivity): Pfcs = instance ?: run {
        val driver = AndroidSqliteDriver(PfcsDatabase.Schema, activity.applicationContext, "pfcs.db")
        Pfcs(SqlStore(driver), { Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()) }).also { instance = it }
    }
}
