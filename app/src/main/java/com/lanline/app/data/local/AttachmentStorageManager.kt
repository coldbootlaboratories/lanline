package com.lanline.app.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.lanline.app.BuildConfig
import com.lanline.app.data.network.OpenAiJson
import com.lanline.app.domain.model.AttachmentType
import com.lanline.app.domain.model.ChatAttachment
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

/**
 * Prepares and stores chat attachments locally inside LANline's private app directory:
 * - Photos: EXIF orientation fix, downscale to max 1280px longest edge, JPEG compression.
 * - PDFs: Offline local text extraction via pdfbox-android.
 * - Text / code files: Safe UTF-8 read with binary-file guard and sensible character cap.
 */
class AttachmentStorageManager(context: Context) {

    private val appContext = context.applicationContext
    private val attachmentsDir: File by lazy {
        File(appContext.filesDir, ATTACHMENTS_DIR_NAME).apply { mkdirs() }
    }
    private val cameraCacheDir: File by lazy {
        File(appContext.cacheDir, CAMERA_CACHE_DIR_NAME).apply { mkdirs() }
    }
    private val pdfBoxInitialized = AtomicBoolean(false)

    fun initPdfBoxIfNeeded() {
        if (pdfBoxInitialized.compareAndSet(false, true)) {
            runCatching { PDFBoxResourceLoader.init(appContext) }
        }
    }

    /**
     * Creates a temporary camera capture file and returns its FileProvider URI + File handle.
     */
    fun createTempCameraCapture(): Pair<Uri, File> {
        cameraCacheDir.mkdirs()
        val file = File(cameraCacheDir, "capture_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg")
        val uri = FileProvider.getUriForFile(
            appContext,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            file,
        )
        return uri to file
    }

