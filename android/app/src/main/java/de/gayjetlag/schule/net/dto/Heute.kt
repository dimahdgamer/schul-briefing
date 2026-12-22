package de.gayjetlag.schule.net.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// DTOs of the Heute screen (GET /overview, GET /bus, POST /sync) and of the own-course sheet.
// The server sends "" for many empty texts, so the screens test with isNullOrEmpty().

/** GET /overview?date= (service.py overview()). */
@Serializable
data class OverviewDto(
    val today: String = "",
    val now: String? = null,
    val day: DayDto = DayDto(),
    val prev_school_day: String = "",
    val following_school_day: String = "",
    val next_school_day: String = "",
    val next_exam: ExamDto? = null,
    val holidays: List<HolidayDto> = emptyList(),
    val status: OverviewStatusDto = OverviewStatusDto(),
    val open_homework: Int = 0,
    val has_courses: Boolean = false,
    val unexcused_absences: Int = 0,
    val unread_letters: Int = 0,
    val unread_messages: Int = 0,
)

/** The part of service.py status() that Heute uses. account is {"name","class","demo"}. */
@Serializable
data class OverviewStatusDto(
    val last_success: String? = null,
    val last_error: String? = null,
    val demo: Boolean = false,
    val account: JsonElement? = null,
) {
    /** account.class, or null. */
    val className: String?
        get() = ((account as? JsonObject)?.get("class") as? JsonPrimitive)
            ?.takeUnless { it is JsonNull }
            ?.content
            ?.takeIf { it.isNotEmpty() }
}

/** briefing.day_summary() plus in_window. */
@Serializable
data class DayDto(
    val date: String = "",
    val label: String = "",
    val school_day: Boolean = false,
    val in_window: Boolean = true,
    @SerialName("break") val brk: BreakDto? = null,
    val lessons: List<LessonDto> = emptyList(),
    val start: String? = null,
    val end: String? = null,
    val planned_start: String? = null,
    val planned_end: String? = null,
    val late_start: Boolean = false,
    val early_end: Boolean = false,
    val all_cancelled: Boolean = false,
    val has_eva: Boolean = false,
    val full_leave: Boolean = false,
    val changes: List<LessonDto> = emptyList(),
    val eva: List<EvaEntryDto> = emptyList(),
    val leaves: List<LeaveDto> = emptyList(),
    val homework_due: List<HomeworkDto> = emptyList(),
    val exams_today: List<ExamDto> = emptyList(),
    val exams_upcoming: List<ExamDto> = emptyList(),
    val events: List<EventDto> = emptyList(),
)

/** holidays.current_break(): kind is "weekend" or a holiday kind. */
@Serializable
data class BreakDto(
    val name: String = "",
    val until: String = "",
    val back: String = "",
    val kind: String = "",
)

/**
 * One lesson of a day (also used by the week view). hour is a string: "1", "1–2" or "".
 * course_id is only set for an own course. own_cancelled = the user cancelled it on this day.
 */
@Serializable
data class LessonDto(
    val id: String = "",
    val date: String = "",
    val hour: String = "",
    val start: String = "",
    val end: String = "",
    val subject: String = "",
    val teacher: String = "",
    val room: String = "",
    val course: String = "",
    val state: String = "regular",
    val original_subject: String = "",
    val original_room: String = "",
    val comment: String = "",
    val exam_type: String = "",
    val lesson_count: Int = 1,
    val course_id: String = "",
    val own_cancelled: Boolean = false,
)

/** One EVA hour with the tasks of its last lesson. */
@Serializable
data class EvaEntryDto(
    val subject: String = "",
    val hour: String = "",
    val tasks: List<HomeworkDto> = emptyList(),
)

@Serializable
data class HomeworkDto(
    val id: String = "",
    val subject: String = "",
    val text: String = "",
    val due: String = "",
    val done: Boolean = false,
)

/** An exam. span is only set by GET /week. manual = own entry. */
@Serializable
data class ExamDto(
    val id: String = "",
    val subject: String = "",
    val date: String = "",
    val start: String = "",
    val end: String = "",
    val hour: String = "",
    val type: String = "",
    val comment: String = "",
    val manual: Boolean = false,
    val span: String = "",
)

/** A calendar event. start is an ISO timestamp ("2026-12-08T10:00:00+01:00"). */
@Serializable
data class EventDto(
    val title: String = "",
    val start: String = "",
    val end: String? = null,
    val all_day: Boolean = false,
    val location: String = "",
)

/** An own leave on this day (own.leaves_on): hours is "" for a full day. */
@Serializable
data class LeaveDto(
    val from: String = "",
    val to: String = "",
    val hours: String = "",
    val reason: String = "",
    val label: String = "",
)

@Serializable
data class HolidayDto(
    val name: String = "",
    val start: String = "",
    val end: String = "",
    val kind: String = "",
)

/**
 * GET /bus. state: ontime, late, cancelled, missed, unknown, error, unset, none.
 * wanted = planned departure ("07:31"), only on a day with a bus.
 */
@Serializable
data class BusDto(
    val enabled: Boolean = false,
    val state: String? = null,
    val text: String = "",
    val stop: String = "",
    val wanted: String? = null,
)

/** POST /sync. */
@Serializable
data class SyncResultDto(
    val ok: Boolean = false,
    val changes: Int = 0,
    val error: String? = null,
)

/** An own course (GET /own courses[], own.clean_course). weekdays: 0 = Monday ... 4 = Friday. */
@Serializable
data class CourseDto(
    val id: String = "",
    val subject: String = "",
    val weekdays: List<Int> = emptyList(),
    val start: String = "",
    val end: String = "",
    val place: String = "",
    val from: String = "",
    val to: String = "",
    val label: String = "",   // weekday and time text, built by the server (GET /own)
    val next: String? = null, // next date of the course, null when none in the next four months
)
