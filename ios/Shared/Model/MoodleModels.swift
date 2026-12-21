import Foundation

struct MoodleOverview: Codable, Equatable, Sendable {
    var today = ""
    var now: String?
    var status = MoodleStatus()
    var deadlines: [MoodleDeadline] = []
    var courses: [MoodleCourse] = []

    private enum CodingKeys: String, CodingKey {
        case today, now, status, deadlines, courses
    }
}

extension MoodleOverview {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        today = try values.decodeIfPresent(String.self, forKey: .today) ?? today
        now = try values.decodeIfPresent(String.self, forKey: .now)
        status = try values.decodeIfPresent(MoodleStatus.self, forKey: .status) ?? status
        deadlines = try values.decodeIfPresent([MoodleDeadline].self, forKey: .deadlines) ?? deadlines
        courses = try values.decodeIfPresent([MoodleCourse].self, forKey: .courses) ?? courses
    }
}

struct MoodleStatus: Codable, Equatable, Sendable {
    var available = false
    var connected = false
    var needsLogin = false
    var site: String?
    var user: String?
    var username: String?
    var lastSuccess: String?
    var lastError: String?
    var mirrorBytes: Int64 = 0
    var mirrorCap: Int64 = 0
    var maxSelected = 0

    private enum CodingKeys: String, CodingKey {
        case available, connected, site, user, username
        case needsLogin = "needs_login"
        case lastSuccess = "last_success"
        case lastError = "last_error"
        case mirrorBytes = "mirror_bytes"
        case mirrorCap = "mirror_cap"
        case maxSelected = "max_selected"
    }
}

extension MoodleStatus {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        available = try values.decodeIfPresent(Bool.self, forKey: .available) ?? available
        connected = try values.decodeIfPresent(Bool.self, forKey: .connected) ?? connected
        needsLogin = try values.decodeIfPresent(Bool.self, forKey: .needsLogin) ?? needsLogin
        site = try values.decodeIfPresent(String.self, forKey: .site)
        user = try values.decodeIfPresent(String.self, forKey: .user)
        username = try values.decodeIfPresent(String.self, forKey: .username)
        lastSuccess = try values.decodeIfPresent(String.self, forKey: .lastSuccess)
        lastError = try values.decodeIfPresent(String.self, forKey: .lastError)
        mirrorBytes = try values.decodeIfPresent(Int64.self, forKey: .mirrorBytes) ?? mirrorBytes
        mirrorCap = try values.decodeIfPresent(Int64.self, forKey: .mirrorCap) ?? mirrorCap
        maxSelected = try values.decodeIfPresent(Int.self, forKey: .maxSelected) ?? maxSelected
    }
}

struct MoodleDeadline: Codable, Equatable, Sendable {
    var id: String?
    var name = ""
    var courseId: Int64 = 0
    var course = ""
    var module = ""
    var due: String?
    var date = ""
    var time = ""
    var overdue = false
    var action: String?
    var url: String?
    var cmid: Int64 = 0

    private enum CodingKeys: String, CodingKey {
        case id, name, course, module, due
        case date, time, overdue, action, url
        case cmid
        case courseId = "course_id"
    }
}

extension MoodleDeadline {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id)
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
        courseId = try values.decodeIfPresent(Int64.self, forKey: .courseId) ?? courseId
        course = try values.decodeIfPresent(String.self, forKey: .course) ?? course
        module = try values.decodeIfPresent(String.self, forKey: .module) ?? module
        due = try values.decodeIfPresent(String.self, forKey: .due)
        date = try values.decodeIfPresent(String.self, forKey: .date) ?? date
        time = try values.decodeIfPresent(String.self, forKey: .time) ?? time
        overdue = try values.decodeIfPresent(Bool.self, forKey: .overdue) ?? overdue
        action = try values.decodeIfPresent(String.self, forKey: .action)
        url = try values.decodeIfPresent(String.self, forKey: .url)
        cmid = try values.decodeIfPresent(Int64.self, forKey: .cmid) ?? cmid
    }
}

struct MoodleCourse: Codable, Equatable, Sendable {
    var id: Int64 = 0
    var name = ""
    var short: String?
    var favourite = false
    var hidden = false
    var selected = false
    var checkedAt: String?
    var files = 0

    private enum CodingKeys: String, CodingKey {
        case id, name, short, favourite, hidden
        case selected, files
        case checkedAt = "checked_at"
    }
}

