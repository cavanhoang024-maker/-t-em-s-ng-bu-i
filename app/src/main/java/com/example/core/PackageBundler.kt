package com.example.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class BundleFile(
    val path: String,
    val content: String
)

data class SubPackageBundle(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val packageType: String, // "BP", "RP", "GENERIC", "PYTHON", "CPP"
    val files: List<BundleFile>
)

object PackageFormats {
    const val SINGLE = "SINGLE"
    const val ZIP = "ZIP"
    const val MCPACK = "MCPACK"
    const val MCADDON = "MCADDON"
    const val MULTI_PACK = "MULTI_PACK"
}

/**
 * Zero-dependency, zip-slip-safe multi-file & multi-package bundler.
 * Supports exporting single source files (.py, .cpp, .kt, ...), .zip projects,
 * Minecraft Bedrock .mcpack (auto-generates/fixes manifest.json UUIDs),
 * Minecraft Bedrock .mcaddon (nested BP + RP .mcpack archives with linked dependency UUIDs),
 * and multi-package master .zip bundles containing multiple sub-packages.
 */
object PackageBundler {

    fun sanitizeEntryPath(rawPath: String): String {
        val normalized = rawPath
            .replace('\\', '/')
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .joinToString("/")
        return normalized.ifBlank { "file.txt" }
    }

