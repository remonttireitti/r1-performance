package fi.remonttireitti.r1.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * SHA-256-tarkistus ladatulle päivitykselle.
 *
 * Päivitys asennetaan vain, jos tiedoston tarkistussumma täsmää manifestin
 * `sha256`-kenttään. Puuttuva tai erilainen summa estää asennuksen.
 */
object UpdateChecksum {
    fun sha256Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(file: File): String = file.inputStream().use { sha256Hex(it) }

    /** Täsmääkö tiedosto odotettuun summaan (kirjainkoko ei merkitse). Puuttuva summa = ei täsmää. */
    fun matches(file: File, expected: String?): Boolean {
        val want = expected?.trim()?.lowercase().orEmpty()
        if (want.length != 64 || !file.isFile) return false
        return sha256Hex(file) == want
    }
}

/** Päivityksen latauksen tulos. */
sealed class ApkDownloadResult {
    data class Ready(val file: File) : ApkDownloadResult()
    data class Failed(val message: String) : ApkDownloadResult()
}

/**
 * Lataa päivitys-APK:n sovelluksen välimuistiin ja tarkistaa sen.
 *
 * Lähde on sama manifestin `apkUrl` kuin ennenkin (bestcool.eu).
 */
object ApkDownloader {
    suspend fun download(info: AppUpdateInfo, dir: File): ApkDownloadResult = withContext(Dispatchers.IO) {
        if (info.apkUrl.isBlank()) return@withContext ApkDownloadResult.Failed("Päivityksen osoite puuttuu.")
        if (info.sha256.isNullOrBlank()) {
            return@withContext ApkDownloadResult.Failed("Päivityksen tarkistussumma puuttuu, joten sitä ei asenneta.")
        }
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "R1-Mittari-${info.versionName}.apk")
        val partial = File(dir, target.name + ".part")
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            if (connection.responseCode !in 200..299) {
                return@withContext ApkDownloadResult.Failed("Lataus epäonnistui (HTTP ${connection.responseCode}).")
            }
            connection.inputStream.use { input -> partial.outputStream().use { input.copyTo(it) } }
        } catch (e: Exception) {
            partial.delete()
            return@withContext ApkDownloadResult.Failed("Lataus epäonnistui: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            connection?.disconnect()
        }
        if (!UpdateChecksum.matches(partial, info.sha256)) {
            partial.delete()
            return@withContext ApkDownloadResult.Failed("Tarkistussumma ei täsmää, joten päivitystä ei asenneta.")
        }
        partial.renameTo(target)
        ApkDownloadResult.Ready(target)
    }
}
