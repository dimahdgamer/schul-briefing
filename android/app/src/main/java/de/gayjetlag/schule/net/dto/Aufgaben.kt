package de.gayjetlag.schule.net.dto

import kotlinx.serialization.Serializable

// DTOs of the Aufgaben screen. Property names are the server's snake_case names.

/** GET /homework. */
@Serializable
data class HomeworkPage(
    val today: String = "",
    val items: List<Homework> = emptyList(),
)

@Serializable
data class Homework(
    val id: String = "",
    val subject: String = "",
    val text: String = "",
    val due: String = "",
    val assigned: String = "",
    val teacher: String = "",
    val done: Boolean = false,
    val manual: Boolean = false,
    val due_estimated: Boolean = false,
    val eva: Boolean = false,
)

/** GET /exams. */
@Serializable
data class ExamsPage(
    val today: String = "",
    val items: List<Exam> = emptyList(),
)

/** An exam from Schulmanager or a manual one. hour is "3", "3/4" or "" (manual). */
@Serializable
data class Exam(
    val id: String = "",
    val date: String = "",
    val subject: String = "",
    val type: String = "",
    val hour: String = "",
    val start: String = "",
    val end: String = "",
    val comment: String = "",
    val manual: Boolean = false,
)

/** GET /own: the manual entries, the subjects and the class hours. */
@Serializable
data class OwnData(
    val today: String = "",
    val subjects: List<String> = emptyList(),
    val homework: List<OwnHomework> = emptyList(),
    val leaves: List<Leave> = emptyList(),
    val hours: List<ClassHour> = emptyList(),
)

/** A manual homework entry as stored. due is "" when the next lesson of the subject sets it. */
@Serializable
data class OwnHomework(
    val id: String = "",
    val subject: String = "",
    val text: String = "",
    val assigned: String = "",
    val due: String = "",
)

/** A leave of absence. hour_from and hour_to are "" for a full day. */
@Serializable
data class Leave(
    val id: String = "",
    val from: String = "",
    val to: String = "",
    val hour_from: String = "",
    val hour_to: String = "",
    val reason: String = "",
)

@Serializable
data class ClassHour(
    val hour: String = "",
    val start: String = "",
    val end: String = "",
)

/** GET /absences. reason is "disabled", "error" or "waiting" when available is false. */
@Serializable
data class Absences(
    val available: Boolean = false,
    val reason: String? = null,
    val error: String? = null,
    val totals: AbsenceTotals = AbsenceTotals(),
    val has_list: Boolean = false,
    val unexcused_entries: Int = 0,
    val items: List<Absence> = emptyList(),
    val by_subject: List<AbsenceSubject> = emptyList(),
    val fetched_at: String? = null,
)

@Serializable
data class AbsenceTotals(
    val absent: Int = 0,
    val total: Int = 0,
    val unexcused: Int = 0,
)

@Serializable
data class Absence(
    val id: String = "",
    val date: String = "",
    val span: String = "",
    val info: List<String> = emptyList(),
    val marks: List<String> = emptyList(),
    val unexcused: Boolean = false,
    val late: Boolean = false,
)

@Serializable
data class AbsenceSubject(
    val subject: String = "",
    val absent: Int = 0,
    val total: Int = 0,
    val unexcused: Int = 0,
)

/** GET /eva. */
@Serializable
data class EvaStats(
    val since: String = "",
    val totals: EvaTotals = EvaTotals(),
    val by_subject: List<EvaSubject> = emptyList(),
    val by_weekday: List<EvaWeekday> = emptyList(),
    val by_month: List<EvaMonth> = emptyList(),
    val estimated_until: String? = null,
    val upcoming_eva: Int = 0,
    /** The current school half year, for example "2026-2". The fields above are for this half year. */
    val period: String = "",
    /** The half years of this school year and "all", each with its own numbers. */
    val periods: List<EvaPeriod> = emptyList(),
)

/** One choice of the EVA period switch. */
@Serializable
data class EvaPeriod(
    val id: String = "",
    val label: String = "",
    val stats: EvaStats = EvaStats(),
)

@Serializable
data class EvaTotals(
    val eva_hours: Int = 0,
    val eva_percent: Double = 0.0,
    val planned_hours: Int = 0,
    val avg_per_week: Double = 0.0,
    val weeks: Int = 0,
    val eva_days: Int = 0,
    val school_days: Int = 0,
    val avg_per_eva_day: Double = 0.0,
)

@Serializable
data class EvaSubject(
    val subject: String = "",
    val eva: Int = 0,
    val percent_of_subject: Double = 0.0,
)

@Serializable
data class EvaWeekday(
    val label: String = "",
    val eva: Int = 0,
    val percent: Double = 0.0,
)

/** month is "YYYY-MM". */
@Serializable
data class EvaMonth(
    val month: String = "",
    val eva: Int = 0,
    val percent: Double = 0.0,
)

/** GET and PUT /eva/compare. */
@Serializable
data class EvaCompare(
    val enabled: Boolean = false,
    val items: List<EvaCompareItem> = emptyList(),
)

@Serializable
data class EvaCompareItem(
    val name: String = "",
    val me: Boolean = false,
    val eva_percent: Double = 0.0,
    val eva_hours: Int = 0,
    val avg_per_week: Double = 0.0,
)
