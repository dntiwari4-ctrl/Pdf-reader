package com.docucraft.pdf.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class AppRepository(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("docucraft_prefs", Context.MODE_PRIVATE)

    val docsDir: File
        get() = File(context.filesDir, "documents").apply { mkdirs() }

    val certsDir: File
        get() = File(context.filesDir, "certs").apply { mkdirs() }

    val workCacheDir: File
        get() = File(context.cacheDir, "work").apply { mkdirs() }

    // --- Recent Documents ---

    fun getRecentDocuments(): List<RecentDocument> {
        val raw = prefs.getString(KEY_RECENTS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val path = o.optString("path")
                    if (path.isNotBlank() && File(path).exists()) {
                        add(
                            RecentDocument(
                                id = o.optString("id", UUID.randomUUID().toString()),
                                name = o.optString("name", File(path).name),
                                path = path,
                                sizeBytes = File(path).length(),
                                pageCount = o.optInt("pageCount", 0),
                                lastOpenedMs = o.optLong("lastOpenedMs", System.currentTimeMillis()),
                                category = runCatching {
                                    DocCategory.valueOf(o.optString("category", DocCategory.ALL.name))
                                }.getOrDefault(DocCategory.ALL),
                                isPasswordProtected = o.optBoolean("isPasswordProtected", false),
                                isSigned = o.optBoolean("isSigned", false)
                            )
                        )
                    }
                }
            }.sortedByDescending { it.lastOpenedMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordRecent(doc: RecentDocument) {
        val current = getRecentDocuments()
            .filterNot { it.path == doc.path }
            .toMutableList()
        current.add(0, doc.copy(lastOpenedMs = System.currentTimeMillis()))
        val trimmed = current.take(40)
        val arr = JSONArray()
        trimmed.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("name", d.name)
                    put("path", d.path)
                    put("sizeBytes", d.sizeBytes)
                    put("pageCount", d.pageCount)
                    put("lastOpenedMs", d.lastOpenedMs)
                    put("category", d.category.name)
                    put("isPasswordProtected", d.isPasswordProtected)
                    put("isSigned", d.isSigned)
                }
            )
        }
        prefs.edit().putString(KEY_RECENTS, arr.toString()).apply()
    }

    fun removeRecent(path: String) {
        val filtered = getRecentDocuments().filterNot { it.path == path }
        val arr = JSONArray()
        filtered.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("name", d.name)
                    put("path", d.path)
                    put("sizeBytes", d.sizeBytes)
                    put("pageCount", d.pageCount)
                    put("lastOpenedMs", d.lastOpenedMs)
                    put("category", d.category.name)
                    put("isPasswordProtected", d.isPasswordProtected)
                    put("isSigned", d.isSigned)
                }
            )
        }
        prefs.edit().putString(KEY_RECENTS, arr.toString()).apply()
    }

    // --- Library Files ---

    fun getLibraryFiles(): List<RecentDocument> {
        val recentsByPath = getRecentDocuments().associateBy { it.path }
        return docsDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val existing = recentsByPath[file.absolutePath]
                RecentDocument(
                    id = existing?.id ?: file.absolutePath.hashCode().toString(),
                    name = file.name,
                    path = file.absolutePath,
                    sizeBytes = file.length(),
                    pageCount = existing?.pageCount ?: 0,
                    lastOpenedMs = file.lastModified(),
                    category = existing?.category ?: inferCategory(file.name),
                    isPasswordProtected = existing?.isPasswordProtected ?: false,
                    isSigned = existing?.isSigned ?: file.name.contains("signed", ignoreCase = true)
                )
            } ?: emptyList()
    }

    fun deleteLibraryFile(path: String): Boolean {
        removeRecent(path)
        val file = File(path)
        return if (file.exists()) file.delete() else false
    }

    fun renameLibraryFile(path: String, newName: String): File? {
        val old = File(path)
        if (!old.exists()) return null
        val sanitized = newName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        if (sanitized.isBlank()) return null
        val ext = old.extension
        val finalName = if (ext.isNotEmpty() && !sanitized.endsWith(".$ext", ignoreCase = true)) {
            "$sanitized.$ext"
        } else sanitized
        val target = File(old.parentFile, finalName)
        return if (old.renameTo(target)) {
            val existing = getRecentDocuments().find { it.path == path }
            removeRecent(path)
            if (existing != null) {
                recordRecent(existing.copy(name = target.name, path = target.absolutePath))
            }
            target
        } else null
    }

    private fun inferCategory(fileName: String): DocCategory {
        val lower = fileName.lowercase()
        return when {
            lower.contains("signed") -> DocCategory.SIGNED
            lower.contains("compressed") -> DocCategory.COMPRESSED
            lower.contains("scan") -> DocCategory.SCANNED
            lower.contains("unlock") || lower.contains("locked") || lower.contains("protected") -> DocCategory.SECURITY
            lower.contains("merged") || lower.contains("split") || lower.contains("organized") || lower.contains("watermark") || lower.contains("numbered") -> DocCategory.ORGANIZED
            lower.contains("edited") -> DocCategory.EDITED
            lower.endsWith(".docx") || lower.endsWith(".zip") || lower.endsWith(".txt") || lower.contains("from_word") || lower.contains("from_img") -> DocCategory.CONVERTED
            else -> DocCategory.ALL
        }
    }

    // --- Bookmarks per PDF path ---

    fun getBookmarks(path: String): Set<Int> {
        val raw = prefs.getString("$KEY_BOOKMARK_PREFIX${path.hashCode()}", "") ?: ""
        return raw.split(",").mapNotNull { it.toIntOrNull() }.toSet()
    }

    fun toggleBookmark(path: String, pageIndex: Int): Set<Int> {
        val set = getBookmarks(path).toMutableSet()
        if (!set.add(pageIndex)) set.remove(pageIndex)
        prefs.edit().putString(
            "$KEY_BOOKMARK_PREFIX${path.hashCode()}",
            set.sorted().joinToString(",")
        ).apply()
        return set
    }

    // --- Saved Digital Certificates ---

    fun getSavedCertificates(): List<SavedCertInfo> {
        val raw = prefs.getString(KEY_CERTS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val path = o.optString("filePath")
                    if (path.isNotBlank() && File(path).exists()) {
                        add(
                            SavedCertInfo(
                                id = o.optString("id"),
                                alias = o.optString("alias"),
                                displayName = o.optString("displayName"),
                                email = o.optString("email"),
                                organization = o.optString("organization"),
                                filePath = path,
                                createdAtMs = o.optLong("createdAtMs"),
                                expiresAtMs = o.optLong("expiresAtMs")
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveCertificate(info: SavedCertInfo) {
        val list = getSavedCertificates().filterNot { it.id == info.id }.toMutableList()
        list.add(0, info)
        persistCertificates(list)
    }

    fun deleteCertificate(id: String) {
        val all = getSavedCertificates()
        all.find { it.id == id }?.let { File(it.filePath).delete() }
        persistCertificates(all.filterNot { it.id == id })
    }

    private fun persistCertificates(list: List<SavedCertInfo>) {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("alias", c.alias)
                    put("displayName", c.displayName)
                    put("email", c.email)
                    put("organization", c.organization)
                    put("filePath", c.filePath)
                    put("createdAtMs", c.createdAtMs)
                    put("expiresAtMs", c.expiresAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_CERTS, arr.toString()).apply()
    }

    // --- App Settings ---

    fun getSettings(): AppSettings {
        return AppSettings(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
            }.getOrDefault(ThemeMode.SYSTEM),
            defaultPageSize = runCatching {
                PageSizePreset.valueOf(prefs.getString(KEY_PAGE_SIZE, PageSizePreset.A4.name) ?: PageSizePreset.A4.name)
            }.getOrDefault(PageSizePreset.A4),
            defaultCompression = runCatching {
                CompressionLevel.valueOf(prefs.getString(KEY_COMPRESSION, CompressionLevel.BALANCED.name) ?: CompressionLevel.BALANCED.name)
            }.getOrDefault(CompressionLevel.BALANCED),
            defaultReadingMode = runCatching {
                ReadingMode.valueOf(prefs.getString(KEY_READING_MODE, ReadingMode.NORMAL.name) ?: ReadingMode.NORMAL.name)
            }.getOrDefault(ReadingMode.NORMAL),
            defaultAuthorName = prefs.getString(KEY_AUTHOR, "") ?: ""
        )
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_THEME, settings.themeMode.name)
            .putString(KEY_PAGE_SIZE, settings.defaultPageSize.name)
            .putString(KEY_COMPRESSION, settings.defaultCompression.name)
            .putString(KEY_READING_MODE, settings.defaultReadingMode.name)
            .putString(KEY_AUTHOR, settings.defaultAuthorName)
            .apply()
    }

    fun getStorageUsedBytes(): Long {
        return docsDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun clearCache() {
        workCacheDir.deleteRecursively()
        workCacheDir.mkdirs()
    }

    companion object {
        private const val KEY_RECENTS = "recent_documents_v1"
        private const val KEY_CERTS = "saved_certs_v1"
        private const val KEY_BOOKMARK_PREFIX = "bm_"
        private const val KEY_THEME = "setting_theme"
        private const val KEY_PAGE_SIZE = "setting_page_size"
        private const val KEY_COMPRESSION = "setting_compression"
        private const val KEY_READING_MODE = "setting_reading_mode"
        private const val KEY_AUTHOR = "setting_author"
    }
}
