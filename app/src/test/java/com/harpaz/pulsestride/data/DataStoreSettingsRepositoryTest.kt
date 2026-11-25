package com.harpaz.pulsestride.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.harpaz.pulsestride.model.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreSettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createRepo(): DataStoreSettingsRepository {
        val dataStore = PreferenceDataStoreFactory.create(
            produceFile = { tempFolder.newFile("test_settings.preferences_pb") },
        )
        return DataStoreSettingsRepository(dataStore)
    }

    @Test
    fun `default targetRestBpm is 75`() = runTest {
        val repo = createRepo()
        assertEquals(SettingsRepository.DEFAULT_TARGET_BPM, repo.targetRestBpm.first())
    }

    @Test
    fun `setTargetRestBpm clamps to 50 through 110 inclusive`() = runTest {
        val repo = createRepo()

        repo.setTargetRestBpm(30)
        assertEquals(50, repo.targetRestBpm.first())

        repo.setTargetRestBpm(50)
        assertEquals(50, repo.targetRestBpm.first())

        repo.setTargetRestBpm(88)
        assertEquals(88, repo.targetRestBpm.first())

        repo.setTargetRestBpm(110)
        assertEquals(110, repo.targetRestBpm.first())

        repo.setTargetRestBpm(150)
        assertEquals(110, repo.targetRestBpm.first())
    }
}
