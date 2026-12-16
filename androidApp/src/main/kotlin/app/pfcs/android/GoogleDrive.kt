package app.pfcs.android

import android.app.Activity
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import app.pfcs.ui.CloudBackup
import app.pfcs.ui.CloudFile
import app.pfcs.ui.CloudResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Google Drive backup in the app's hidden folder (scope drive.appdata: this app sees only its own files).
 * One file, overwritten on each backup; Drive keeps earlier revisions.
 */
class GoogleDrive(
    private val activity: Activity,
    /** Shows Google's account and permission screen and gives its result. */
    private val showConsent: suspend (IntentSenderRequest) -> ActivityResult,
) : CloudBackup {

    private var token: String? = null
    private val json = Json { ignoreUnknownKeys = true }

    private class Failure(val result: CloudResult.Failed) : Exception(result.message)

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
    }

    /** An access token; [interactive] allows the account chooser and consent screen. */
    private suspend fun authorize(interactive: Boolean): String {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()
        val client = Identity.getAuthorizationClient(activity)
        var result: AuthorizationResult = try {
            client.authorize(request).await()
        } catch (e: ApiException) {
            throw Failure(failed(e))
        }
        if (result.hasResolution()) {
            if (!interactive) throw Failure(CloudResult.Failed("Google access must be allowed again"))
            val answer = showConsent(IntentSenderRequest.Builder(result.pendingIntent!!.intentSender).build())
            if (answer.resultCode != Activity.RESULT_OK) throw Failure(CloudResult.Failed("cancelled", cancelled = true))
            result = try {
                client.getAuthorizationResultFromIntent(answer.data)
            } catch (e: ApiException) {
                throw Failure(failed(e))
            }
        }
        return result.accessToken?.also { token = it } ?: throw Failure(CloudResult.Failed("no access token"))
    }

    private fun failed(e: ApiException) = when (e.statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR -> CloudResult.Failed("app not registered with Google (code 10)", notSetUp = true)
        CommonStatusCodes.CANCELED -> CloudResult.Failed("cancelled", cancelled = true)
        else -> CloudResult.Failed(e.message ?: "Google error ${e.statusCode}")
    }

    /** Runs [block] with a token; on 401 gets a fresh token once. */
    private suspend fun <T> withToken(interactive: Boolean = false, block: (String) -> T): CloudResult<T> = try {
        val first = token ?: authorize(interactive)
        try {
            CloudResult.Ok(withContext(Dispatchers.IO) { block(first) })
        } catch (e: Unauthorized) {
            token = null
            val fresh = authorize(interactive)
            CloudResult.Ok(withContext(Dispatchers.IO) { block(fresh) })
        }
    } catch (e: Failure) {
        e.result
    } catch (e: IOException) {
        CloudResult.Failed(e.message ?: "network error")
    }

    private class Unauthorized : IOException("401")

    private fun http(token: String, method: String, url: String, body: ByteArray? = null, contentType: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.setRequestProperty("Authorization", "Bearer $token")
            c.connectTimeout = 15000
            c.readTimeout = 30000
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", contentType ?: "application/json; charset=UTF-8")
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            if (code == 401) throw Unauthorized()
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.use { it.readBytes().decodeToString() } ?: ""
            if (code !in 200..299) throw IOException("Drive $code: ${text.take(200)}")
            return text
        } finally {
            c.disconnect()
        }
    }

    private fun find(token: String): CloudFile? {
        val q = URLEncoder.encode("name='$FILE_NAME' and trashed=false", "UTF-8")
        val text = http(token, "GET", "$API/files?spaces=appDataFolder&q=$q&orderBy=modifiedTime%20desc&fields=files(id,modifiedTime)")
        val first = json.parseToJsonElement(text).jsonObject["files"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
        return CloudFile(first["id"]!!.jsonPrimitive.content, first["modifiedTime"]!!.jsonPrimitive.content)
    }

    override suspend fun connect(): CloudResult<String> {
        token = null
        return withToken(interactive = true) { t ->
            val text = http(t, "GET", "$API/about?fields=user(emailAddress)")
            json.parseToJsonElement(text).jsonObject["user"]?.jsonObject?.get("emailAddress")?.jsonPrimitive?.content ?: "Google"
        }
    }

    override suspend fun disconnect() {
        token = null
    }

    override suspend fun upload(json: String): CloudResult<String> = withToken { t ->
        val bytes = json.toByteArray()
        val existing = find(t)
        val text = if (existing != null) {
            http(t, "PATCH", "$UPLOAD/files/${existing.id}?uploadType=media&fields=modifiedTime", bytes, "application/json")
        } else {
            val boundary = "sojka-${System.currentTimeMillis()}"
            val meta = """{"name":"$FILE_NAME","parents":["appDataFolder"],"mimeType":"application/json"}"""
            val body = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
                "--$boundary\r\nContent-Type: application/json\r\n\r\n").toByteArray() + bytes + "\r\n--$boundary--\r\n".toByteArray()
            http(t, "POST", "$UPLOAD/files?uploadType=multipart&fields=modifiedTime", body, "multipart/related; boundary=$boundary")
        }
        this.json.parseToJsonElement(text).jsonObject["modifiedTime"]!!.jsonPrimitive.content
    }

    override suspend fun latest(): CloudResult<CloudFile?> = withToken { t -> find(t) }

    override suspend fun download(file: CloudFile): CloudResult<String> = withToken { t ->
        http(t, "GET", "$API/files/${file.id}?alt=media")
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        const val FILE_NAME = "sojka-backup.json"
        private const val API = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    }
}
