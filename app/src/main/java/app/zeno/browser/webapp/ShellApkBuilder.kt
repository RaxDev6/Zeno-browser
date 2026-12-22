/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.content.Context
import android.util.Log
import com.android.apksig.ApkSigner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Builds and signs a per-site shell APK on-device from the packaged :shell template APK.
 * Rewrites binary AndroidManifest.xml (package, label, versionCode, target Zeno package),
 * replaces adaptive icon PNG layers, preserves 4-byte alignment for STORED entries, and
 * signs with apksig (v1 + v2) using the key in Android Keystore.
 */
object ShellApkBuilder {
    private const val TAG = "ZenoShellApkBuilder"
    const val TEMPLATE_ASSET_NAME = "zeno-shell-template.apk"
    private const val TEMPLATE_PACKAGE_DEBUG = "app.zeno.shell.debug"
    private const val TEMPLATE_PACKAGE_RELEASE = "app.zeno.shell"
    private const val TEMPLATE_LABEL = "Zeno Shell"
    private const val TEMPLATE_TARGET_DEBUG = "app.zeno.browser.debug"
    private const val TEMPLATE_TARGET_RELEASE = "app.zeno.browser"

    private const val ENTRY_MANIFEST = "AndroidManifest.xml"
    private const val ENTRY_FG_ICON = "res/drawable-nodpi-v4/ic_launcher_foreground.png"
    private const val ENTRY_FG_ICON_ALT = "res/drawable-nodpi/ic_launcher_foreground.png"
    private const val ENTRY_BG_ICON = "res/drawable-nodpi-v4/ic_launcher_background.png"
    private const val ENTRY_BG_ICON_ALT = "res/drawable-nodpi/ic_launcher_background.png"

    data class BuildRequest(
        val packageName: String,
        val appName: String,
        val versionCode: Int,
        val targetZenoPackage: String,
        val foregroundPng: ByteArray,
        val backgroundPng: ByteArray,
    )

    data class BuildResult(
        val apkFile: File,
        val certSha256Hex: String,
    )

    @Suppress("DEPRECATION")
    fun buildAndSign(context: Context, request: BuildRequest): BuildResult {
        val workDir = File(context.cacheDir, "shell_apk_builds").apply { mkdirs() }
        val unsignedApk = File(workDir, "${request.packageName}-unsigned.apk")
        val signedApk = File(workDir, "${request.packageName}-signed.apk")
        if (unsignedApk.exists()) unsignedApk.delete()
        if (signedApk.exists()) signedApk.delete()

        try {
            repackageTemplate(context, request, unsignedApk)
            val signingMaterial = ShellKeyStore.getOrCreateSigningMaterial()
            val signerConfig = ApkSigner.SignerConfig.Builder(
                "ZENO_SHELL",
                signingMaterial.privateKey,
                listOf(signingMaterial.certificate),
            ).build()

            ApkSigner.Builder(listOf(signerConfig))
                .setInputApk(unsignedApk)
                .setOutputApk(signedApk)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(false)
                .setMinSdkVersion(30)
                .build()
                .sign()

            return BuildResult(
                apkFile = signedApk,
                certSha256Hex = signingMaterial.certSha256Hex,
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to build or sign shell APK for ${request.packageName}", e)
            signedApk.delete()
            throw e
        } finally {
            unsignedApk.delete()
        }
    }

    private fun repackageTemplate(context: Context, request: BuildRequest, outFile: File) {
        val stringReplacements = mapOf(
            TEMPLATE_PACKAGE_DEBUG to request.packageName,
            TEMPLATE_PACKAGE_RELEASE to request.packageName,
            TEMPLATE_LABEL to request.appName,
            TEMPLATE_TARGET_DEBUG to request.targetZenoPackage,
            TEMPLATE_TARGET_RELEASE to request.targetZenoPackage,
        )

        val entries = mutableListOf<TemplateEntry>()
        context.assets.open(TEMPLATE_ASSET_NAME).use { assetIn ->
            ZipInputStream(assetIn).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name
                    if (entry.isDirectory || isSignatureEntry(name)) {
                        zis.closeEntry()
                        continue
                    }
                    val rawBytes = zis.readBytes()
                    zis.closeEntry()

                    val finalBytes = when {
                        name == ENTRY_MANIFEST ->
                            AxmlPatcher.patch(rawBytes, stringReplacements, request.versionCode)
                        name == ENTRY_FG_ICON || name == ENTRY_FG_ICON_ALT || isPlaceholderPng(name, rawBytes, 109) ->
                            request.foregroundPng
                        name == ENTRY_BG_ICON || name == ENTRY_BG_ICON_ALT || isPlaceholderPng(name, rawBytes, 108) ->
                            request.backgroundPng
                        else -> rawBytes
                    }

                    val forceStored = name == "resources.arsc" || name.endsWith(".png")
                    val useStored = forceStored || entry.method == ZipEntry.STORED
                    entries.add(TemplateEntry(name, finalBytes, useStored))
                }
            }
        }

