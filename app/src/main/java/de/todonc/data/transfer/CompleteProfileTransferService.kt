package de.todonc.data.transfer

import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.local.toDomain
import de.todonc.data.security.CredentialStore
import de.todonc.data.security.StoredAccount
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.CancellationException

sealed interface CompleteProfileTransferResult {
    data class Success(val target: StoredAccount, val completedCount: Int) : CompleteProfileTransferResult
    data class DuplicateListTitle(val list: TaskList, val completedCount: Int) : CompleteProfileTransferResult
    data class Failure(
        val list: TaskList?,
        val completedCount: Int,
        val message: String,
        val cause: Throwable? = null,
    ) : CompleteProfileTransferResult
}

/** Transfers every live local root tree while leaving all source data for the caller to remove. */
class CompleteProfileTransferService(
    private val sourceDatabase: ToDoNCDatabase,
    private val credentialStore: CredentialStore,
    private val listTransferService: ListTransferService,
    private val accounts: () -> List<StoredAccount> = credentialStore::loadAll,
) {
    suspend fun transfer(targetAccountId: String): CompleteProfileTransferResult {
        if (credentialStore.load()?.isLocal != true) {
            return CompleteProfileTransferResult.Failure(
                list = null,
                completedCount = 0,
                message = "Die vollständige Übertragung ist nur aus einem lokalen Profil verfügbar.",
            )
        }

        val target = accounts().firstOrNull { it.id == targetAccountId && !it.credentials.isLocal }
            ?: return CompleteProfileTransferResult.Failure(
                list = null,
                completedCount = 0,
                message = "Das ausgewählte Nextcloud-Profil ist nicht verfügbar.",
            )

        var currentList: TaskList? = null
        var completedCount = 0
        return try {
            val roots = sourceDatabase.taskListDao().getAll()
                .map { it.toDomain() }
                .filter { it.parentListId == null && !it.isMyDay && it.deletedAt == null }
                .sortedWith(compareBy(TaskList::order, TaskList::name, TaskList::listId))

            for (root in roots) {
                currentList = root
                when (val result = listTransferService.transfer(
                    sourceListId = root.listId,
                    targetAccountId = target.id,
                    newTitle = root.name,
                    deleteSource = false,
                )) {
                    is TransferResult.Success -> completedCount++
                    is TransferResult.DuplicateListTitle -> return CompleteProfileTransferResult.DuplicateListTitle(
                        list = root,
                        completedCount = completedCount,
                    )
                    is TransferResult.Failure -> return CompleteProfileTransferResult.Failure(
                        list = root,
                        completedCount = completedCount,
                        message = result.message,
                        cause = result.cause,
                    )
                }
            }
            CompleteProfileTransferResult.Success(target, completedCount)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            CompleteProfileTransferResult.Failure(
                list = currentList,
                completedCount = completedCount,
                message = failure.message ?: "Das lokale Profil konnte nicht vollständig übertragen werden.",
                cause = failure,
            )
        }
    }
}
