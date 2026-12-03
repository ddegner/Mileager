package com.daviddegner.mileager.core.data

import android.util.AtomicFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daviddegner.mileager.core.data.repository.ActiveDriveStore
import com.daviddegner.mileager.core.detection.DetectorPhase
import com.daviddegner.mileager.core.detection.DetectorState
import com.daviddegner.mileager.core.detection.LocationSample
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActiveDriveStoreTest {
    @Test fun checkpointRoundTripsAndClears() = runTest {
        val file = Files.createTempFile("drive", ".json").toFile().apply { delete() }
        val store = ActiveDriveStore(AtomicFile(file))
        assertNull(store.load())
        val state = DetectorState(
            phase = DetectorPhase.RECORDING,
            tripId = "abc",
            samples = listOf(LocationSample(1L, 42.0, -71.0, 5.0, 12.0)),
        )
        store.save(state)
        assertEquals(state, store.load())
        store.clear()
        assertNull(store.load())
    }

    @Test fun corruptCheckpointIsIgnored() = runTest {
        val file = Files.createTempFile("drive", ".json").toFile()
        file.writeText("{not json")
        assertNull(ActiveDriveStore(AtomicFile(file)).load())
    }
}
