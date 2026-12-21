import Foundation
import XCTest
@testable import Schule

final class HeuteLogicTests: XCTestCase {
    private func lesson(_ start: String, _ end: String, _ state: String = "regular") -> LessonDto {
        LessonDto(hour: "1", start: start, end: end, subject: "Mathe", state: state)
    }

    func testDecodesDemoOverview() throws {
        let data = try JSONDecoder().decode(OverviewDto.self, from: Data(overviewJSON.utf8))
        XCTAssertEqual(data.today, "2026-12-07")
        XCTAssertEqual(data.status.className, "9b")
        XCTAssertEqual(classPart(data), "· Klasse 9b")
        XCTAssertTrue(data.status.demo)
        XCTAssertEqual(data.day.lessons.count, 7)
        XCTAssertEqual(data.day.lessons.first?.hour, "1")
        XCTAssertEqual(data.nextExam?.hour, "3")
        XCTAssertEqual(data.day.eva.first?.hour, "6")
        XCTAssertEqual(data.unexcusedAbsences, 2)
        XCTAssertEqual(lede(data.day), "")
        XCTAssertEqual(holidayLine(data.holidays, data.today), "Weihnachtsferien in 16 Tagen")
        XCTAssertEqual(inboxText(data.unreadLetters, data.unreadMessages), "1 ungelesener Elternbrief und 1 neue Nachricht")
    }

    func testDecodesBreakDay() throws {
        let data = try JSONDecoder().decode(OverviewDto.self, from: Data(overviewBreakJSON.utf8))
        let holiday = try XCTUnwrap(data.day.brk)
        XCTAssertEqual(holiday.name, "Weihnachtsferien")
        XCTAssertEqual(holiday.back, "2027-01-07")
        XCTAssertEqual(lede(data.day), "")
        XCTAssertNil(data.status.className)
    }

    func testGapRowsFollowTheFreeLessonRules() {
        let items = lessonItems([
            lesson("07:55", "08:40"), lesson("08:40", "09:25"), lesson("09:45", "10:30"),
            lesson("12:20", "13:05", "eva"), lesson("13:30", "14:15"), lesson("14:30", "15:15", "cancelled")
        ])
        XCTAssertEqual(items.count, 8)
        XCTAssertEqual(items[2], .gap("Pause · 20 Min."))
        XCTAssertEqual(items[3], .lesson(lesson("09:45", "10:30"), 2))
        XCTAssertEqual(items[5], .gap("Freistunde · 180 Min."))
    }

    func testMetaLineInWebOrder() {
        let substitute = LessonDto(start: "08:00", end: "09:30", subject: "Bio", teacher: "Meyer",
                                   room: "N1", course: "BI G1", state: "substitution",
                                   originalSubject: "Chemie", lessonCount: 2)
        XCTAssertEqual(lessonMeta(substitute), [
            MetaItem("08:00–09:30 Uhr", mono: true), MetaItem("statt Chemie", faint: true),
            MetaItem("Meyer"), MetaItem("BI G1", mono: true), MetaItem("N1", mono: true)
        ])
        let room = LessonDto(subject: "Bio", room: "A2", course: "Bio", state: "room-change", originalRoom: "A1")
        XCTAssertEqual(lessonMeta(room), [MetaItem("A2", mono: true, was: "statt A1")])
        XCTAssertEqual(lessonMeta(LessonDto(subject: "Bio", state: "substitution", originalSubject: "Bio")), [])
    }

    func testHourColumn() {
        XCTAssertEqual(lessonHour(LessonDto(state: "exam")), "K")
        XCTAssertEqual(lessonHour(LessonDto(state: "exam", examType: "test")), "T")
        XCTAssertEqual(lessonHour(LessonDto()), "–")
        XCTAssertEqual(lessonHour(LessonDto(hour: "1–2")), "1–2")
    }