        // Write all STORED entries first so their data offsets are strictly 4-byte aligned.
        val storedFirst = entries.sortedByDescending { it.stored }
        FileOutputStream(outFile).use { fos ->
            var currentOffset = 0L
            ZipOutputStream(fos).use { zos ->
                for (item in storedFirst) {
                    val outEntry = ZipEntry(item.name)
                    if (item.stored) {
                        outEntry.method = ZipEntry.STORED
                        outEntry.size = item.bytes.size.toLong()
                        outEntry.compressedSize = item.bytes.size.toLong()
                        outEntry.crc = computeCrc32(item.bytes)
                        val nameLen = item.name.toByteArray(Charsets.UTF_8).size
                        // Local file header is 30 bytes + nameLen + extraLen.
                        val dataStartWithoutExtra = currentOffset + 30L + nameLen
                        val pad = ((4L - (dataStartWithoutExtra % 4L)) % 4L).toInt()
                        if (pad > 0) {
                            outEntry.extra = ByteArray(pad)
                        }
                        zos.putNextEntry(outEntry)
                        zos.write(item.bytes)
                        zos.closeEntry()
                        currentOffset = dataStartWithoutExtra + pad + item.bytes.size
                    } else {
                        outEntry.method = ZipEntry.DEFLATED
                        zos.putNextEntry(outEntry)
                        zos.write(item.bytes)
                        zos.closeEntry()
                    }
                }
            }
        }
    }

    private fun isPlaceholderPng(entryName: String, bytes: ByteArray, expectedWidth: Int): Boolean {
        if (!entryName.startsWith("res/") || !entryName.endsWith(".png")) return false
        if (bytes.size < 24) return false
        // Check PNG signature (89 50 4E 47) and IHDR width (big-endian uint32 at offset 16).
        if (bytes[0] != 0x89.toByte() || bytes[1] != 0x50.toByte() ||
            bytes[2] != 0x4E.toByte() || bytes[3] != 0x47.toByte()
        ) {
            return false
        }
        val width = ((bytes[16].toInt() and 0xFF) shl 24) or
            ((bytes[17].toInt() and 0xFF) shl 16) or
            ((bytes[18].toInt() and 0xFF) shl 8) or
            (bytes[19].toInt() and 0xFF)
        return width == expectedWidth
    }

    private fun isSignatureEntry(name: String): Boolean {
        if (!name.startsWith("META-INF/")) return false
        val upper = name.uppercase()
        return upper.endsWith(".MF") ||
            upper.endsWith(".RSA") ||
            upper.endsWith(".DSA") ||
            upper.endsWith(".EC") ||
            upper.endsWith(".SF")
    }

    private fun computeCrc32(bytes: ByteArray): Long {
        val crc = CRC32()
        crc.update(bytes)
        return crc.value
    }

    private data class TemplateEntry(
        val name: String,
        val bytes: ByteArray,
        val stored: Boolean,
    )
}

/**
 * Minimal binary AndroidManifest.xml (AXML) patcher:
 * - Replaces strings in the string pool (UTF-8 or UTF-16LE) and recalculates chunk sizes/offsets.
 * - Updates android:versionCode on the root <manifest> element.
 */
