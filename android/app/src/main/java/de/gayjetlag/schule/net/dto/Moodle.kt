package de.gayjetlag.schule.net.dto

import kotlinx.serialization.Serializable

// Moodle DTOs (backend/app/moodle.py and the /api/moodle routes in main.py). Property names are snake_case.

/** GET /moodle, also the answer of connect, disconnect and refresh. */
@Serializable
data class MoodleOverview(
    val today: String = "",
    val now: String? = null,
    val status: MoodleStatus = MoodleStatus(),
    val deadlines: List<MoodleDeadline> = emptyList(),
    val courses: List<MoodleCourse> = emptyList(),
)

@Serializable
data class MoodleStatus(
    val available: Boolean = false,
    val connected: Boolean = false,
    val needs_login: Boolean = false,
    val site: String? = null,
    val user: String? = null,
    val username: String? = null,
    val last_success: String? = null,
    val last_error: String? = null,
    val mirror_bytes: Long = 0,
    val mirror_cap: Long = 0,
    val max_selected: Int = 0,
)

/** A calendar deadline. id is a string, cmid is 0 when the URL has no module id. */
@Serializable
data class MoodleDeadline(
    val id: String? = null,
    val name: String = "",
    val course_id: Long = 0,
    val course: String = "",
    val module: String = "",
    val due: String? = null,
    val date: String = "",
    val time: String = "",
    val overdue: Boolean = false,
    val action: String? = null,
    val url: String? = null,
    val cmid: Long = 0,
)

/** A course of the list, and the course part of the detail and assignment answers. */
@Serializable
data class MoodleCourse(
    val id: Long = 0,
    val name: String = "",
    val short: String? = null,
    val favourite: Boolean = false,
    val hidden: Boolean = false,
    val selected: Boolean = false,
    val checked_at: String? = null,
    val files: Int = 0,
)

/** GET /moodle/courses/{id}. */
@Serializable
data class MoodleCourseDetail(
    val course: MoodleCourse = MoodleCourse(),
    val sections: List<MoodleSection> = emptyList(),
    val checked_at: String? = null,
    val fetched_at: String? = null,
)

@Serializable
data class MoodleSection(
    val name: String? = null,
    val summary: String? = null,
    val modules: List<MoodleModule> = emptyList(),
    val links: List<MoodleLink> = emptyList(),
)

/** A course module. type "subsection" has nested modules; "files" is the section's embedded files. */
@Serializable
data class MoodleModule(
    val id: Long = 0,
    val type: String = "",
    val name: String = "",
    val text: String? = null,
    val files: List<MoodleFile> = emptyList(),
    val links: List<MoodleLink> = emptyList(),
    val link: String? = null,
    val url: String? = null,
    val assign: MoodleAssignInfo? = null,
    val modules: List<MoodleModule> = emptyList(),
)

@Serializable
data class MoodleLink(
    val label: String = "",
    val url: String = "",
)

/** A file of a course or of an own submission. stored = mirrored on the server, skip = why not. */
@Serializable
data class MoodleFile(
    val id: String = "",
    val name: String = "",
    val folder: String? = null,
    val size: Long = 0,
    val mtime: String? = null,
    val mime: String? = null,
    val stored: Boolean = false,
    val skip: String? = null,
)

/** Settings of an assignment (_assign_info). */
@Serializable
data class MoodleAssignInfo(
    val id: Long = 0,
    val due: String? = null,
    val cutoff: String? = null,
    val opens: String? = null,
    val file_enabled: Boolean = false,
    val max_files: Int = 0,
    val max_bytes: Long = 0,
    val types: String = "",
    val text_enabled: Boolean = false,
    val text_limit: Int = 0,
    val drafts: Boolean = false,
    val statement: String = "",
    val nosubmissions: Boolean = false,
)

/** GET /moodle/assign/{course}/{cmid}. */
@Serializable
data class MoodleAssignment(
    val course: MoodleCourse = MoodleCourse(),
    val cmid: Long = 0,
    val name: String = "",
    val text: String? = null,
    val links: List<MoodleLink> = emptyList(),
    val files: List<MoodleFile> = emptyList(),
    val url: String? = null,
    val assign: MoodleAssignInfo = MoodleAssignInfo(),
    val status: String = "new",
    val modified: String? = null,
    val submitted_files: List<MoodleFile> = emptyList(),
    val submitted_text: String? = null,
    val can_edit: Boolean = false,
    val can_submit: Boolean = false,
    val locked: Boolean = false,
    val grading: String? = null,
    val grade: String? = null,
    val feedback: String? = null,
    val extension: String? = null,
)

/** POST /moodle/assign/{course}/{cmid}/upload. */
@Serializable
data class MoodleUpload(val draft: Long = 0)
