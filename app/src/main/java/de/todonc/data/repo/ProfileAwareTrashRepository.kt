package de.todonc.data.repo

import de.todonc.domain.model.Task
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.time.Instant

data class ProfileTrashSource(
    val profileId: String,
    val profileName: String,
    val repository: TrashRepository,
)

/** Aggregates independent per-account trash stores without copying rows between databases. */
class ProfileAwareTrashRepository(
    val activeProfileId: String,
    private val sources: List<ProfileTrashSource>,
) {
    private val activeSource = sources.firstOrNull { it.profileId == activeProfileId }
        ?: error("The active profile must have a trash source")

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeGroups(showAllProfiles: Flow<Boolean>): Flow<List<TrashGroup>> =
        showAllProfiles.flatMapLatest { showAll ->
            val visible = if (showAll) sources else listOf(activeSource)
            combine(visible.map { it.repository.observeGroups() }) { groups ->
                groups.flatMap { it }
            }
        }

    fun observeCount(): Flow<Int> = activeSource.repository.observeCount()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCount(showAllProfiles: Flow<Boolean>): Flow<Int> =
        showAllProfiles.flatMapLatest { showAll ->
            val visible = if (showAll) sources else listOf(activeSource)
            combine(visible.map { it.repository.observeCount() }) { counts -> counts.sum() }
        }

    suspend fun restore(task: Task, profileId: String) = source(profileId).repository.restore(task)

    suspend fun restoreGroup(listId: String, profileId: String) =
        source(profileId).repository.restoreGroup(listId)

    suspend fun deletePermanently(task: Task, profileId: String) =
        source(profileId).repository.deletePermanently(task)

    suspend fun deleteGroupPermanently(listId: String, profileId: String) =
        source(profileId).repository.deleteGroupPermanently(listId)

    suspend fun purgeExpired(
        retentionDays: Int,
        showAllProfiles: Boolean = false,
        now: Instant = Instant.now(),
    ) {
        val visible = if (showAllProfiles) sources else listOf(activeSource)
        visible.forEach { it.repository.purgeExpired(retentionDays, now) }
    }

    private fun source(profileId: String): ProfileTrashSource =
        sources.firstOrNull { it.profileId == profileId }
            ?: error("Das Profil für diesen Papierkorb-Eintrag ist nicht mehr verfügbar.")
}
