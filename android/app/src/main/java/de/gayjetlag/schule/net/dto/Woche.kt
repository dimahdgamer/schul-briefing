package de.gayjetlag.schule.net.dto

import kotlinx.serialization.Serializable

// DTOs of the Woche screen (GET /week?start=). Lessons, exams, events and leaves use the types in Heute.kt.

/** service.py week(): monday is the Monday of the shown week, days are Monday to Friday. */
@Serializable
data class WeekDto(
    val monday: String = "",
    val today: String = "",
    val has_courses: Boolean = false,
    val source: String? = null,
    val days: List<WeekDayDto> = emptyList(),
)

/** One day column. short is "Mo 07.12."; holiday is a name or null. Lessons never have state "exam" here. */
@Serializable
data class WeekDayDto(
    val date: String = "",
    val label: String = "",
    val short: String = "",
    val holiday: String? = null,
    val lessons: List<LessonDto> = emptyList(),
    val exams: List<ExamDto> = emptyList(),
    val events: List<EventDto> = emptyList(),
    val leaves: List<LeaveDto> = emptyList(),
)
