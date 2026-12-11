package com.harpaz.pulsestride.data

import com.harpaz.pulsestride.model.WalkImportResult
import com.harpaz.pulsestride.model.WalkRepository
import com.harpaz.pulsestride.model.WalkSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomWalkRepository(
    private val dao: WalkSessionDao,
) : WalkRepository {
    override suspend fun save(session: WalkSession) {
        dao.upsert(session.toEntity())
    }

    override suspend fun all(): List<WalkSession> =
        dao.getAll().map { it.toModel() }

    override fun observeAll(): Flow<List<WalkSession>> =
        dao.observeAll().map { entities -> entities.map { it.toModel() } }

    override suspend fun importWalks(walks: List<WalkSession>): WalkImportResult {
        val plan = WalkImportMerger.plan(existing = all(), incoming = walks)
        dao.applyImport(
            deleteIds = plan.deleteIds,
            upserts = plan.upserts.map { it.toEntity() },
        )
        return plan.result
    }
}
