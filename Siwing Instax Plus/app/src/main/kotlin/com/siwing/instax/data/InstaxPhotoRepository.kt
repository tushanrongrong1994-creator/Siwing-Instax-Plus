package com.siwing.instax.data

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstaxPhotoItem(
    val id: String,
    val file: File,
    val mediaStoreUri: Uri? = null,
    val createdAtMillis: Long = file.lastModified(),
    val isDeveloped: Boolean = true
)

/**
 * Manages Instax photos with two-way sync against the system MediaStore gallery:
 * - Tracks exported MediaStore URIs / public paths across app restarts.
 * - Whenever photos are loaded (app launch, ON_RESUME, opening gallery), checks whether any
 *   previously exported photo was deleted or trashed in the system gallery; if so, prunes
 *   the local copy so the in-app gallery matches the system gallery.
 * - Supports explicit user "Download" to export/save a copy to Pictures/Siwing Instax.
 */
class InstaxPhotoRepository(private val context: Context) {

    private val appPhotosDir: File by lazy {
        File(context.filesDir, "instax_photos").apply { mkdirs() }
    }

    private val metaPrefs: SharedPreferences by lazy {
        context.applicationContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val fileNameFormatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)

    suspend fun loadSavedPhotos(activeDevelopingId: String? = null): List<InstaxPhotoItem> =
        withContext(Dispatchers.IO) {
            val files = appPhotosDir.listFiles { file ->
                file.isFile && (file.extension.equals("jpg", ignoreCase = true) ||
                    file.extension.equals("jpeg", ignoreCase = true))
            } ?: emptyArray()

            val result = mutableListOf<InstaxPhotoItem>()
            for (file in files.sortedByDescending { it.lastModified() }) {
                val id = file.nameWithoutExtension
                val metaValue = metaPrefs.getString(id, null)

                if (id == activeDevelopingId && metaValue == META_PENDING) {
                    result += InstaxPhotoItem(
                        id = id,
                        file = file,
                        mediaStoreUri = null,
                        createdAtMillis = file.lastModified(),
                        isDeveloped = false
                    )
                    continue
                }

                if (metaValue != null && metaValue.startsWith(META_EXPORTED_PREFIX)) {
                    val uriStr = metaValue.removePrefix(META_EXPORTED_PREFIX)
                    val uri = runCatching { Uri.parse(uriStr) }.getOrNull()
                    if (uri != null && existsInSystemGallery(uri)) {
                        result += InstaxPhotoItem(
                            id = id,
                            file = file,
                            mediaStoreUri = uri,
                            createdAtMillis = file.lastModified(),
                            isDeveloped = true
                        )
                    } else {
                        // Photo was deleted or trashed in the system gallery -> prune local copy
                        Log.i(TAG, "System gallery item deleted; pruning in-app photo $id")
                        file.delete()
                        metaPrefs.edit().remove(id).apply()
                    }
                    continue
                }

                // Legacy or interrupted-session photo without exported record: check MediaStore by name
                val foundUri = findInSystemGalleryByName(file.name)
                if (foundUri != null) {
                    metaPrefs.edit().putString(id, "$META_EXPORTED_PREFIX$foundUri").apply()
                    result += InstaxPhotoItem(
                        id = id,
                        file = file,
                        mediaStoreUri = foundUri,
                        createdAtMillis = file.lastModified(),
                        isDeveloped = true
                    )
                } else if (metaValue == null) {
                    // Orphaned file with no system gallery entry (e.g. deleted from system gallery on older build)
                    val ageMs = System.currentTimeMillis() - file.lastModified()
                    if (ageMs > 30_000L) {
                        file.delete()
                    } else {
                        result += InstaxPhotoItem(
                            id = id,
                            file = file,
                            mediaStoreUri = null,
                            createdAtMillis = file.lastModified(),
                            isDeveloped = true
                        )
                    }
                } else {
                    // Pending photo whose session ended before export -> keep accessible so user can download/delete
                    result += InstaxPhotoItem(
                        id = id,
                        file = file,
                        mediaStoreUri = null,
                        createdAtMillis = file.lastModified(),
                        isDeveloped = true
                    )
                }
            }
            result
        }

    suspend fun writeLocalPreviewCopy(
        cardBitmap: Bitmap,
        timestampMillis: Long = System.currentTimeMillis()
    ): InstaxPhotoItem = withContext(Dispatchers.IO) {
        val baseName = "SIWING_INSTAX_PLUS_${fileNameFormatter.format(Date(timestampMillis))}"
        val localFile = File(appPhotosDir, "$baseName.jpg")
        FileOutputStream(localFile).use { out ->
            cardBitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
        }
        metaPrefs.edit().putString(baseName, META_PENDING).apply()
        InstaxPhotoItem(
            id = baseName,
            file = localFile,
            createdAtMillis = timestampMillis,
            isDeveloped = false
        )
    }

