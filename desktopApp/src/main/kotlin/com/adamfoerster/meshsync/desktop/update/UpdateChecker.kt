package com.adamfoerster.meshsync.desktop.update

import com.adamfoerster.meshsync.desktop.HostOs
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** Where the published versions come from. An interface so tests need no network. */
fun interface VersionSource {
    /** The raw version file, or null when it can't be read (offline, server error). */
    fun fetch(): String?
}

/** Reads the version file over HTTPS; any failure is just "no answer" and the next check tries again. */
class HttpVersionSource(private val url: String = DEFAULT_URL) : VersionSource {
    override fun fetch(): String? = try {
        val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        // The server caches the file for two days; ask for the current copy.
        connection.setRequestProperty("Cache-Control", "no-cache")
        try {
            if (connection.responseCode == 200) connection.inputStream.use { it.readBytes().decodeToString() } else null
        } finally {
            connection.disconnect()
        }
    } catch (e: IOException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    companion object {
        const val DEFAULT_URL = "https://reinoeterno.online/90._assets/reinoeterno.online/meshsync-version.txt"

        /** Page with the Windows and macOS installers, opened by the update notice's Download button. */
        const val DOWNLOAD_PAGE_URL = "https://reinoeterno.online/90._assets/reinoeterno.online/meshsync_-_downloads/"
    }
}

/**
 * Tells whether a newer MeshSync was published for this OS. The version file has one `platform=version`
 * line per platform (`android`, `windows`, `macos`), so a release can reach one platform before the others.
 */
class UpdateChecker(
    private val source: VersionSource,
    private val os: HostOs,
    private val currentVersion: String,
) {
    /** The published version when it is newer than the running one; null otherwise or when unknown. */
    fun check(): String? {
        if (currentVersion.isBlank()) return null
        val text = source.fetch() ?: return null
        return newerVersion(text, os, currentVersion)
    }

    companion object {
        /** Key of [os] in the version file; null for platforms that get no desktop build. */
        fun platformKey(os: HostOs): String? = when (os) {
            HostOs.Windows -> "windows"
            HostOs.MacOs -> "macos"
            HostOs.Other -> null
        }

        /** `key=value` lines, keys lower-cased; blank lines, `#` comments and malformed lines are skipped. */
        fun parse(text: String): Map<String, String> = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val parts = line.split('=', limit = 2)
                if (parts.size != 2) return@mapNotNull null
                val key = parts[0].trim().lowercase()
                val value = parts[1].trim()
                if (key.isEmpty() || value.isEmpty()) null else key to value
            }
            .toMap()

        /** The published version for [os] in [text] if it is newer than [current]. */
        fun newerVersion(text: String, os: HostOs, current: String): String? {
            val key = platformKey(os) ?: return null
            val published = parse(text)[key] ?: return null
            val publishedParts = versionParts(published) ?: return null
            val currentParts = versionParts(current) ?: return null
            return published.takeIf { compare(publishedParts, currentParts) > 0 }
        }

        /**
         * `MAJOR.MINOR.PATCH` as numbers (a leading `v` and a `-suffix`/`+build` are ignored, missing parts are 0),
         * so 1.10.0 is newer than 1.9.0. Null when it is not a version at all.
         */
        fun versionParts(version: String): List<Int>? {
            val core = version.trim().removePrefix("v").substringBefore('-').substringBefore('+')
            val parts = core.split('.').map { it.toIntOrNull() ?: return null }
            if (parts.isEmpty() || parts.size > 3) return null
            return parts + List(3 - parts.size) { 0 }
        }

        private fun compare(a: List<Int>, b: List<Int>): Int =
            a.zip(b).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
    }
}
