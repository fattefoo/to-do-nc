package de.todonc.domain.model

import java.time.LocalDate

data class MyDayEntry(
    val taskUid: String,
    val localDate: LocalDate,
)