    suspend fun exportToSystemGallery(item: InstaxPhotoItem): Uri? = withContext(Dispatchers.IO) {
        if (!item.file.exists()) return@withContext null
        val uri = insertFileIntoSystemGallery(item.file, item.file.name)
        if (uri != null) {
            metaPrefs.edit().putString(item.id, "$META_EXPORTED_PREFIX$uri").apply()
        }
        uri
    }

    /**
     * Explicit download action from the in-app gallery:
     * - If the photo is not yet in the system gallery (or its URI vanished), exports using its canonical name
     *   and links it.
     * - If already in the system gallery, saves an explicit fresh copy to Pictures/Siwing Instax.
     */
    suspend fun downloadToSystemGallery(item: InstaxPhotoItem): Uri? = withContext(Dispatchers.IO) {
        if (!item.file.exists()) return@withContext null
        val existingUri = item.mediaStoreUri ?: findInSystemGalleryByName(item.file.name)
        if (existingUri != null && existsInSystemGallery(existingUri)) {
            val copyName = "${item.id}_DL_${System.currentTimeMillis() % 10000}.jpg"
            return@withContext insertFileIntoSystemGallery(item.file, copyName)
        }
        exportToSystemGallery(item)
    }

    suspend fun deletePhoto(item: InstaxPhotoItem): Boolean = withContext(Dispatchers.IO) {
        val targetUri = item.mediaStoreUri
            ?: metaPrefs.getString(item.id, null)
                ?.takeIf { it.startsWith(META_EXPORTED_PREFIX) }
                ?.removePrefix(META_EXPORTED_PREFIX)
                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: findInSystemGalleryByName(item.file.name)

        if (targetUri != null) {
            if (targetUri.scheme == "content") {
                runCatching { context.contentResolver.delete(targetUri, null, null) }
            } else if (targetUri.scheme == "file") {
                targetUri.path?.let { path ->
                    val pubFile = File(path)
                    if (pubFile.exists()) pubFile.delete()
                    MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
                }
            }
        }
        metaPrefs.edit().remove(item.id).apply()
        !item.file.exists() || item.file.delete()
    }

    private fun insertFileIntoSystemGallery(sourceFile: File, displayName: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Siwing Instax Plus")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to save Instax print to MediaStore", t)
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        } else {
            @Suppress("DEPRECATION")
            val picturesDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Siwing Instax Plus"
            )
            runCatching {
                picturesDir.mkdirs()
                val publicFile = File(picturesDir, displayName)
                sourceFile.inputStream().use { input ->
                    FileOutputStream(publicFile).use { output -> input.copyTo(output) }
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(publicFile.absolutePath),
                    arrayOf("image/jpeg"),
                    null
                )
                Uri.fromFile(publicFile)
            }.onFailure { t ->
                Log.e(TAG, "Failed to save Instax print to legacy external storage", t)
            }.getOrNull()
        }
    }

    private fun existsInSystemGallery(uri: Uri): Boolean {
        if (uri.scheme == "file") {
            val path = uri.path ?: return false
            return File(path).exists()
        }
        if (uri.scheme != "content") return false
        val resolver = context.contentResolver
        return try {
            val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                arrayOf(MediaStore.Images.Media._ID, MediaStore.MediaColumns.IS_TRASHED)
            } else {
                arrayOf(MediaStore.Images.Media._ID)
            }
            val rowValid = resolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val trashedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                    if (trashedIdx >= 0 && cursor.getInt(trashedIdx) == 1) {
                        return@use false
                    }
                }
                true
            } ?: false
            if (!rowValid) return false

            resolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    private fun findInSystemGalleryByName(displayName: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            val publicFile = File(
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "Siwing Instax Plus"
                ),
                displayName
            )
            return if (publicFile.exists()) Uri.fromFile(publicFile) else null
        }

        return runCatching {
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val projection = arrayOf(MediaStore.Images.Media._ID)
            val selection = "${MediaStore.Images.Media.DISPLAY_NAME} = ?"
            val args = arrayOf(displayName)
            context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                    Uri.withAppendedPath(collection, id.toString())
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private companion object {
        const val TAG = "InstaxPhotoRepository"
        const val META_PREFS_NAME = "siwing_instax_photo_meta"
        const val META_PENDING = "pending"
        const val META_EXPORTED_PREFIX = "exported|"
    }
}