private object AxmlPatcher {
    private const val CHUNK_AXML_FILE = 0x00080003
    private const val CHUNK_STRING_POOL = 0x001C0001
    private const val CHUNK_RESOURCE_IDS = 0x00080180
    private const val CHUNK_START_ELEMENT = 0x00100102
    private const val FLAG_UTF8 = 1 shl 8
    private const val ATTR_TYPE_INT_DEC = 0x10
    private const val RES_ID_VERSION_CODE = 0x0101021b

    fun patch(
        data: ByteArray,
        stringReplacements: Map<String, String>,
        newVersionCode: Int,
    ): ByteArray {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val fileType = buf.getInt(0)
        if (fileType != CHUNK_AXML_FILE) {
            return data
        }

        val spOffset = 8
        val spType = buf.getInt(spOffset)
        val spChunkSize = buf.getInt(spOffset + 4)
        if (spType != CHUNK_STRING_POOL) {
            return data
        }

        val stringCount = buf.getInt(spOffset + 8)
        val styleCount = buf.getInt(spOffset + 12)
        val flags = buf.getInt(spOffset + 16)
        val stringsStart = buf.getInt(spOffset + 20)
        val stylesStart = buf.getInt(spOffset + 24)
        val isUtf8 = (flags and FLAG_UTF8) != 0

        val stringsDataBase = spOffset + stringsStart
        val originalStrings = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val strRelOffset = buf.getInt(spOffset + 28 + i * 4)
            val pos = stringsDataBase + strRelOffset
            originalStrings.add(if (isUtf8) readUtf8(data, pos) else readUtf16(data, pos))
        }

        val patchedStrings = originalStrings.map { original ->
            stringReplacements[original] ?: original
        }

        val stylesBytes = if (styleCount > 0 && stylesStart > 0) {
            data.copyOfRange(spOffset + stylesStart, spOffset + spChunkSize)
        } else {
            ByteArray(0)
        }

        val rebuiltStringPool = buildStringPool(patchedStrings, styleCount, isUtf8, stylesBytes, buf, spOffset, stringCount)

        // Tail contains resource ID map + XML tree chunks.
        val tailOffset = spOffset + spChunkSize
        val tail = data.copyOfRange(tailOffset, data.size)
        patchVersionCodeInTail(tail, newVersionCode)