    /**
     * Imports a photo from Photo Picker or Camera, fixing EXIF rotation and compressing cleanly.
     */
    suspend fun importImage(
        uri: Uri,
        fallbackName: String = "Photo.jpg",
        tempSourceToDelete: File? = null,
    ): Result<ChatAttachment> = withContext(Dispatchers.IO) {
        try {
            val rawName = queryDisplayName(uri) ?: fallbackName
            val displayName = ensureExtension(rawName, "jpg")

            val oriented = decodeOrientedBitmap(uri, MAX_IMAGE_DIMENSION_PX)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Could not decode that image. Try another photo."),
                )

            val finalBitmap = scaleDownIfNeeded(oriented, MAX_IMAGE_DIMENSION_PX)
            if (finalBitmap !== oriented) {
                oriented.recycle()
            }

            val id = UUID.randomUUID().toString()
            attachmentsDir.mkdirs()
            val outFile = File(attachmentsDir, "$id.jpg")

            try {
                FileOutputStream(outFile).use { fos ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
                }
            } finally {
                finalBitmap.recycle()
            }

            Result.success(
                ChatAttachment(
                    id = id,
                    type = AttachmentType.IMAGE,
                    displayName = displayName,
                    mimeType = "image/jpeg",
                    localPath = outFile.absolutePath,
                    byteSize = outFile.length(),
                ),
            )
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.message ?: "Failed to attach photo.", t))
        } finally {
            runCatching { tempSourceToDelete?.delete() }
        }
    }

    /**
     * Imports a user-picked file (PDF, text, code, markdown, JSON, CSV, or image fallback).
     */
    suspend fun importFile(uri: Uri): Result<ChatAttachment> = withContext(Dispatchers.IO) {
        try {
            val mimeType = appContext.contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
            val displayName = queryDisplayName(uri) ?: "Document"
            val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)

            // If user picked an image through the file picker, handle it as a photo attachment.
            if (mimeType.startsWith("image/") || ext in IMAGE_EXTENSIONS) {
                return@withContext importImage(uri = uri, fallbackName = displayName)
            }

            val declaredSize = queryFileSize(uri)
            if (declaredSize != null && declaredSize > MAX_RAW_DOCUMENT_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("That file is larger than 20 MB. Please choose a smaller file."),
                )
            }

            if (mimeType == "application/pdf" || ext == "pdf") {
                return@withContext importPdfDocument(uri = uri, displayName = displayName)
            }

            importTextDocument(
                uri = uri,
                displayName = displayName,
                mimeType = mimeType.ifBlank { "text/plain" },
            )
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.message ?: "Failed to attach file.", t))
        }
    }

    private fun importPdfDocument(
        uri: Uri,
        displayName: String,
    ): Result<ChatAttachment> {
        initPdfBoxIfNeeded()

        val bytes = readBoundedBytes(uri, MAX_RAW_DOCUMENT_BYTES)
            ?: return Result.failure(
                IllegalArgumentException("That PDF is larger than 20 MB or could not be opened."),
            )

        val extracted: String
        val pageCount: Int
        try {
            PDDocument.load(bytes).use { doc ->
                if (doc.isEncrypted) {
                    return Result.failure(
                        IllegalArgumentException("Password-protected PDFs cannot be read."),
                    )
                }
                pageCount = doc.numberOfPages
                val stripper = PDFTextStripper().apply {
                    startPage = 1
                    endPage = min(pageCount, MAX_PDF_PAGES)
                }
                extracted = stripper.getText(doc).orEmpty().trim()
            }
        } catch (t: Throwable) {
            return Result.failure(
                IllegalArgumentException("Could not read text from this PDF (${t.message ?: "unsupported format"})."),
            )
        }

        if (extracted.isBlank()) {
            return Result.failure(
                IllegalArgumentException(
                    "This PDF looks like scanned images with no selectable text. Try attaching a screenshot or photo of the page instead.",
                ),
            )
        }

        val wasTruncatedByPages = pageCount > MAX_PDF_PAGES
        val (clippedText, wasTruncatedByChars) = clipExtractedText(extracted)
        val id = UUID.randomUUID().toString()
        attachmentsDir.mkdirs()
        val outFile = File(attachmentsDir, "$id.txt")
        outFile.writeText(clippedText, StandardCharsets.UTF_8)

        return Result.success(
            ChatAttachment(
                id = id,
                type = AttachmentType.TEXT_FILE,
                displayName = displayName,
                mimeType = "application/pdf",
                localPath = outFile.absolutePath,
                byteSize = bytes.size.toLong(),
                charCount = clippedText.length,
                wasTruncated = wasTruncatedByPages || wasTruncatedByChars,
                pageCount = pageCount,
            ),
        )
    }

    private fun importTextDocument(
        uri: Uri,
        displayName: String,
        mimeType: String,
    ): Result<ChatAttachment> {
        val bytes = readBoundedBytes(uri, MAX_RAW_TEXT_BYTES)
            ?: return Result.failure(
                IllegalArgumentException("Could not read file or file is larger than 2 MB."),
            )

        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("That file is empty."))
        }

        if (looksLikeBinary(bytes)) {
            return Result.failure(
                IllegalArgumentException(
                    "\"$displayName\" looks like a binary file. Attach photos, PDFs, or text/code files.",
                ),
            )
        }

        val rawText = String(bytes, StandardCharsets.UTF_8).replace("\uFEFF", "").trim()
        if (rawText.isEmpty()) {
            return Result.failure(IllegalArgumentException("That file contains no readable text."))
        }

        val (clippedText, wasTruncated) = clipExtractedText(rawText)
        val id = UUID.randomUUID().toString()
        attachmentsDir.mkdirs()
        val outFile = File(attachmentsDir, "$id.txt")
        outFile.writeText(clippedText, StandardCharsets.UTF_8)

        return Result.success(
            ChatAttachment(
                id = id,
                type = AttachmentType.TEXT_FILE,
                displayName = displayName,
                mimeType = mimeType,
                localPath = outFile.absolutePath,
                byteSize = bytes.size.toLong(),
                charCount = clippedText.length,
                wasTruncated = wasTruncated,
            ),
        )
    }

    fun readImageBase64DataUrl(attachment: ChatAttachment): String? {
        if (!attachment.isImage) return null
        val file = File(attachment.localPath)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val bytes = file.readBytes()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val mime = attachment.mimeType.ifBlank { "image/jpeg" }
            "data:$mime;base64,$encoded"
        }.getOrNull()
    }

    fun readExtractedText(attachment: ChatAttachment): String? {
        if (attachment.isImage) return null
        val file = File(attachment.localPath)
        if (!file.exists() || !file.isFile) return null
        return runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull()
    }

    fun getAttachmentsDirectory(): File = attachmentsDir.apply { mkdirs() }

    fun clearAllAttachments() {
        val rootCanonical = runCatching { attachmentsDir.canonicalFile }.getOrNull() ?: return
        attachmentsDir.listFiles()?.forEach { file ->
            runCatching {
                val canonical = file.canonicalFile
                if (canonical.parentFile == rootCanonical && canonical.isFile) {
                    canonical.delete()
                }
            }
        }
    }

    /**
     * Copies underlying attachment files to fresh UUID filenames inside `filesDir/attachments/`
     * so a branched conversation owns independent files and deleting either chat never breaks
     * the other.
     */
    suspend fun cloneAttachmentsForBranch(
        attachments: List<ChatAttachment>,
    ): List<ChatAttachment> = withContext(Dispatchers.IO) {
        if (attachments.isEmpty()) return@withContext emptyList()
        attachmentsDir.mkdirs()
        val rootCanonical = runCatching { attachmentsDir.canonicalFile }.getOrNull()
        val cloned = mutableListOf<ChatAttachment>()
        for (att in attachments) {
            val newId = UUID.randomUUID().toString()
            val srcFile = att.localPath.takeIf { it.isNotBlank() }?.let(::File)
            val srcCanonical = srcFile?.let { runCatching { it.canonicalFile }.getOrNull() }
            if (rootCanonical != null &&
                srcCanonical != null &&
                srcCanonical.parentFile == rootCanonical &&
                srcCanonical.exists() &&
                srcCanonical.isFile
            ) {
                val ext = srcCanonical.extension
                    .lowercase(Locale.US)
                    .takeIf { it.isNotBlank() && it.all(Char::isLetterOrDigit) }
                    ?: if (att.isImage) "jpg" else "txt"
                val destFile = File(attachmentsDir, "$newId.$ext")
                val copied = runCatching {
                    srcCanonical.inputStream().use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    true
                }.getOrDefault(false)
                if (copied) {
                    cloned += att.copy(
                        id = newId,
                        localPath = destFile.absolutePath,
                    )
                } else {
                    runCatching { destFile.delete() }
                    cloned += att.copy(id = newId, localPath = "")
                }
            } else {
                cloned += att.copy(id = newId, localPath = "")
            }
        }
        cloned
    }

    fun deleteAttachments(attachments: Collection<ChatAttachment>) {
        if (attachments.isEmpty()) return
        val rootCanonical = runCatching { attachmentsDir.canonicalFile }.getOrNull() ?: return
        attachments.forEach { att ->
            if (att.localPath.isBlank()) return@forEach
            runCatching {
                val target = File(att.localPath).canonicalFile
                if (target.parentFile == rootCanonical && target.exists()) {
                    target.delete()
                }
            }
        }
    }

    private fun decodeOrientedBitmap(uri: Uri, maxDim: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val modern = runCatching {
                val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val srcW = info.size.width
                    val srcH = info.size.height
                    val longest = max(srcW, srcH)
                    if (longest > maxDim && srcW > 0 && srcH > 0) {
                        val ratio = maxDim.toFloat() / longest.toFloat()
                        val targetW = (srcW * ratio).toInt().coerceAtLeast(1)
                        val targetH = (srcH * ratio).toInt().coerceAtLeast(1)
                        decoder.setTargetSize(targetW, targetH)
                    }
                }
            }.getOrNull()
            if (modern != null) return modern
        }

        val orientation = readExifOrientation(uri)
        val decoded = decodeDownsampledBitmap(uri, maxDim) ?: return null
        val oriented = applyExifOrientation(decoded, orientation)
        if (oriented !== decoded) {
            decoded.recycle()
        }
        return oriented
    }

    private fun readExifOrientation(uri: Uri): Int = runCatching {
        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun decodeDownsampledBitmap(uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = appContext.contentResolver.openInputStream(uri) ?: return null
        boundsStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }

        val srcWidth = boundsOpts.outWidth
        val srcHeight = boundsOpts.outHeight
        if (srcWidth <= 0 || srcHeight <= 0) return null

        var sampleSize = 1
        while (max(srcWidth / sampleSize, srcHeight / sampleSize) > maxDim * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decodeStream = appContext.contentResolver.openInputStream(uri) ?: return null
        return decodeStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun readBoundedBytes(uri: Uri, maxBytes: Long): ByteArray? {
        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16_384)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
        return null
    }

    private fun looksLikeBinary(bytes: ByteArray): Boolean {
        val sampleLen = min(bytes.size, 4_096)
        var nonPrintable = 0
        for (i in 0 until sampleLen) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return true
            if (b < 0x09 || (b in 0x0E..0x1F)) {
                nonPrintable++
            }
        }
        return sampleLen > 0 && nonPrintable.toFloat() / sampleLen.toFloat() > 0.15f
    }

    private fun clipExtractedText(text: String): Pair<String, Boolean> {
        if (text.length <= MAX_EXTRACTED_TEXT_CHARS) return text to false
        return text.take(MAX_EXTRACTED_TEXT_CHARS).trimEnd() to true
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
            } else {
                null
            }
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }

    private fun queryFileSize(uri: Uri): Long? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()

    private fun ensureExtension(name: String, ext: String): String =
        if (name.contains('.')) name else "$name.$ext"

    companion object {
        private const val ATTACHMENTS_DIR_NAME = "attachments"
        private const val CAMERA_CACHE_DIR_NAME = "camera"
        private const val MAX_IMAGE_DIMENSION_PX = 1280
        private const val JPEG_QUALITY = 82
        private const val MAX_RAW_DOCUMENT_BYTES = 20L * 1024L * 1024L
        private const val MAX_RAW_TEXT_BYTES = 2L * 1024L * 1024L
        private const val MAX_PDF_PAGES = 60
        private const val MAX_EXTRACTED_TEXT_CHARS = 32_000

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif")

        fun encodeAttachments(attachments: List<ChatAttachment>): String? =
            if (attachments.isEmpty()) null else OpenAiJson.instance.encodeToString(attachments)

        fun decodeAttachments(rawJson: String?): List<ChatAttachment> {
            if (rawJson.isNullOrBlank()) return emptyList()
            return runCatching {
                OpenAiJson.instance.decodeFromString<List<ChatAttachment>>(rawJson)
            }.getOrDefault(emptyList())
        }
    }
}
