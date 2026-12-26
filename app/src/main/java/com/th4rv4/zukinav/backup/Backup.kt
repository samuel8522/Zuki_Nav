package com.th4rv4.zukinav.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.th4rv4.zukinav.trips.TripStore
import com.th4rv4.zukinav.util.AppLog
import com.th4rv4.zukinav.util.Prefs
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * One zip with everything Zuki Nav keeps: the files in its private storage
 * (trips, routes, fuel, maintenance, avatar) and its settings.
 *
 * manifest.json  what's inside and when it was made
 * prefs.json     settings, with their types
 * files/...      the app's private files
 */
object Backup {

    const val FORMAT = 1
    /** Max backup files kept in the chosen folder; oldest are deleted FIFO beyond this. */
    const val MAX_BACKUP_FILES = 50

    /** Only files this app created: ZukiNav-<date>_<time>.zip (old minute names included). */
    val BACKUP_NAME = Regex("""^ZukiNav-\d{4}-\d{2}-\d{2}_\d{2}-\d{2}(-\d{2})?(-\d+)?\.zip$""")

    /** "ZukiNav-2026-11-15_21-14-05.zip": date+time to the second, so exports never overwrite. */
    fun fileName(at: Long): String = "ZukiNav-" + java.time.Instant.ofEpochMilli(at)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", java.util.Locale.US)) + ".zip"

    /** First unused variant of [base] given existing [names]: base, then -2, -3, ... Never reuses a name. */
    fun uniqueName(base: String, names: Set<String>): String {
        if (base !in names) return base
        val stem = base.removeSuffix(".zip")
        var n = 2
        while ("$stem-$n.zip" in names) n++
        return "$stem-$n.zip"
    }

    data class FolderFile(val documentId: String, val name: String, val lastModified: Long)

    /**
     * FIFO prune selection: among app backup files only, keep the newest
     * [keep] (by name timestamp, then last-modified), return the oldest
     * excess for deletion. Non-matching files are never selected, and
     * [protectId] (the just-written file) is never selected.
     */
    fun filesToPrune(files: List<FolderFile>, keep: Int = MAX_BACKUP_FILES, protectId: String? = null): List<FolderFile> {
        val backups = files.filter { BACKUP_NAME.matches(it.name) }
            .sortedWith(Comparator { a, b ->
                val ka = timestampKey(a.name); val kb = timestampKey(b.name)
                var c = 0
                for (i in ka.indices) { c = ka[i].compareTo(kb[i]); if (c != 0) break }
                if (c == 0) c = a.lastModified.compareTo(b.lastModified)
                if (c == 0) c = a.documentId.compareTo(b.documentId)
                c
            })
        val excess = backups.size - keep
        if (excess <= 0) return emptyList()
        return backups.take(excess).filter { it.documentId != protectId }
    }

    /** Sortable [yyyy,MM,dd,HH,mm,ss,suffix] from a backup name; missing seconds = 0. */
    private fun timestampKey(name: String): List<Int> {
        val parts = name.removePrefix("ZukiNav-").removeSuffix(".zip")
            .split("-", "_").mapNotNull { it.toIntOrNull() }
        return parts + List(maxOf(0, 7 - parts.size)) { 0 }
    }

    data class Info(val createdAt: Long, val appVersion: String, val trips: Int, val routes: Int, val bytes: Long)

    /** Settings that belong to this install only, so a restore leaves them alone. */
    private val LOCAL_KEYS = setOf(
        Prefs.K_BACKUP_URI, Prefs.K_BACKUP_FOLDER, Prefs.K_BACKUP_LAST, Prefs.K_BACKUP_LAST_SIZE, Prefs.K_BACKUP_AFTER_TRIP, Prefs.K_BACKUP_PENDING, Prefs.K_BACKUP_STATUS,
        "active_trip", Prefs.K_CONTACTS_DENIALS, Prefs.K_MOTION_RAW,
    )

    private val lock = Any()