extension MoodleCourse {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(Int64.self, forKey: .id) ?? id
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
        short = try values.decodeIfPresent(String.self, forKey: .short)
        favourite = try values.decodeIfPresent(Bool.self, forKey: .favourite) ?? favourite
        hidden = try values.decodeIfPresent(Bool.self, forKey: .hidden) ?? hidden
        selected = try values.decodeIfPresent(Bool.self, forKey: .selected) ?? selected
        checkedAt = try values.decodeIfPresent(String.self, forKey: .checkedAt)
        files = try values.decodeIfPresent(Int.self, forKey: .files) ?? files
    }
}

struct MoodleCourseDetail: Codable, Equatable, Sendable {
    var course = MoodleCourse()
    var sections: [MoodleSection] = []
    var checkedAt: String?
    var fetchedAt: String?

    private enum CodingKeys: String, CodingKey {
        case course, sections
        case checkedAt = "checked_at"
        case fetchedAt = "fetched_at"
    }
}

extension MoodleCourseDetail {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        course = try values.decodeIfPresent(MoodleCourse.self, forKey: .course) ?? course
        sections = try values.decodeIfPresent([MoodleSection].self, forKey: .sections) ?? sections
        checkedAt = try values.decodeIfPresent(String.self, forKey: .checkedAt)
        fetchedAt = try values.decodeIfPresent(String.self, forKey: .fetchedAt)
    }
}

struct MoodleSection: Codable, Equatable, Sendable {
    var name: String?
    var summary: String?
    var modules: [MoodleModule] = []
    var links: [MoodleLink] = []

    private enum CodingKeys: String, CodingKey {
        case name, summary, modules, links
    }
}

extension MoodleSection {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        name = try values.decodeIfPresent(String.self, forKey: .name)
        summary = try values.decodeIfPresent(String.self, forKey: .summary)
        modules = try values.decodeIfPresent([MoodleModule].self, forKey: .modules) ?? modules
        links = try values.decodeIfPresent([MoodleLink].self, forKey: .links) ?? links
    }
}

// A subsection may contain nested modules.
struct MoodleModule: Codable, Equatable, Sendable {
    var id: Int64 = 0
    var type = ""
    var name = ""
    var text: String?
    var files: [MoodleFile] = []
    var links: [MoodleLink] = []
    var link: String?
    var url: String?
    var assign: MoodleAssignInfo?
    var modules: [MoodleModule] = []

    private enum CodingKeys: String, CodingKey {
        case id, type, name, text, files
        case links, link, url, assign, modules
    }
}

extension MoodleModule {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(Int64.self, forKey: .id) ?? id
        type = try values.decodeIfPresent(String.self, forKey: .type) ?? type
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
        text = try values.decodeIfPresent(String.self, forKey: .text)
        files = try values.decodeIfPresent([MoodleFile].self, forKey: .files) ?? files
        links = try values.decodeIfPresent([MoodleLink].self, forKey: .links) ?? links
        link = try values.decodeIfPresent(String.self, forKey: .link)
        url = try values.decodeIfPresent(String.self, forKey: .url)
        assign = try values.decodeIfPresent(MoodleAssignInfo.self, forKey: .assign)
        modules = try values.decodeIfPresent([MoodleModule].self, forKey: .modules) ?? modules
    }
}

struct MoodleLink: Codable, Equatable, Sendable {
    var label = ""
    var url = ""

    private enum CodingKeys: String, CodingKey {
        case label, url
    }
}

extension MoodleLink {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        label = try values.decodeIfPresent(String.self, forKey: .label) ?? label
        url = try values.decodeIfPresent(String.self, forKey: .url) ?? url
    }
}

struct MoodleFile: Codable, Equatable, Sendable {
    var id = ""
    var name = ""
    var folder: String?
    var size: Int64 = 0
    var mtime: String?
    var mime: String?
    var stored = false
    var skip: String?

    private enum CodingKeys: String, CodingKey {
        case id, name, folder, size, mtime
        case mime, stored, skip
    }
}

extension MoodleFile {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(String.self, forKey: .id) ?? id
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
        folder = try values.decodeIfPresent(String.self, forKey: .folder)
        size = try values.decodeIfPresent(Int64.self, forKey: .size) ?? size
        mtime = try values.decodeIfPresent(String.self, forKey: .mtime)
        mime = try values.decodeIfPresent(String.self, forKey: .mime)
        stored = try values.decodeIfPresent(Bool.self, forKey: .stored) ?? stored
        skip = try values.decodeIfPresent(String.self, forKey: .skip)
    }
}

struct MoodleAssignInfo: Codable, Equatable, Sendable {
    var id: Int64 = 0
    var due: String?
    var cutoff: String?
    var opens: String?
    var fileEnabled = false
    var maxFiles = 0
    var maxBytes: Int64 = 0
    var types = ""
    var textEnabled = false
    var textLimit = 0
    var drafts = false
    var statement = ""
    var nosubmissions = false

