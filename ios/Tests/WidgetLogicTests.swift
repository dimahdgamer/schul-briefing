import XCTest
@testable import Schule

final class WidgetLogicTests: XCTestCase {
    private let today = "2026-12-21"
    private let morning = parseTimestamp("2026-12-21T08:00:00")!

    func testTimelinesAndKinds() {
        let kinds = SchoolWidgetKind.allCases
        XCTAssertEqual(kinds.map(\.rawValue), [
            "stundenplan", "stundenplan-breit", "tagesplan", "hausaufgaben", "klausur", "bus",
            "aenderungen", "moodle-fristen", "woche", "beginn-schluss", "ferien", "post", "schulblick"
        ])
        XCTAssertEqual(kinds.filter(\.timed), [.schedule, .wide, .day, .hours, .glance])
    }

    func testInlineAndCountdownUseTheEntryDate() {
        let lesson = LessonDto(start: "07:55", end: "08:40", subject: "Mathe", room: "A112")
        let day = DayDto(date: today, lessons: [lesson])
        let data = WidgetPayload(overview: OverviewDto(day: day), savedAt: morning)
        let entry = SchoolEntry(date: morning, data: data)
        XCTAssertEqual(entry.inline, "Mathe · A112 · bis 08:40")
        XCTAssertEqual(entry.countdown?.upperBound, parseTimestamp("2026-12-21T08:40:00"))
        XCTAssertNil(entry.oldStamp)
        let later = SchoolEntry(date: morning.addingTimeInterval(2400), data: data)
        XCTAssertNil(later.countdown)
        XCTAssertEqual(later.oldStamp, "Stand 08:00")
        XCTAssertEqual(later.lesson.title, "Unterricht vorbei")
    }

    func testHoursAndChanges() {
        let change = LessonDto(hour: "3", room: "A112", state: "room-change", originalRoom: "A115")
        let day = DayDto(date: today, start: "08:50", end: "13:10", lateStart: true,
                         earlyEnd: true, changes: [change])
        let entry = SchoolEntry(date: morning, data: WidgetPayload(overview: OverviewDto(day: day)))
        XCTAssertEqual(entry.timeSpan, "08:50–13:10")
        XCTAssertEqual(entry.hourNotes, "später los · früher Schluss")
        XCTAssertEqual(WidgetLogic.changes(day).prefix(2), ["Später los: Beginn 08:50", "Früher Schluss"])
        XCTAssertTrue(WidgetLogic.changes(day).last?.contains("Raum A112 statt A115") == true)
    }

    func testDailyPlanAddsMissingExamsAndLongGapsOnly() {
        let lessons = [
            LessonDto(start: "07:55", end: "08:40", subject: "A"),
            LessonDto(start: "09:10", end: "09:30", subject: "B"),
            LessonDto(start: "10:01", end: "10:45", subject: "C")
        ]
        let exam = ExamDto(id: "3", subject: "Deutsch", start: "10:45", end: "11:15")
        var day = DayDto(lessons: lessons, examsToday: [exam])
        let rows = WidgetPlanRow.rows(day)
        XCTAssertEqual(rows.count, 5)
        XCTAssertEqual(rows[2], .gap)
        day.lessons.append(LessonDto(id: "exam:3", start: "10:45", end: "11:15", state: "exam"))
        XCTAssertEqual(WidgetPlanRow.rows(day).count, 5)
    }

    func testHomeworkFilterAndDueDate() {
        let items = [
            Homework(subject: "Sport", due: "2026-12-27"),
            Homework(subject: "Bio", due: "2026-12-22", dueEstimated: true),
            Homework(subject: "Bio", due: "2026-12-23", done: true),
            Homework(subject: "Bio", due: "2026-12-20"),
            Homework(subject: "Bio", due: "2026-12-21")
        ]
        let data = WidgetPayload(homework: HomeworkPage(items: items), subject: "Bio")
        let entry = SchoolEntry(date: morning, data: data)
        XCTAssertEqual(entry.openHomework.map(\.due), [today, "2026-12-22"])
        XCTAssertEqual(entry.openHomework.map { entry.due($0) }, ["heute", "ca. morgen"])
        XCTAssertEqual(entry.due(items[0]), "So")
    }

    func testUpcomingExamFallback() throws {
        let page = ExamsPage(items: [Exam(date: "2026-12-20"), Exam(date: today, subject: "Bio", hour: "3–4")])
        let entry = SchoolEntry(date: morning, data: WidgetPayload(exams: page))
        let next = try XCTUnwrap(entry.nextExam)
        XCTAssertEqual(next.subject, "Bio")
        XCTAssertEqual(entry.examTiming(next), "heute 3.–4. Std.")
        XCTAssertEqual(entry.data.target(.exam).absoluteString, "schule://aufgaben?tab=klausuren")
    }