    /** Writes a backup to [out]. Returns its summary. */
    fun write(ctx: Context, out: OutputStream): Info = synchronized(lock) {
        val app = ctx.applicationContext
        val appVersion = version(app)
        val files = app.filesDir
        val all = files.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.toList()
        val trips = TripStore.all(app).size
        val routes = all.count { it.parentFile?.name == "routes" }
        val motionFiles = all.count { it.parentFile?.name == "motion" }
        // Range/mileage summary for the Space: same numbers Rides/Garage show.
        val fuelState = com.th4rv4.zukinav.fuel.FuelStore.state(app)
        val fuelMileage = com.th4rv4.zukinav.fuel.FuelStore.mileage(app)
        val fuelOdo = fuelState.lastOdoKm
        val fuelRange = fuelOdo?.let { com.th4rv4.zukinav.fuel.FuelStore.range(app, it) }
        val dedupedRefills = com.th4rv4.zukinav.fuel.FuelBook.dedupeRefills(fuelState.refills)
        val lastFull = dedupedRefills.lastOrNull { it.full }
        val created = System.currentTimeMillis()
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(
                JSONObject()
                    .put("app", "com.th4rv4.zukinav")
                    .put("format", FORMAT)
                    .put("created", created)
                    .put("version", appVersion)
                    .put("trips", trips)
                    .put("routes", routes)
                    .put("motionFiles", motionFiles)
                    .put("rangeKm", fuelRange?.km ?: JSONObject.NULL)
                    .put("mileageKmPerL", fuelMileage.average ?: JSONObject.NULL)
                    .put(
                        "seriesFormat",
                        "files/motion/<tripId>.txt rows: " +
                            "L <wallMs> <leanTenthsDegRightPositive>; " +
                            "A <wallMs> <altitudeMetresX10> <lat|-> <lng|-> <speedKmhX10> <engineTempC|->; " +
                            "E <B|A> <wallMs> <peakGX100> <secondsX10> <lat|-> <lng|-> <fromKmh> <toKmh>; " +
                            "S key=value summary",
                    )
                    .toString(2).toByteArray(),
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("fuel-summary.json"))
            zip.write(
                JSONObject()
                    .put("rangeKm", fuelRange?.km ?: JSONObject.NULL)
                    .put("rangeIsEstimate", fuelRange?.estimate ?: JSONObject.NULL)
                    .put("mileageKmPerL", fuelMileage.average ?: JSONObject.NULL)
                    .put("lastTankMileageKmPerL", fuelMileage.last ?: JSONObject.NULL)
                    .put("costPerKmRupees", fuelMileage.costPerKm ?: JSONObject.NULL)
                    .put("odoKm", fuelOdo ?: JSONObject.NULL)
                    .put("fuelBars", fuelState.gaugeBars ?: JSONObject.NULL)
                    .put("lastFullFillOdoKm", lastFull?.odoKm ?: JSONObject.NULL)
                    .put(
                        "kmSinceFullFill",
                        if (fuelOdo != null && lastFull != null) fuelOdo - lastFull.odoKm else JSONObject.NULL,
                    )
                    .put("refills", fuelState.refills.size)
                    .put("refillsAfterDedupe", dedupedRefills.size)
                    .put("duplicateRefillsRemoved", fuelState.refills.size - dedupedRefills.size)
                    .toString(2).toByteArray(),
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("prefs.json"))
            zip.write(Prefs(app).exportAll(LOCAL_KEYS).toString().toByteArray())
            zip.closeEntry()
            for (f in all) {
                zip.putNextEntry(ZipEntry("files/" + f.relativeTo(files).invariantSeparatorsPath))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        Info(created, appVersion, trips, routes, all.sumOf { it.length() })
    }

    /** Reads the manifest of a backup without changing anything. Null if it isn't a Zuki Nav backup. */
    fun peek(input: InputStream): Info? {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: return null
                if (e.name == "manifest.json") {
                    val m = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                    if (m.optString("app") != "com.th4rv4.zukinav") return null
                    if (m.optInt("format", 0) > FORMAT) throw NewerBackup()
                    return Info(m.optLong("created"), m.optString("version"), m.optInt("trips"), m.optInt("routes"), 0)
                }
            }
        }
    }

    class NewerBackup : Exception("This backup is from a newer Zuki Nav. Update the app first.")

    /**
     * Replaces the app's data with the backup's. Unpacks into a fresh folder
     * first, so a broken file changes nothing.
     */
    fun restore(ctx: Context, input: InputStream) = synchronized(lock) {
        val app = ctx.applicationContext
        val staging = File(app.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        var prefs: JSONObject? = null
        var sawManifest = false
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                when {
                    e.name == "manifest.json" -> {
                        val m = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                        require(m.optString("app") == "com.th4rv4.zukinav") { "Not a Zuki Nav backup" }
                        if (m.optInt("format", 0) > FORMAT) throw NewerBackup()
                        sawManifest = true
                    }
                    e.name == "prefs.json" -> prefs = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                    e.name.startsWith("files/") && !e.isDirectory -> {
                        val rel = e.name.removePrefix("files/")
                        val target = File(staging, rel)
                        // Never write outside the staging folder.
                        require(target.canonicalPath.startsWith(staging.canonicalPath + File.separator)) { "Bad entry" }
                        target.parentFile?.mkdirs()
                        target.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
        }
        require(sawManifest) { "Not a Zuki Nav backup" }

        // Unpacked fine: swap the data in.
        val files = app.filesDir
        files.listFiles()?.forEach { it.deleteRecursively() }
        staging.walkTopDown().filter { it.isFile }.forEach { f ->
            val target = File(files, f.relativeTo(staging).path)
            target.parentFile?.mkdirs()
            f.copyTo(target, overwrite = true)
        }
        staging.deleteRecursively()
        prefs?.let { Prefs(app).importAll(it, LOCAL_KEYS) }
        AppLog.d("Backup", "Restored a backup")
    }

    /**
     * Backs up into the rider's chosen folder as a NEW timestamped file.
     * Existing backups are never overwritten or replaced. After a successful
     * write, only app backup files (ZukiNav-<date>_<time>.zip) beyond the
     * newest [MAX_BACKUP_FILES] are deleted, oldest first (FIFO); every
     * other file in the folder is left untouched. False if there is no
     * folder or it can't be written; existing backups are then left as-is.
     */
    fun toSavedFolder(ctx: Context): Boolean {
        val prefs = Prefs(ctx)
        val tree = prefs.backupFolder?.let { Uri.parse(it) } ?: return false
        val resolver = ctx.contentResolver
        return try {
            val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                tree, android.provider.DocumentsContract.getTreeDocumentId(tree),
            )
            val existing = listFolderFiles(ctx, tree)
            val name = uniqueName(fileName(System.currentTimeMillis()), existing.map { it.name }.toSet())
            val doc = android.provider.DocumentsContract.createDocument(resolver, parent, "application/zip", name) ?: return false
            val info = try {
                (resolver.openOutputStream(doc, "wt") ?: throw IllegalStateException("No output")).use { write(ctx, it) }
            } catch (e: Exception) {
                try { android.provider.DocumentsContract.deleteDocument(resolver, doc) } catch (_: Exception) {}
                throw e
            }
            // New backup safely written. FIFO: keep newest 50 app backups.
            val pruned = pruneOldBackups(ctx, tree, protect = doc)
            prefs.backupUri = doc.toString()
            prefs.backupLastAt = info.createdAt
            prefs.backupLastSize = info.bytes
            prefs.backupPending = false
            prefs.backupStatus = "Exported $name (${info.trips} trips)" +
                if (pruned > 0) "; removed $pruned oldest backup(s), keeping $MAX_BACKUP_FILES" else ""
            AppLog.d("Backup", "Backed up ${info.trips} trips to $name; pruned $pruned old backup(s)")
            true
        } catch (e: Exception) {
            AppLog.d("Backup", "Could not back up: $e")
            prefs.backupPending = true
            prefs.backupStatus = "Export pending - will retry: ${e.message ?: e.javaClass.simpleName}"
            false
        }
    }

    /** Direct children of the chosen folder (id, name, last-modified). Empty on any failure. */
    private fun listFolderFiles(ctx: Context, tree: Uri): List<FolderFile> = try {
        val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
            tree, android.provider.DocumentsContract.getTreeDocumentId(tree),
        )
        val cols = arrayOf(
            android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val out = mutableListOf<FolderFile>()
        ctx.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                out += FolderFile(id, name, if (c.isNull(2)) 0L else c.getLong(2))
            }
        }
        out
    } catch (e: Exception) {
        AppLog.d("Backup", "Could not list backup folder: $e")
        emptyList()
    }

    /** Deletes oldest app backups beyond [MAX_BACKUP_FILES]. Returns how many were deleted. */
    private fun pruneOldBackups(ctx: Context, tree: Uri, protect: Uri): Int {
        val protectId = try {
            android.provider.DocumentsContract.getDocumentId(protect)
        } catch (_: Exception) { null }
        var deleted = 0
        for (f in filesToPrune(listFolderFiles(ctx, tree), protectId = protectId)) {
            try {
                val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, f.documentId)
                if (android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, uri)) deleted++
            } catch (e: Exception) {
                AppLog.d("Backup", "Could not delete old backup ${f.name}: $e")
            }
        }
        return deleted
    }

    /** The name of the folder or file at [uri], for showing in Settings. */
    fun displayName(ctx: Context, uri: Uri, tree: Boolean): String? = try {
        val doc = if (tree) android.provider.DocumentsContract.buildDocumentUriUsingTree(
            uri, android.provider.DocumentsContract.getTreeDocumentId(uri),
        ) else uri
        ctx.contentResolver.query(doc, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }

    /** After a trip is saved: back up in the background if the rider asked for it. */
    fun afterTrip(ctx: Context) {
        val prefs = Prefs(ctx)
        if (!prefs.backupAfterTrip || prefs.backupFolder == null) return
        val app = ctx.applicationContext
        prefs.backupPending = true
        prefs.backupStatus = "Trip ended - export queued"
        DriveExportWorker.enqueue(app)
        Thread { if (!toSavedFolder(app)) DriveExportWorker.enqueue(app) }.start()
    }

    /** Manual Export now (Settings). Returns via [done] on a background thread. */
    fun exportNow(ctx: Context, done: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        Prefs(app).backupPending = true
        Thread {
            val ok = toSavedFolder(app)
            if (!ok) DriveExportWorker.enqueue(app)
            done(ok)
        }.start()
    }

    @Suppress("DEPRECATION")
    fun version(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    /** Keeps write access to the chosen backup folder after the app restarts. */
    fun keepAccess(ctx: Context, uri: Uri) {
        try {
            ctx.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: Exception) {
            AppLog.d("Backup", "Could not keep access to the backup folder: $e")
        }
    }
}
