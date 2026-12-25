/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.ui.text.font.FontFamily
import app.zeno.browser.allowDiskReads
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.R
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Scope separating App UI custom fonts from website Browsing custom fonts. */
enum class ZenoFontScope(
    val dirName: String,
    val prefsKey: String,
) {
    APP("app", "custom_app_fonts_json"),
    BROWSING("browsing", "custom_browsing_fonts_json"),
}

/** Metadata for a user-imported `.ttf` or `.otf` font stored in app-private storage. */
data class CustomFontEntry(
    val id: String,
    val key: String,
    val name: String,
    val fileName: String,
    val format: String,
    val sha256: String,
    val scope: ZenoFontScope,
)

/** Temporary validated font awaiting user naming, preview confirmation, and save. */
data class ValidatedFontCandidate(
    val tempFile: File,
    val suggestedName: String,
    val extension: String,
    val format: String,
    val sha256: String,
    val fontFamily: FontFamily,
)

/** Result of validating a SAF-selected font document before committing it. */
sealed class FontImportValidationResult {
    data class Success(val candidate: ValidatedFontCandidate) : FontImportValidationResult()
    data class Error(val messageRes: Int) : FontImportValidationResult()
}

/**
 * Handles validation, deduplication, persistence, caching, replacement, and deletion
 * of user-imported `.ttf` and `.otf` fonts in app-private storage.
 */
object ZenoCustomFontStorage {
    private const val PREFS_NAME = "zeno_browser_fonts"
    private const val BASE_DIR = "custom_fonts"
    private const val CACHE_PREVIEW_DIR = "custom_font_preview"
    private const val MAX_FONT_BYTES = 15L * 1024L * 1024L
    private const val MIN_SFNT_BYTES = 12L

    private val familyCache = ConcurrentHashMap<String, FontFamily>()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun scopeDir(context: Context, scope: ZenoFontScope): File =
        File(File(context.applicationContext.filesDir, BASE_DIR), scope.dirName).apply {
            if (!exists()) mkdirs()
        }

    private fun previewDir(context: Context): File =
        File(context.applicationContext.cacheDir, CACHE_PREVIEW_DIR).apply {
            if (!exists()) mkdirs()
        }

    fun keyFor(scope: ZenoFontScope, id: String): String = "custom_${scope.dirName}_$id"

    fun fontFile(context: Context, entry: CustomFontEntry): File =
        File(scopeDir(context, entry.scope), entry.fileName)

    fun loadEntries(context: Context, scope: ZenoFontScope): List<CustomFontEntry> {
        val raw = allowDiskReads { prefs(context).getString(scope.prefsKey, null) } ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val result = mutableListOf<CustomFontEntry>()
            val dir = scopeDir(context, scope)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                val fileName = obj.optString("fileName").takeIf { it.isNotBlank() } ?: continue
                val format = obj.optString("format").takeIf { it == "opentype" || it == "truetype" } ?: "truetype"
                val sha256 = obj.optString("sha256")
                val file = File(dir, fileName)
                if (file.exists() && file.length() > MIN_SFNT_BYTES) {
                    result.add(
                        CustomFontEntry(
                            id = id,
                            key = keyFor(scope, id),
                            name = name,
                            fileName = fileName,
                            format = format,
                            sha256 = sha256,
                            scope = scope,
                        ),
                    )
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun saveEntries(context: Context, scope: ZenoFontScope, entries: List<CustomFontEntry>) {
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("name", entry.name)
                    .put("fileName", entry.fileName)
                    .put("format", entry.format)
                    .put("sha256", entry.sha256),
            )
        }
        prefs(context).edit().putString(scope.prefsKey, array.toString()).apply()
    }

    fun loadFontFamily(context: Context, entry: CustomFontEntry): FontFamily? {
        val cacheKey = "${entry.key}:${entry.sha256}"
        familyCache[cacheKey]?.let { return it }
        val file = fontFile(context, entry)
        if (!file.exists() || file.length() <= MIN_SFNT_BYTES) return null
        val typeface = runCatching { allowDiskReads { Typeface.createFromFile(file) } }.getOrNull() ?: return null
        val family = FontFamily(typeface)
        familyCache[cacheKey] = family
        return family
    }

    fun buildDataUrl(context: Context, entry: CustomFontEntry): Pair<String, String>? {
        val file = fontFile(context, entry)
        if (!file.exists() || file.length() <= MIN_SFNT_BYTES) return null
        return runCatching {
            val bytes = allowDiskReads { file.readBytes() }
            val mime = if (entry.format == "opentype") "font/otf" else "font/ttf"
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:$mime;base64,$encoded" to entry.format
        }.getOrNull()
    }