    func testNowStateOnlyForTodaysRunningLessons() {
        let item = lesson("08:00", "08:45")
        let day = "2026-12-07"
        XCTAssertEqual(nowState(item, day, day, 495), NowState(progress: 15 / 45, left: 30))
        XCTAssertNil(nowState(item, day, "2026-12-08", 495))
        XCTAssertNil(nowState(item, day, day, 525))
        XCTAssertNil(nowState(lesson("08:00", "08:45", "cancelled"), day, day, 495))
    }

    func testCountdownUsesBerlinSecondsAndResetsAtEnd() throws {
        let day = "2026-12-07"
        func current(_ clock: String, state: String = "regular") throws -> LessonCountdown? {
            let time = try XCTUnwrap(parseTimestamp(day + "T" + clock + "Z"))
            return lessonCountdown(lesson("08:00", "08:45", state), on: day, at: time)
        }
        XCTAssertEqual(try current("07:00:00")?.progress, 0)
        XCTAssertEqual(try current("07:29:59")?.text, "noch 16 Min.")
        XCTAssertEqual(try current("07:30:00")?.text, "noch 15:00")
        XCTAssertEqual(try current("07:44:59")?.text, "noch 0:01")
        XCTAssertNil(try current("07:45:00"))
        XCTAssertNil(try current("07:42:00", state: "eva"))
        XCTAssertNil(try current("07:41:30", state: "leave"))
    }

    func testLedeTexts() {
        XCTAssertEqual(lede(DayDto()), "Für diesen Tag ist kein Unterricht eingetragen.")
        XCTAssertEqual(lede(DayDto(inWindow: false)), "Für diesen Tag liegen noch keine Stundenplandaten vor.")
        let absent = "Du bist beurlaubt und musst nicht in die Schule."
        XCTAssertEqual(lede(DayDto(schoolDay: true, fullLeave: true)), absent)
        let cancelled = [lesson("08:00", "08:45", "cancelled")]
        XCTAssertEqual(lede(DayDto(lessons: cancelled, allCancelled: true)), "Der gesamte Unterricht fällt aus.")
        XCTAssertEqual(lede(DayDto(lessons: cancelled, allCancelled: true, hasEva: true)),
                       "Nur EVA oder Entfall, du musst nicht in die Schule.")
        XCTAssertEqual(lede(DayDto(lessons: [lesson("08:00", "08:45", "leave")], allCancelled: true)), absent)
    }

    func testExamsSection() {
        let day = DayDto(date: "2026-12-07", examsUpcoming: [
            ExamDto(id: "a", date: "2026-12-07"), ExamDto(id: "b", date: "2026-12-08"),
            ExamDto(id: "c", date: "2026-12-09"), ExamDto(id: "d", date: "2026-12-10"),
            ExamDto(id: "e", date: "2026-12-11")
        ])
        XCTAssertEqual(examsToShow(day, nil).upcoming.map(\.id), ["b", "c", "d"])
        let next = ExamDto(id: "x", date: "2027-01-20")
        XCTAssertEqual(examsToShow(DayDto(date: day.date), next).upcoming, [next])
        XCTAssertEqual(examsToShow(DayDto(date: next.date), next).upcoming, [])
        let placeholder = ExamDto(subject: "kein Unterricht", date: "2026-12-10", hour: "5/7", type: "Klausur")
        XCTAssertEqual(examTitle(placeholder), "5/7. Stunde")
        XCTAssertEqual(examSub(placeholder), "Do 10.12., 5/7. Stunde")
        let manual = ExamDto(subject: "Mathe", date: "2026-12-10", start: "10:00", end: "11:30",
                             comment: "Kapitel 3", manual: true)
        XCTAssertEqual(examSub(manual), "Do 10.12., 10:00–11:30 Uhr · Kapitel 3")
        XCTAssertEqual(examAside(manual, day.date), "in 3 Tagen")
    }

