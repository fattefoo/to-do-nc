package de.todonc.domain.validation

enum class ValidationErrorCode {
    EMPTY_TITLE,
    TITLE_TOO_LONG,
    NOTES_TOO_LONG,
    REMINDER_WITHOUT_DUE,
    REMINDER_AFTER_DUE,
    COMPLETION_TIMESTAMP_MISMATCH,
    INVALID_PRIORITY,
    INVALID_PERCENT_COMPLETE,
    EMPTY_LIST_NAME,
    LIST_NAME_TOO_LONG,
    INVALID_COLOR,
    NEGATIVE_ORDER,
    ORPHAN_PARENT,
    LIST_CYCLE,
    TREE_TOO_DEEP,
}

sealed interface ValidationError {
    val code: ValidationErrorCode

    data object EmptyTitle : ValidationError { override val code = ValidationErrorCode.EMPTY_TITLE }
    data object TitleTooLong : ValidationError { override val code = ValidationErrorCode.TITLE_TOO_LONG }
    data object NotesTooLong : ValidationError { override val code = ValidationErrorCode.NOTES_TOO_LONG }
    data object ReminderWithoutDue : ValidationError { override val code = ValidationErrorCode.REMINDER_WITHOUT_DUE }
    data object ReminderAfterDue : ValidationError { override val code = ValidationErrorCode.REMINDER_AFTER_DUE }
    data object CompletionTimestampMismatch : ValidationError {
        override val code = ValidationErrorCode.COMPLETION_TIMESTAMP_MISMATCH
    }
    data object InvalidPriority : ValidationError { override val code = ValidationErrorCode.INVALID_PRIORITY }
    data object InvalidPercentComplete : ValidationError {
        override val code = ValidationErrorCode.INVALID_PERCENT_COMPLETE
    }
    data object EmptyListName : ValidationError { override val code = ValidationErrorCode.EMPTY_LIST_NAME }
    data object ListNameTooLong : ValidationError { override val code = ValidationErrorCode.LIST_NAME_TOO_LONG }
    data object InvalidColor : ValidationError { override val code = ValidationErrorCode.INVALID_COLOR }
    data object NegativeOrder : ValidationError { override val code = ValidationErrorCode.NEGATIVE_ORDER }
    data class OrphanParent(val listId: String, val parentListId: String) : ValidationError {
        override val code = ValidationErrorCode.ORPHAN_PARENT
    }
    data class ListCycle(val listIds: Set<String>) : ValidationError {
        override val code = ValidationErrorCode.LIST_CYCLE
    }
    data class TreeTooDeep(val listId: String, val depth: Int, val maximum: Int) : ValidationError {
        override val code = ValidationErrorCode.TREE_TOO_DEEP
    }
}