    fun validateFromUri(
        context: Context,
        uri: Uri,
        scope: ZenoFontScope,
        excludingId: String? = null,
    ): FontImportValidationResult {
        val appContext = context.applicationContext
        val displayName = resolveDisplayName(appContext, uri)
        val extFromName = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        if (extFromName.isNotEmpty() && extFromName != "ttf" && extFromName != "otf") {
            return FontImportValidationResult.Error(R.string.zeno_custom_font_error_invalid_format)
        }

        val tempFile = File(previewDir(appContext), "preview_${UUID.randomUUID()}.font")
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            val input =
                appContext.contentResolver.openInputStream(uri)
                    ?: return FontImportValidationResult.Error(R.string.zeno_custom_font_error_unreadable)

            input.use { stream ->
                FileOutputStream(tempFile).use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_FONT_BYTES) {
                            tempFile.delete()
                            return FontImportValidationResult.Error(R.string.zeno_custom_font_error_too_large)
                        }
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                    }
                }
            }

            if (totalBytes <= MIN_SFNT_BYTES) {
                tempFile.delete()
                return FontImportValidationResult.Error(R.string.zeno_custom_font_error_corrupted)
            }

            val detected = detectFontFormat(tempFile, totalBytes)
            if (detected == null) {
                tempFile.delete()
                return FontImportValidationResult.Error(R.string.zeno_custom_font_error_invalid_format)
            }
            val (extension, format) = detected

            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val existingEntries = loadEntries(appContext, scope)
            if (existingEntries.any { it.sha256 == sha256 && it.id != excludingId }) {
                tempFile.delete()
                return FontImportValidationResult.Error(R.string.zeno_custom_font_error_duplicate)
            }

            val renamedTemp = File(previewDir(appContext), "preview_${UUID.randomUUID()}.$extension")
            if (!tempFile.renameTo(renamedTemp)) {
                tempFile.copyTo(renamedTemp, overwrite = true)
                tempFile.delete()
            }

            val typeface =
                runCatching { Typeface.createFromFile(renamedTemp) }.getOrNull()
                    ?: run {
                        renamedTemp.delete()
                        return FontImportValidationResult.Error(R.string.zeno_custom_font_error_corrupted)
                    }

            val suggestedName = cleanDisplayName(displayName, extension)
            FontImportValidationResult.Success(
                ValidatedFontCandidate(
                    tempFile = renamedTemp,
                    suggestedName = suggestedName,
                    extension = extension,
                    format = format,
                    sha256 = sha256,
                    fontFamily = FontFamily(typeface),
                ),
            )
        } catch (_: Exception) {
            tempFile.delete()
            FontImportValidationResult.Error(R.string.zeno_custom_font_error_corrupted)
        }
    }

    fun commitImport(
        context: Context,
        scope: ZenoFontScope,
        candidate: ValidatedFontCandidate,
        customName: String,
        replaceEntryId: String? = null,
    ): CustomFontEntry {
        val appContext = context.applicationContext
        val dir = scopeDir(appContext, scope)
        val entries = loadEntries(appContext, scope).toMutableList()
        val trimmedName = customName.trim().ifEmpty { candidate.suggestedName }

        val targetId = replaceEntryId ?: UUID.randomUUID().toString()
        val newFileName = "$targetId.${candidate.extension}"
        val targetFile = File(dir, newFileName)

        candidate.tempFile.copyTo(targetFile, overwrite = true)
        candidate.tempFile.delete()

        val entry =
            CustomFontEntry(
                id = targetId,
                key = keyFor(scope, targetId),
                name = trimmedName,
                fileName = newFileName,
                format = candidate.format,
                sha256 = candidate.sha256,
                scope = scope,
            )

        val existingIndex = entries.indexOfFirst { it.id == targetId }
        if (existingIndex >= 0) {
            val old = entries[existingIndex]
            if (old.fileName != newFileName) {
                File(dir, old.fileName).delete()
            }
            familyCache.remove("${old.key}:${old.sha256}")
            entries[existingIndex] = entry
        } else {
            entries.add(entry)
        }

        familyCache["${entry.key}:${entry.sha256}"] = candidate.fontFamily
        saveEntries(appContext, scope, entries)
        return entry
    }

    fun deleteEntry(context: Context, scope: ZenoFontScope, entryId: String) {
        val appContext = context.applicationContext
        val dir = scopeDir(appContext, scope)
        val entries = loadEntries(appContext, scope).toMutableList()
        val index = entries.indexOfFirst { it.id == entryId }
        if (index >= 0) {
            val removed = entries.removeAt(index)
            File(dir, removed.fileName).delete()
            familyCache.remove("${removed.key}:${removed.sha256}")
            saveEntries(appContext, scope, entries)
        }
    }

    fun discardCandidate(candidate: ValidatedFontCandidate?) {
        candidate?.tempFile?.delete()
    }

    private fun detectFontFormat(file: File, totalBytes: Long): Pair<String, String>? {
        val header = ByteArray(12)
        val read = file.inputStream().use { it.read(header) }
        if (read < 12) return null

        val isTrueType =
            (header[0] == 0x00.toByte() && header[1] == 0x01.toByte() && header[2] == 0x00.toByte() && header[3] == 0x00.toByte()) ||
                (header[0] == 't'.code.toByte() && header[1] == 'r'.code.toByte() && header[2] == 'u'.code.toByte() && header[3] == 'e'.code.toByte()) ||
                (header[0] == 't'.code.toByte() && header[1] == 'y'.code.toByte() && header[2] == 'p'.code.toByte() && header[3] == '1'.code.toByte())

        val isOpenType =
            header[0] == 'O'.code.toByte() && header[1] == 'T'.code.toByte() && header[2] == 'T'.code.toByte() && header[3] == 'O'.code.toByte()

        if (!isTrueType && !isOpenType) return null

        val numTables = ((header[4].toInt() and 0xFF) shl 8) or (header[5].toInt() and 0xFF)
        if (numTables <= 0 || totalBytes < 12L + numTables * 16L) return null

        return if (isOpenType) "otf" to "opentype" else "ttf" to "truetype"
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()

    private fun cleanDisplayName(rawName: String?, extension: String): String {
        val base =
            rawName
                ?.removeSuffix(".$extension")
                ?.removeSuffix(".${extension.uppercase()}")
                ?.replace('_', ' ')
                ?.replace('-', ' ')
                ?.trim()
                .orEmpty()
        return base.ifEmpty { "Custom Font" }
    }
}
