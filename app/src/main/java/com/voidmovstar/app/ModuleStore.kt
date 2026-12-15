package com.voidmovstar.app

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipInputStream

data class Module(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val desc: String,
    val dir: File,
    var enabled: Boolean
)

/** Hasil pemeriksaan awal, sebelum module benar-benar dipasang. */
data class Preview(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val desc: String,
    val zip: File
)

class ModuleStore(private val ctx: Context) {

    private val root = File(ctx.filesDir, "modules").apply { mkdirs() }
    private val state = ctx.getSharedPreferences("module_state", Context.MODE_PRIVATE)

    fun list(): List<Module> {
        val dirs = root.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val prop = File(dir, "module.prop")
            if (!prop.exists()) return@mapNotNull null
            val p = parseProp(prop.readText())
            val id = p["id"] ?: return@mapNotNull null
            Module(
                id = id,
                name = p["name"] ?: id,
                version = p["version"] ?: "?",
                author = p["author"] ?: "tidak diketahui",
                desc = p["description"] ?: "",
                dir = dir,
                enabled = state.getBoolean(id, false)
            )
        }.sortedBy { it.name.lowercase() }
    }

    fun setEnabled(id: String, on: Boolean) {
        state.edit().putBoolean(id, on).apply()
    }

    fun remove(m: Module) {
        m.dir.deleteRecursively()
        state.edit().remove(m.id).apply()
    }

    /** Langkah 1: salin ZIP ke cache lalu baca module.prop saja. */
    fun preview(uri: Uri, log: (String) -> Unit): Preview {
        log("> membaca file")
        val tmp = File(ctx.cacheDir, "pasang.zip")
        val input = ctx.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("file tidak bisa dibuka")
        input.use { src -> tmp.outputStream().use { src.copyTo(it) } }
        if (tmp.length() > MAX_TOTAL) {
            tmp.delete()
            throw IllegalStateException("file terlalu besar")
        }

        log("> mencari module.prop")
        val text = readEntry(tmp, "module.prop")
        if (text == null) {
            tmp.delete()
            throw IllegalStateException("bukan module: module.prop tidak ada")
        }
        val p = parseProp(text)
        val id = p["id"].orEmpty()
        if (!ID_REGEX.matches(id)) {
            tmp.delete()
            throw IllegalStateException("id tidak valid: '$id'")
        }
        log("> id: $id")
        return Preview(
            id = id,
            name = p["name"] ?: id,
            version = p["version"] ?: "?",
            author = p["author"] ?: "tidak diketahui",
            desc = p["description"] ?: "",
            zip = tmp
        )
    }

    /** Langkah 2: ekstrak dengan aman lalu pasang ke folder module. */
    fun install(p: Preview, log: (String) -> Unit): Module {
        val stage = File(ctx.cacheDir, "stage_${p.id}").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            log("> mengekstrak (cek path aman)")
            val count = extractSafe(p.zip, stage)
            log("> $count file diekstrak")
            if (!File(stage, "module.prop").exists()) {
                throw IllegalStateException("module.prop hilang setelah ekstrak")
            }
            val target = File(root, p.id)
            log("> memasang ke ${p.id}")
            target.deleteRecursively()
            if (!stage.renameTo(target)) {
                stage.copyRecursively(target, overwrite = true)
            }
            state.edit().putBoolean(p.id, false).apply()
            log("> selesai")
            return Module(p.id, p.name, p.version, p.author, p.desc, target, false)
        } finally {
            stage.deleteRecursively()
            p.zip.delete()
        }
    }

    private fun extractSafe(zip: File, dest: File): Int {
        val base = dest.canonicalPath + File.separator
        var total = 0L
        var files = 0
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name.startsWith("/") || name.contains("..") || name.contains("\\")) {
                    throw IllegalStateException("path tidak aman: $name")
                }
                val out = File(dest, name)
                if (!out.canonicalPath.startsWith(base)) {
                    throw IllegalStateException("path keluar dari folder: $name")
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { o ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_TOTAL) throw IllegalStateException("isi ZIP terlalu besar")
                            o.write(buf, 0, n)
                        }
                    }
                    files++
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return files
    }

    private fun readEntry(zip: File, name: String): String? {
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (e.name == name) return zis.bufferedReader().readText()
                e = zis.nextEntry
            }
        }
        return null
    }

    companion object {
        private val ID_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9._-]{1,63}$")
        private const val MAX_TOTAL = 80L * 1024 * 1024

        fun parseProp(text: String): Map<String, String> =
            text.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains('=') }
                .associate { line ->
                    val i = line.indexOf('=')
                    line.substring(0, i).trim() to line.substring(i + 1).trim()
                }
    }
}
