package com.daviddegner.mileager.core.data.repository

import android.content.Context
import android.util.AtomicFile
import com.daviddegner.mileager.core.detection.DetectorState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** Persists the detector's state between process lives. */
interface DriveCheckpointStore {
    suspend fun load(): DetectorState?
    suspend fun save(state: DetectorState)
    suspend fun clear()
}

/**
 * Checkpoints the detector's state so a drive in progress survives the system
 * killing the tracking service. Stored in no-backup storage: raw location fixes
 * never leave the device, even through Android backup.
 */
@Singleton
class ActiveDriveStore internal constructor(private val file: AtomicFile) : DriveCheckpointStore {

    @Inject constructor(@ApplicationContext context: Context) :
        this(AtomicFile(File(context.noBackupFilesDir, "active_drive.json")))

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun load(): DetectorState? = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString(DetectorState.serializer(), file.readFully().decodeToString()) }.getOrNull()
    }

    override suspend fun save(state: DetectorState) = withContext(Dispatchers.IO) {
        val bytes = json.encodeToString(DetectorState.serializer(), state).encodeToByteArray()
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) { file.delete() }
}