    func testHomeworkWithoutEvaTasks() {
        let task = HomeworkDto(id: "1")
        let day = DayDto(eva: [EvaEntryDto(tasks: [task])], homeworkDue: [task, HomeworkDto(id: "2")])
        XCTAssertEqual(homeworkDue(day).map(\.id), ["2"])
        XCTAssertEqual(evaTag("6"), "6. Std")
        XCTAssertEqual(evaTag(""), "EVA")
    }

    func testSmallTexts() {
        XCTAssertEqual(eventSub(EventDto(allDay: true)), "ganztägig")
        XCTAssertEqual(eventSub(EventDto(start: "2026-12-08T10:15:00+01:00", location: "Aula")), "10:15 Uhr · Aula")
        XCTAssertEqual(leaveSpan(LeaveDto(from: "2026-12-08", to: "2026-12-08")), "ganztägig")
        XCTAssertEqual(leaveSpan(LeaveDto(from: "2026-12-08", to: "2026-12-11")), "bis Fr 11.12.")
        XCTAssertEqual(leaveSpan(LeaveDto(hours: "3.–4. Std")), "3.–4. Std")
        XCTAssertNil(inboxText(0, 0))
        XCTAssertEqual(inboxText(0, 2), "2 neue Nachrichten")
        XCTAssertEqual(stepLabel("Vorheriger Schultag", "2026-12-07"), "Vorheriger Schultag, Mo 07.12.")
        XCTAssertEqual(splitLabel("Montag, 7. Dezember").0, "Montag")
        XCTAssertEqual(splitLabel("Montag, 7. Dezember").1, "7. Dezember")
        XCTAssertNil(holidayLine([HolidayDto(name: "Neujahr", start: "2027-01-01", kind: "public")], "2026-12-07"))
    }

    func testBusAndSync() {
        XCTAssertEqual(busTone("ontime"), .green)
        XCTAssertEqual(busTone("missed"), .red)
        XCTAssertEqual(busTone(nil), .blue)
        XCTAssertEqual(busHead("missed"), "Anschluss verpasst")
        XCTAssertEqual(busHead("unknown"), "Bus")
        XCTAssertFalse(busVisible(BusDto()))
        XCTAssertFalse(busVisible(BusDto(enabled: true, state: "none")))
        XCTAssertTrue(busVisible(BusDto(enabled: true, state: "late")))
        let results = [
            (SyncResultDto(ok: true, changes: 1), "1 Änderung gefunden", false),
            (SyncResultDto(ok: true), "Keine Änderungen", false),
            (SyncResultDto(), "Abruf fehlgeschlagen", true),
            (SyncResultDto(error: "Gesperrt"), "Gesperrt", true)
        ]
        for (result, text, error) in results {
            XCTAssertEqual(syncToast(result).text, text)
            XCTAssertEqual(syncToast(result).error, error)
        }
    }

    func testCourseSheetValues() {
        let course = CourseDto(id: "own-1", subject: "Russisch", weekdays: [0, 3], start: "14:00", end: "15:30")
        XCTAssertEqual(courseValues(course)["weekdays"], "0,3")
        XCTAssertEqual(courseValues(course)["subject"], "Russisch")
        XCTAssertEqual(courseValues(nil), [:])
        XCTAssertEqual(parseWeekdays("0,3"), [0, 3])
        XCTAssertEqual(parseWeekdays(""), [])
    }

    func testCancelledCourseRemainsVisibleButDoesNotCountAsChange() throws {
        let value = #"{"course_id":"own-1","state":"cancelled","own_cancelled":true,"start":"08:00","end":"09:00"}"#
        let item = try JSONDecoder().decode(LessonDto.self, from: Data(value.utf8))
        XCTAssertEqual(item.courseId, "own-1")
        XCTAssertTrue(item.ownCancelled)
        XCTAssertTrue(isFree(item))
        XCTAssertEqual(lessonMeta(item).first?.text, "08:00–09:00 Uhr")
        XCTAssertEqual(weekChanges([WeekDayDto(lessons: [item])]), 0)
        XCTAssertEqual(glanceItems(DayDto(changes: [item])).last?.value, "0")
    }
}