    fun sanitizeBaseName(raw: String, fallback: String = "forgemesh_package"): String =
        raw.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9._-]+"), "_")
            .trim('_')
            .ifBlank { fallback }

    /**
     * Picks a safe MIME type for SAF CreateDocument.
     * Using application/octet-stream for custom extensions (.mcpack, .mcaddon, .py, .cpp)
     * prevents Android document providers from forcefully appending ".txt" or ".zip".
     */
    fun mimeTypeFor(fileName: String): String {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".zip") -> "application/zip"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".mcpack") || lower.endsWith(".mcaddon") -> "application/octet-stream"
            lower.endsWith(".py") || lower.endsWith(".cpp") || lower.endsWith(".h") ||
                lower.endsWith(".hpp") || lower.endsWith(".kt") || lower.endsWith(".js") ||
                lower.endsWith(".ts") || lower.endsWith(".yml") || lower.endsWith(".yaml") -> "application/octet-stream"
            else -> "application/octet-stream"
        }
    }

    fun writeSingleFile(content: String, target: OutputStream): Long {
        val bytes = content.toByteArray(Charsets.UTF_8)
        target.use { out -> out.write(bytes) }
        return bytes.size.toLong()
    }

    fun writeZipBytes(files: List<BundleFile>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            val seen = mutableSetOf<String>()
            files.forEach { f ->
                val clean = sanitizeEntryPath(f.path)
                if (seen.add(clean)) {
                    zos.putNextEntry(ZipEntry(clean))
                    zos.write(f.content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
        }
        return bos.toByteArray()
    }

    fun writeZipStream(files: List<BundleFile>, target: OutputStream): Long {
        val bytes = writeZipBytes(files)
        target.use { out -> out.write(bytes) }
        return bytes.size.toLong()
    }

    /**
     * Ensures a valid Minecraft Bedrock manifest.json (format_version 2) exists with real UUIDs.
     * If dependencyHeaderUuid is provided (for BP linking to RP), adds it cleanly to dependencies.
     */
    fun ensureMcManifest(
        rawFiles: List<BundleFile>,
        packName: String,
        description: String,
        packType: String, // "BP" -> data/script, "RP" -> resources
        dependencyHeaderUuid: String? = null
    ): Pair<List<BundleFile>, String> {
        val headerUuid = UUID.randomUUID().toString()
        val moduleUuid = UUID.randomUUID().toString()
        val isBehavior = packType.equals("BP", ignoreCase = true)
        val hasScripts = rawFiles.any { it.path.lowercase().startsWith("scripts/") || it.path.lowercase().endsWith(".js") }

        val existingIdx = rawFiles.indexOfFirst {
            sanitizeEntryPath(it.path).equals("manifest.json", ignoreCase = true)
        }

        val manifestJson = if (existingIdx >= 0) {
            runCatching {
                val obj = JSONObject(rawFiles[existingIdx].content)
                obj.put("format_version", obj.optInt("format_version", 2).coerceAtLeast(2))
                val header = obj.optJSONObject("header") ?: JSONObject().also { obj.put("header", it) }
                header.put("name", header.optString("name").ifBlank { packName })
                header.put("description", header.optString("description").ifBlank { description })
                header.put("uuid", headerUuid)
                if (!header.has("version")) header.put("version", JSONArray(listOf(1, 0, 0)))
                if (!header.has("min_engine_version")) header.put("min_engine_version", JSONArray(listOf(1, 21, 0)))

                val modules = obj.optJSONArray("modules") ?: JSONArray().also { obj.put("modules", it) }
                if (modules.length() == 0) {
                    modules.put(
                        JSONObject()
                            .put("type", if (isBehavior) "data" else "resources")
                            .put("uuid", moduleUuid)
                            .put("version", JSONArray(listOf(1, 0, 0)))
                    )
                } else {
                    for (i in 0 until modules.length()) {
                        val m = modules.optJSONObject(i) ?: continue
                        m.put("uuid", UUID.randomUUID().toString())
                        if (!m.has("version")) m.put("version", JSONArray(listOf(1, 0, 0)))
                    }
                }
                if (isBehavior && dependencyHeaderUuid != null) {
                    val deps = obj.optJSONArray("dependencies") ?: JSONArray()
                    val alreadyHas = (0 until deps.length()).any {
                        deps.optJSONObject(it)?.optString("uuid") == dependencyHeaderUuid
                    }
                    if (!alreadyHas) {
                        deps.put(
                            JSONObject()
                                .put("uuid", dependencyHeaderUuid)
                                .put("version", JSONArray(listOf(1, 0, 0)))
                        )
                    }
                    obj.put("dependencies", deps)
                }
                obj
            }.getOrElse {
                buildDefaultManifest(packName, description, headerUuid, moduleUuid, isBehavior, hasScripts, dependencyHeaderUuid)
            }
        } else {
            buildDefaultManifest(packName, description, headerUuid, moduleUuid, isBehavior, hasScripts, dependencyHeaderUuid)
        }

        val updated = rawFiles.toMutableList()
        val manifestFile = BundleFile("manifest.json", manifestJson.toString(2))
        if (existingIdx >= 0) {
            updated[existingIdx] = manifestFile
        } else {
            updated.add(0, manifestFile)
        }
        return updated to headerUuid
    }

    private fun buildDefaultManifest(
        packName: String,
        description: String,
        headerUuid: String,
        moduleUuid: String,
        isBehavior: Boolean,
        hasScripts: Boolean,
        dependencyHeaderUuid: String?
    ): JSONObject {
        val modules = JSONArray().apply {
            put(
                JSONObject()
                    .put("type", if (isBehavior) "data" else "resources")
                    .put("uuid", moduleUuid)
                    .put("version", JSONArray(listOf(1, 0, 0)))
            )
            if (isBehavior && hasScripts) {
                put(
                    JSONObject()
                        .put("type", "script")
                        .put("language", "javascript")
                        .put("uuid", UUID.randomUUID().toString())
                        .put("version", JSONArray(listOf(1, 0, 0)))
                        .put("entry", "scripts/main.js")
                )
            }
        }
        return JSONObject().apply {
            put("format_version", 2)
            put(
                "header",
                JSONObject()
                    .put("name", packName)
                    .put("description", description)
                    .put("uuid", headerUuid)
                    .put("version", JSONArray(listOf(1, 0, 0)))
                    .put("min_engine_version", JSONArray(listOf(1, 21, 0)))
            )
            put("modules", modules)
            val deps = JSONArray()
            if (isBehavior && dependencyHeaderUuid != null) {
                deps.put(
                    JSONObject()
                        .put("uuid", dependencyHeaderUuid)
                        .put("version", JSONArray(listOf(1, 0, 0)))
                )
            }
            if (isBehavior && hasScripts) {
                deps.put(
                    JSONObject()
                        .put("module_name", "@minecraft/server")
                        .put("version", "1.14.0")
                )
            }
            if (deps.length() > 0) put("dependencies", deps)
        }
    }

    /**
     * Writes a single .mcpack archive with auto-validated manifest.json UUIDs.
     */
    fun writeMcPackStream(
        files: List<BundleFile>,
        packName: String,
        description: String,
        packType: String,
        target: OutputStream
    ): Long {
        val (readyFiles, _) = ensureMcManifest(files, packName, description, packType)
        return writeZipStream(readyFiles, target)
    }

    /**
     * Writes a Minecraft Bedrock .mcaddon archive bundling multiple linked .mcpack sub-packs.
     * Resource packs are initialized first so Behavior packs link directly to the RP header UUID.
     */
    fun writeMcAddonStream(
        subPackages: List<SubPackageBundle>,
        addonName: String,
        description: String,
        target: OutputStream
    ): Long {
        val orderedRp = subPackages.filter { it.packageType.equals("RP", ignoreCase = true) }
        val orderedBp = subPackages.filterNot { it.packageType.equals("RP", ignoreCase = true) }

        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { outer ->
            val rpUuids = mutableListOf<String>()
            orderedRp.forEachIndexed { idx, rp ->
                val safeName = sanitizeBaseName(rp.name, "resource_pack_${idx + 1}")
                val (ready, uuid) = ensureMcManifest(
                    rawFiles = rp.files,
                    packName = rp.name.ifBlank { "$addonName RP" },
                    description = description,
                    packType = "RP"
                )
                rpUuids += uuid
                val innerZip = writeZipBytes(ready)
                outer.putNextEntry(ZipEntry("${safeName}_rp.mcpack"))
                outer.write(innerZip)
                outer.closeEntry()
            }

            orderedBp.forEachIndexed { idx, bp ->
                val safeName = sanitizeBaseName(bp.name, "behavior_pack_${idx + 1}")
                val (ready, _) = ensureMcManifest(
                    rawFiles = bp.files,
                    packName = bp.name.ifBlank { "$addonName BP" },
                    description = description,
                    packType = "BP",
                    dependencyHeaderUuid = rpUuids.firstOrNull()
                )
                val innerZip = writeZipBytes(ready)
                outer.putNextEntry(ZipEntry("${safeName}_bp.mcpack"))
                outer.write(innerZip)
                outer.closeEntry()
            }
        }
        val bytes = bos.toByteArray()
        target.use { out -> out.write(bytes) }
        return bytes.size.toLong()
    }

    /**
     * Writes a multi-package master .zip containing multiple independent sub-packages.
     * Any BP/RP sub-package inside is packaged cleanly as a valid nested .mcpack file,
     * while code/project sub-packages are placed under their own clean folder.
     */
    fun writeMultiPackageZipStream(
        subPackages: List<SubPackageBundle>,
        description: String,
        target: OutputStream
    ): Long {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { outer ->
            val usedEntries = mutableSetOf<String>()
            var lastRpUuid: String? = null

            // Process RP first so BPs can reference its header UUID
            val sorted = subPackages.sortedBy {
                when (it.packageType.uppercase()) {
                    "RP" -> 0
                    "BP" -> 1
                    else -> 2
                }
            }

            sorted.forEachIndexed { idx, pkg ->
                val folder = sanitizeBaseName(pkg.name, "package_${idx + 1}")
                if (pkg.packageType.equals("RP", ignoreCase = true) || pkg.packageType.equals("BP", ignoreCase = true)) {
                    val (ready, uuid) = ensureMcManifest(
                        rawFiles = pkg.files,
                        packName = pkg.name,
                        description = description,
                        packType = pkg.packageType,
                        dependencyHeaderUuid = if (pkg.packageType.equals("BP", ignoreCase = true)) lastRpUuid else null
                    )
                    if (pkg.packageType.equals("RP", ignoreCase = true)) lastRpUuid = uuid
                    val entryName = "${folder}.mcpack"
                    if (usedEntries.add(entryName)) {
                        outer.putNextEntry(ZipEntry(entryName))
                        outer.write(writeZipBytes(ready))
                        outer.closeEntry()
                    }
                } else {
                    pkg.files.forEach { f ->
                        val entryPath = "$folder/${sanitizeEntryPath(f.path)}"
                        if (usedEntries.add(entryPath)) {
                            outer.putNextEntry(ZipEntry(entryPath))
                            outer.write(f.content.toByteArray(Charsets.UTF_8))
                            outer.closeEntry()
                        }
                    }
                }
            }
        }
        val bytes = bos.toByteArray()
        target.use { out -> out.write(bytes) }
        return bytes.size.toLong()
    }
}
