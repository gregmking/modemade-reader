package com.gregmking.modemade.reader.data.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.content.Context
import android.database.SQLException
import android.os.ParcelFileDescriptor
import android.util.AtomicFile
import android.util.Log
import com.gregmking.modemade.reader.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The library as Android's own cloud backup keeps it (see data_extraction_rules.xml): addresses and your place, as one
 * small file. The database won't do, since the texts in it can pass the 25 MB where Android stops backing up.
 *
 * On a new phone Android puts the file back before Reader can be opened, and [LibraryBackupAgent] leaves a mark. The
 * next start finds the mark in [begin] and adds what is in the file to the library.
 */
@Singleton
class LibrarySnapshot @Inject constructor(@param:ApplicationContext private val context: Context, @param:ApplicationScope private val scope: CoroutineScope, private val backup: Backup) {
    private val file = File(context.filesDir, PATH)
    private val mark = mark(context)
    private val one = Mutex()

    /** Call when the app starts. True if a library was brought back, whose articles have no text yet. */
    suspend fun begin(): Boolean = one.withLock {
        withContext(Dispatchers.IO) {
            // Android may have started the app to put the files back. They may not be whole yet.
            if (!mark.exists() || isRestoringHere) return@withContext false
            val restored = try {
                // A move to a new phone brings the database itself, and no file.
                if (file.exists()) GZIPInputStream(AtomicFile(file).openRead()).use(Library::read).let { backup.restore(it); true } else false
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't read the library Android restored", e)
                false
            } catch (e: SQLException) {
                // No space for it, most likely. The next start tries again.
                Log.w(TAG, "Couldn't bring the library back", e)
                return@withContext false
            }
            mark.delete()
            restored
        }
    }

    /** Brings the file up to date, for when Android next makes a backup. Leaves one alone that is still to be restored. */
    suspend fun save(): Unit = one.withLock {
        withContext(Dispatchers.IO) {
            if (mark.exists()) return@withContext
            val library = backup.collect(withSettings = false).encoded()
            // Android may have begun to put the file back meanwhile.
            synchronized(markLock) { if (!mark.exists()) write(library) }
        }
    }

    /** [save] without waiting for it. Not managing to is no reason to stop anything. */
    fun saveSoon() {
        fun failed(e: Exception) = Log.w(TAG, "Couldn't keep the library for Android's backup", e)
        scope.launch { try { save() } catch (e: IOException) { failed(e) } catch (e: SQLException) { failed(e) } }
    }

    private fun write(library: ByteArray) {
        file.parentFile?.mkdirs()
        val target = AtomicFile(file)
        val out = target.startWrite()
        try {
            val zip = GZIPOutputStream(out)
            zip.write(library)
            zip.finish()
            target.finishWrite(out)
        } catch (e: IOException) {
            target.failWrite(out)
            throw e
        }
    }

    companion object {
        /** In the app's files, as data_extraction_rules.xml names it. */
        const val PATH = "backup/library.json.gz"
        private const val TAG = "LibrarySnapshot"

        /** There from before Android puts the first file back until [begin] has dealt with it. Never backed up. */
        internal fun mark(context: Context) = File(context.noBackupFilesDir, "files-restored")
        private val markLock = Any()

        /** This process is the one Android puts the files back in. */
        @Volatile internal var isRestoringHere = false

        internal fun restoring(context: Context) = synchronized(markLock) {
            isRestoringHere = true
            mark(context).writeText("")
        }
    }
}

/** Notes that Android is putting the app's files back. Which files those are is left to data_extraction_rules.xml. */
class LibraryBackupAgent : BackupAgent() {
    override fun onRestoreFile(data: ParcelFileDescriptor?, size: Long, destination: File?, type: Int, mode: Long, mtime: Long) {
        LibrarySnapshot.restoring(this)
        super.onRestoreFile(data, size, destination, type, mode, mtime)
    }

    // Only for backups of keys and values, which Reader has none of.
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}
