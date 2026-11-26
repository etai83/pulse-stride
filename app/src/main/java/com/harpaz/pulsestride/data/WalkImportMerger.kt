package com.harpaz.pulsestride.data

import com.harpaz.pulsestride.model.WalkImportResult
import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.model.WalkSource
import kotlin.math.abs

/**
 * Pure merge logic for imported walks.
 *
 * Rules:
 * - Same id: refresh (update) the row.
 * - Another walk starts within [DEDUP_WINDOW_MS] of the incoming one:
 *   the walk with the higher [WalkSource.priority] wins
 *   (pulsestride > health_connect `hc_` > takeout `tk_`). A lower-priority existing walk
 *   is replaced (deleted); a higher-or-equal one makes the incoming walk a skipped duplicate.
 * - Walks recorded by PulseStride are never deleted or overwritten by an import.
 */
object WalkImportMerger {
    const val DEDUP_WINDOW_MS: Long = 2 * 60 * 1000L

    data class Plan(
        val upserts: List<WalkSession>,
        val deleteIds: List<String>,
        val result: WalkImportResult,
    )

    fun plan(existing: List<WalkSession>, incoming: List<WalkSession>): Plan {
        val working = LinkedHashMap<String, WalkSession>()
        existing.forEach { working[it.id] = it }
        val existingIds = existing.map { it.id }.toSet()

        val upserts = LinkedHashMap<String, WalkSession>()
        val deletes = LinkedHashSet<String>()
        var inserted = 0
        var updated = 0
        var replaced = 0
        var skipped = 0

        for (walk in incoming.sortedBy { it.startedAtMs }) {
            val current = working[walk.id]
            if (current != null) {
                if (!current.isImported) {
                    // Never overwrite a PulseStride-recorded walk.
                    skipped++
                    continue
                }
                working[walk.id] = walk
                upserts[walk.id] = walk
                if (walk.id in existingIds) updated++
                continue
            }

            val clash = working.values.firstOrNull {
                it.id != walk.id && abs(it.startedAtMs - walk.startedAtMs) <= DEDUP_WINDOW_MS
            }
            if (clash != null) {
                if (WalkSource.priority(clash.source) >= WalkSource.priority(walk.source)) {
                    skipped++
                    continue
                }
                working.remove(clash.id)
                upserts.remove(clash.id)
                if (clash.id in existingIds) deletes += clash.id
                replaced++
            } else {
                inserted++
            }
            working[walk.id] = walk
            upserts[walk.id] = walk
        }

        return Plan(
            upserts = upserts.values.toList(),
            deleteIds = deletes.toList(),
            result = WalkImportResult(
                inserted = inserted,
                updated = updated,
                replaced = replaced,
                skippedDuplicates = skipped,
            ),
        )
    }
}