        val totalSize = 8 + rebuiltStringPool.size + tail.size
        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(CHUNK_AXML_FILE)
            putInt(totalSize)
            put(rebuiltStringPool)
            put(tail)
        }.array()
    }

    private fun buildStringPool(
        strings: List<String>,
        styleCount: Int,
        isUtf8: Boolean,
        stylesBytes: ByteArray,
        origBuf: ByteBuffer,
        spOffset: Int,
        stringCount: Int,
    ): ByteArray {
        val headerSize = 28
        val offsetsSize = (strings.size + styleCount) * 4
        val stringsStart = headerSize + offsetsSize
        val strData = ByteArrayOutputStream()
        val strOffsets = IntArray(strings.size)

        for (i in strings.indices) {
            strOffsets[i] = strData.size()
            if (isUtf8) {
                writeUtf8(strData, strings[i])
            } else {
                writeUtf16(strData, strings[i])
            }
        }

        // Pad string data to 4-byte boundary.
        while (strData.size() % 4 != 0) {
            strData.write(0)
        }

        val rawStrBytes = strData.toByteArray()
        val stylesStart = if (styleCount > 0) stringsStart + rawStrBytes.size else 0
        val totalChunkSize = stringsStart + rawStrBytes.size + stylesBytes.size
        val flags = if (isUtf8) FLAG_UTF8 else 0

        return ByteBuffer.allocate(totalChunkSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(CHUNK_STRING_POOL)
            putInt(totalChunkSize)
            putInt(strings.size)
            putInt(styleCount)
            putInt(flags)
            putInt(stringsStart)
            putInt(stylesStart)
            for (off in strOffsets) putInt(off)
            for (s in 0 until styleCount) {
                putInt(origBuf.getInt(spOffset + 28 + stringCount * 4 + s * 4))
            }
            put(rawStrBytes)
            put(stylesBytes)
        }.array()
    }

    private fun patchVersionCodeInTail(tail: ByteArray, newVersionCode: Int) {
        val buf = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
        var resIds: IntArray? = null
        var offset = 0
        while (offset + 8 <= tail.size) {
            val type = buf.getInt(offset)
            val size = buf.getInt(offset + 4)
            if (size <= 0 || offset + size > tail.size) break

            if (type == CHUNK_RESOURCE_IDS) {
                val count = (size - 8) / 4
                resIds = IntArray(count) { i -> buf.getInt(offset + 8 + i * 4) }
            } else if (type == CHUNK_START_ELEMENT && resIds != null) {
                val attrStart = buf.getShort(offset + 24).toInt() and 0xFFFF
                val attrSize = buf.getShort(offset + 26).toInt() and 0xFFFF
                val attrCount = buf.getShort(offset + 28).toInt() and 0xFFFF
                var attrOffset = offset + 16 + attrStart
                for (i in 0 until attrCount) {
                    if (attrOffset + 20 > tail.size) break
                    val nameIdx = buf.getInt(attrOffset + 4)
                    val valueType = buf.get(attrOffset + 15).toInt() and 0xFF
                    if (nameIdx in resIds.indices &&
                        resIds[nameIdx] == RES_ID_VERSION_CODE &&
                        valueType == ATTR_TYPE_INT_DEC
                    ) {
                        buf.putInt(attrOffset + 16, newVersionCode)
                        return
                    }
                    attrOffset += attrSize
                }
            }
            offset += size
        }
    }

    private fun readUtf8(data: ByteArray, start: Int): String {
        var pos = start
        // char length (1 or 2 bytes)
        var u16Len = data[pos++].toInt() and 0xFF
        if ((u16Len and 0x80) != 0) {
            pos++
        }
        // byte length (1 or 2 bytes)
        var byteLen = data[pos++].toInt() and 0xFF
        if ((byteLen and 0x80) != 0) {
            byteLen = ((byteLen and 0x7F) shl 8) or (data[pos++].toInt() and 0xFF)
        }
        return String(data, pos, byteLen, Charsets.UTF_8)
    }

    private fun writeUtf8(out: ByteArrayOutputStream, value: String) {
        val utf8 = value.toByteArray(Charsets.UTF_8)
        writeUtf8Len(out, value.length)
        writeUtf8Len(out, utf8.size)
        out.write(utf8)
        out.write(0)
    }

    private fun writeUtf8Len(out: ByteArrayOutputStream, len: Int) {
        if (len >= 0x80) {
            out.write(((len shr 8) and 0x7F) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len)
        }
    }

    private fun readUtf16(data: ByteArray, start: Int): String {
        var pos = start
        var len = ((data[pos + 1].toInt() and 0xFF) shl 8) or (data[pos].toInt() and 0xFF)
        pos += 2
        if ((len and 0x8000) != 0) {
            val low = ((data[pos + 1].toInt() and 0xFF) shl 8) or (data[pos].toInt() and 0xFF)
            pos += 2
            len = ((len and 0x7FFF) shl 16) or low
        }
        return String(data, pos, len * 2, Charsets.UTF_16LE)
    }

    private fun writeUtf16(out: ByteArrayOutputStream, value: String) {
        val len = value.length
        if (len >= 0x8000) {
            val hi = ((len shr 16) and 0x7FFF) or 0x8000
            val lo = len and 0xFFFF
            out.write(hi and 0xFF)
            out.write((hi shr 8) and 0xFF)
            out.write(lo and 0xFF)
            out.write((lo shr 8) and 0xFF)
        } else {
            out.write(len and 0xFF)
            out.write((len shr 8) and 0xFF)
        }
        out.write(value.toByteArray(Charsets.UTF_16LE))
        out.write(0)
        out.write(0)
    }
}