    private enum CodingKeys: String, CodingKey {
        case id, due, cutoff, opens, types
        case drafts, statement, nosubmissions
        case fileEnabled = "file_enabled"
        case maxFiles = "max_files"
        case maxBytes = "max_bytes"
        case textEnabled = "text_enabled"
        case textLimit = "text_limit"
    }
}

extension MoodleAssignInfo {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decodeIfPresent(Int64.self, forKey: .id) ?? id
        due = try values.decodeIfPresent(String.self, forKey: .due)
        cutoff = try values.decodeIfPresent(String.self, forKey: .cutoff)
        opens = try values.decodeIfPresent(String.self, forKey: .opens)
        fileEnabled = try values.decodeIfPresent(Bool.self, forKey: .fileEnabled) ?? fileEnabled
        maxFiles = try values.decodeIfPresent(Int.self, forKey: .maxFiles) ?? maxFiles
        maxBytes = try values.decodeIfPresent(Int64.self, forKey: .maxBytes) ?? maxBytes
        types = try values.decodeIfPresent(String.self, forKey: .types) ?? types
        textEnabled = try values.decodeIfPresent(Bool.self, forKey: .textEnabled) ?? textEnabled
        textLimit = try values.decodeIfPresent(Int.self, forKey: .textLimit) ?? textLimit
        drafts = try values.decodeIfPresent(Bool.self, forKey: .drafts) ?? drafts
        statement = try values.decodeIfPresent(String.self, forKey: .statement) ?? statement
        nosubmissions = try values.decodeIfPresent(Bool.self, forKey: .nosubmissions) ?? nosubmissions
    }
}

// The effective deadline can differ from the original due date.
struct MoodleAssignment: Codable, Equatable, Sendable {
    var course = MoodleCourse()
    var cmid: Int64 = 0
    var name = ""
    var text: String?
    var links: [MoodleLink] = []
    var files: [MoodleFile] = []
    var url: String?
    var assign = MoodleAssignInfo()
    var status = "new"
    var modified: String?
    var submittedFiles: [MoodleFile] = []
    var submittedText: String?
    var canEdit = false
    var canSubmit = false
    var locked = false
    var grading: String?
    var grade: String?
    var feedback: String?
    var extensionDate: String?

    private enum CodingKeys: String, CodingKey {
        case course, cmid, name, text, links
        case files, url, assign, status, modified
        case locked, grading, grade, feedback
        case submittedFiles = "submitted_files"
        case submittedText = "submitted_text"
        case canEdit = "can_edit"
        case canSubmit = "can_submit"
        case extensionDate = "extension"
    }
}

extension MoodleAssignment {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        course = try values.decodeIfPresent(MoodleCourse.self, forKey: .course) ?? course
        cmid = try values.decodeIfPresent(Int64.self, forKey: .cmid) ?? cmid
        name = try values.decodeIfPresent(String.self, forKey: .name) ?? name
        text = try values.decodeIfPresent(String.self, forKey: .text)
        links = try values.decodeIfPresent([MoodleLink].self, forKey: .links) ?? links
        files = try values.decodeIfPresent([MoodleFile].self, forKey: .files) ?? files
        url = try values.decodeIfPresent(String.self, forKey: .url)
        assign = try values.decodeIfPresent(MoodleAssignInfo.self, forKey: .assign) ?? assign
        status = try values.decodeIfPresent(String.self, forKey: .status) ?? status
        modified = try values.decodeIfPresent(String.self, forKey: .modified)
        submittedFiles = try values.decodeIfPresent([MoodleFile].self, forKey: .submittedFiles) ?? submittedFiles
        submittedText = try values.decodeIfPresent(String.self, forKey: .submittedText)
        canEdit = try values.decodeIfPresent(Bool.self, forKey: .canEdit) ?? canEdit
        canSubmit = try values.decodeIfPresent(Bool.self, forKey: .canSubmit) ?? canSubmit
        locked = try values.decodeIfPresent(Bool.self, forKey: .locked) ?? locked
        grading = try values.decodeIfPresent(String.self, forKey: .grading)
        grade = try values.decodeIfPresent(String.self, forKey: .grade)
        feedback = try values.decodeIfPresent(String.self, forKey: .feedback)
        extensionDate = try values.decodeIfPresent(String.self, forKey: .extensionDate)
    }
}

struct MoodleUpload: Codable, Equatable, Sendable {
    var draft: Int64 = 0

    private enum CodingKeys: String, CodingKey {
        case draft
    }
}

extension MoodleUpload {
    init(from decoder: Decoder) throws {
        self.init()
        let values = try decoder.container(keyedBy: CodingKeys.self)
        draft = try values.decodeIfPresent(Int64.self, forKey: .draft) ?? draft
    }
}
