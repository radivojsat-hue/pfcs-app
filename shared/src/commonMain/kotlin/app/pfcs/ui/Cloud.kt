package app.pfcs.ui

import app.pfcs.core.Fmt
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Backup to the person's own Google Drive, in the app's hidden folder (only this app can see it).
 * The app works fully without it.
 */
interface CloudBackup {
    /** Asks the person to choose a Google account and allow Drive access. Gives the account's e-mail. */
    suspend fun connect(): CloudResult<String>

    /** Forgets the account and revokes access on this phone. */
    suspend fun disconnect()

    /** Writes [json] as the latest backup. Gives the backup's time, as text from Drive (ISO 8601). */
    suspend fun upload(json: String): CloudResult<String>

    /** The latest backup on Drive, or null when there is none. */
    suspend fun latest(): CloudResult<CloudFile?>

    /** The content of a backup. */
    suspend fun download(file: CloudFile): CloudResult<String>
}

data class CloudFile(val id: String, val modified: String)

sealed interface CloudResult<out T> {
    data class Ok<T>(val value: T) : CloudResult<T>
    /** [notSetUp] = the app is not registered with Google yet (test builds); [cancelled] = the person closed the dialog. */
    data class Failed(val message: String, val notSetUp: Boolean = false, val cancelled: Boolean = false) : CloudResult<Nothing>
}

/** "2026-12-16T14:20:05.123Z" as "16.12.2026 15:20" in the phone's time zone and the chosen date format. */
fun cloudTime(iso: String): String = runCatching {
    val local = Instant.parse(iso).toLocalDateTime(TimeZone.currentSystemDefault())
    Fmt.date(local.date) + " " + local.hour.toString().padStart(2, '0') + ":" + local.minute.toString().padStart(2, '0')
}.getOrElse { iso }