    func testBusRefreshWindow() throws {
        let day = DayDto(date: today, schoolDay: true)
        let legs = [BusLeg(dep: "08:10"), BusLeg(dep: "08:30")]
        let settings = SettingsDto(busByHour: ["2": BusEntry(legs: legs)], busWatch: 20)
        let window = try XCTUnwrap(WidgetLogic.busWindow(day, today, "08:10", "2", settings))
        XCTAssertEqual(WidgetClock.timestamp(window.lowerBound), "Stand 07:50")
        XCTAssertEqual(WidgetClock.timestamp(window.upperBound), "Stand 08:30")
        let data = WidgetPayload(busWindow: window)
        XCTAssertEqual(data.refreshDate(morning, for: .bus), morning.addingTimeInterval(900))
        let before = morning.addingTimeInterval(-1200)
        XCTAssertEqual(data.refreshDate(before, for: .bus), window.lowerBound)
        XCTAssertNil(WidgetLogic.busWindow(DayDto(date: today), today, "08:10", "2", settings))
    }

    func testDeadlineOrderAndLinks() throws {
        let data = MoodleOverview(deadlines: [
            MoodleDeadline(name: "Z", date: today, time: "15:00"),
            MoodleDeadline(name: "Y", date: today, time: "12:00"),
            MoodleDeadline(name: "X", courseId: 7, date: "2026-12-20", overdue: true, cmid: 99)
        ])
        let entry = SchoolEntry(date: morning, data: WidgetPayload(moodle: data))
        XCTAssertEqual(entry.deadlines.map(\.name), ["X", "Y", "Z"])
        XCTAssertEqual(entry.deadline(entry.deadlines[1]), "heute 12:00")
        XCTAssertEqual(WidgetLinks.deadline(entry.deadlines[0]).absoluteString, "schule://moodle?course=7&assign=99")
        XCTAssertEqual(WidgetLinks.deadline(entry.deadlines[1]).absoluteString, "schule://moodle")
    }

    func testCurrentWeekAndFridayBoundary() {
        let friday = DayDto(date: "2026-12-18", lessons: [LessonDto(start: "12:20", end: "13:05")])
        XCTAssertEqual(WidgetLogic.weekMonday("2026-12-18", 13 * 60 + 4, friday), "2026-12-14")
        XCTAssertEqual(WidgetLogic.weekMonday("2026-12-18", 13 * 60 + 5, friday), today)
        XCTAssertEqual(WidgetLogic.weekMonday("2026-12-19", 0, nil), today)
        XCTAssertEqual(WidgetLogic.weekMonday("2026-12-20", 0, nil), today)
        XCTAssertEqual(WidgetLogic.weekMonday(today, 9 * 60, nil), today)
    }

    func testWeekGridAlignsDoubleLessonsAndExams() {
        let day = WeekDayDto(date: today,
                             lessons: [LessonDto(hour: "1–2", start: "07:55", subject: "Mathe", lessonCount: 2)],
                             exams: [ExamDto(subject: "Bio", start: "08:40", span: "2–3")])
        let grid = WidgetWeek(WeekDto(monday: today, days: [day]))
        XCTAssertEqual(grid.columns.count, 5)
        XCTAssertEqual(grid.hours, ["1", "2", "3"])
        XCTAssertEqual(grid.columns[0].cells["1"]?.subject, "Mathe")
        XCTAssertEqual(grid.columns[0].cells["2"]?.state, "exam")
        XCTAssertEqual(grid.columns[0].cells["3"]?.subject, "Bio")
    }

    func testHolidayCountdownExcludesWeekendsAndPublicHolidays() throws {
        let summer = HolidayDto(name: "Ferien", start: "2026-12-28", end: "2027-01-06", kind: "school")
        let holiday = HolidayDto(name: "Feiertag", start: "2026-12-24", end: "2026-12-25", kind: "public")
        let overview = OverviewDto(holidays: [holiday, summer])
        let upcoming = try XCTUnwrap(WidgetHoliday(overview, today: today))
        XCTAssertEqual(upcoming.count, 2)
        XCTAssertFalse(upcoming.ongoing)
        var current = overview
        current.day = DayDto(date: "2026-12-29", brk: BreakDto(name: "Ferien", back: "2027-01-07", kind: "school"))
        let ongoing = try XCTUnwrap(WidgetHoliday(current, today: "2026-12-29"))
        XCTAssertTrue(ongoing.ongoing)
        XCTAssertEqual(ongoing.count, 9)
    }

    func testPostUsesOnlyOwnerUnreadThread() {
        let inbox = Inbox(threads: [
            InboxThread(subscriptionId: "501", lastAt: "2026-12-21T07:00:00", unread: 2),
            InboxThread(subscriptionId: "502", lastAt: "2026-12-21T07:30:00", unread: 0),
            InboxThread(subscriptionId: "503", lastAt: "2026-12-21T06:30:00", unread: 1)
        ])
        let owner = WidgetPayload(inbox: inbox, owner: true)
        let friend = WidgetPayload(inbox: inbox, owner: false)
        XCTAssertEqual(owner.target(.post).absoluteString, "schule://post?thread=501")
        XCTAssertNil(friend.latestThread)
        XCTAssertEqual(friend.target(.post).absoluteString, "schule://post")
    }
}
