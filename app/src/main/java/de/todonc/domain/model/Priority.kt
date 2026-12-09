package de.todonc.domain.model

/** Legacy UI shorthand; Task.priority's raw 0–9 value remains authoritative. */
@Deprecated("Use the raw task priority and derived Importance instead")
enum class Priority(val calDavValue: Int) {
    LOW(9),
    NORMAL(5),
    HIGH(1),
}
