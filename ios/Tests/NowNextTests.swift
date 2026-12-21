import XCTest
@testable import Schule

final class NowNextTests: XCTestCase {
    let today = "2026-12-08"
    private var day: DayDto { WidgetFixtures.school }

    private func at(_ text: String) -> Int { minutesOf(text)! }

    func testEveningBeforeShowsTheFirstLessonOfTomorrow() {
        let view = nowNext(day, "2026-12-07", at("23:55"))
        XCTAssertEqual(view.eyebrow, "Morgen · Beginn 07:55")
        XCTAssertEqual(view.title, "Englisch")
        XCTAssertEqual(view.detail, "A115")
        XCTAssertEqual(view.next, "Danach: Physik · N12 · 08:40")
        XCTAssertEqual(view.changes, 1)
        XCTAssertFalse(view.now)
        XCTAssertFalse(view.live)
        XCTAssertNil(view.countdownTo)
    }

    func testEarlyMorningSaysHeuteAndSoonSaysGleich() {
        let early = nowNext(day, today, at("06:00"))
        XCTAssertEqual(early.eyebrow, "Heute · Beginn 07:55")
        XCTAssertFalse(early.live)
        XCTAssertEqual(early.countdownTo, at("07:55"))
        let soon = nowNext(day, today, at("07:30"))
        XCTAssertEqual(soon.eyebrow, "Gleich · 07:55")
        XCTAssertFalse(soon.live)
        XCTAssertTrue(nowNext(day, today, at("07:40")).live)
    }

    func testDuringALesson() {
        let view = nowNext(day, today, at("08:00"))
        XCTAssertEqual(view.eyebrow, "Jetzt · bis 08:40")
        XCTAssertEqual(view.title, "Englisch")
        XCTAssertEqual(view.next, "Danach: Physik · N12 · 08:40")
        XCTAssertTrue(view.now)
        XCTAssertTrue(view.live)
        XCTAssertEqual(view.countdownTo, at("08:40"))
    }

    func testNextLessonStartsAtTheEndOfTheCurrentOne() {
        let view = nowNext(day, today, at("08:40"))
        XCTAssertEqual(view.title, "Physik")
        XCTAssertEqual(view.eyebrow, "Jetzt · bis 09:25")
    }

    func testShortBreakAndFreePeriod() {
        let pause = nowNext(day, today, at("09:30"))
        XCTAssertEqual(pause.eyebrow, "Pause · bis 09:45")
        XCTAssertEqual(pause.title, "Physik")
        XCTAssertFalse(pause.now)
        XCTAssertTrue(pause.live)
        let free = nowNext(day, today, at("12:30"))
        XCTAssertEqual(free.eyebrow, "Freistunde · bis 13:30")
        XCTAssertEqual(free.title, "Informatik")
        XCTAssertTrue(free.live)
    }

    func testNextLineSkipsEva() {
        let view = nowNext(day, today, at("11:40"))
        XCTAssertEqual(view.title, "Sport")
        XCTAssertEqual(view.next, "Danach: Informatik · C014 · 13:30")
    }

    func testAfterTheLastLesson() {
        let view = nowNext(day, today, at("14:20"))
        XCTAssertEqual(view.eyebrow, "Heute · Schluss 14:15")
        XCTAssertEqual(view.title, "Unterricht vorbei")
        XCTAssertFalse(view.live)
        XCTAssertTrue(dayIsOver(day, today, at("14:15")))
        XCTAssertFalse(dayIsOver(day, today, at("14:14")))
        XCTAssertFalse(dayIsOver(day, "2026-12-07", at("23:00")))
    }

    func testOldDataAndNoData() {
        XCTAssertEqual(nowNext(day, "2026-12-09", at("08:00")).title, "Nicht aktuell")
        XCTAssertEqual(nowNext(nil, today, at("08:00")).title, "Keine Daten")
    }

    func testExamInTheHolidaysIsShownWithItsDate() {
        let view = nowNext(WidgetFixtures.holiday, today, at("12:00"))
        XCTAssertEqual(view.eyebrow, "Mi 23.12. · Beginn 11:35")
        XCTAssertEqual(view.title, "Deutsch")
        XCTAssertEqual(view.detail, "Klausur")
        XCTAssertTrue(view.alert)
    }

    func testHolidaysWithoutLessons() {
        var holiday = WidgetFixtures.holiday
        holiday.lessons = []
        let view = nowNext(holiday, today, at("12:00"))
        XCTAssertEqual(view.title, "Weihnachtsferien")
        XCTAssertEqual(view.detail, "Wieder ab Do 07.01.")
    }

    func testFullLeave() {
        let lesson = LessonDto(hour: "1", start: "07:55", end: "08:40", subject: "Mathe", state: "leave")
        let leave = DayDto(date: today, schoolDay: true, lessons: [lesson], fullLeave: true)
        let view = nowNext(leave, today, at("08:00"))
        XCTAssertEqual(view.title, "Kein Unterricht")
        XCTAssertEqual(view.detail, "Du bist beurlaubt und musst nicht in die Schule.")
        XCTAssertFalse(view.live)
    }

    func testDetailTexts() {
        XCTAssertEqual(lessonDetail(LessonDto(room: "A112", state: "room-change", originalRoom: "A115")), "A112 statt A115")
        XCTAssertEqual(lessonDetail(LessonDto(subject: "Bio", room: "R1", state: "substitution",
                                              originalSubject: "Mathe")), "R1 · statt Mathe")
        XCTAssertEqual(lessonDetail(LessonDto(subject: "Bio", room: "R1", state: "substitution",
                                              originalSubject: "Bio")), "R1 · Vertretung")
        XCTAssertEqual(lessonDetail(LessonDto(room: "Turnhalle", state: "external")), "Turnhalle · Extern")
        XCTAssertEqual(lessonDetail(LessonDto()), "")
    }

    func testWideWidgetFields() {
        let evening = nowNext(day, "2026-12-07", at("23:55"))
        XCTAssertEqual(evening.after, Slot(eyebrow: "Danach · 08:40", title: "Physik", detail: "N12", alert: false))
        XCTAssertEqual(evening.end, "14:15")
        XCTAssertEqual(evening.left, 6)
        let pause = nowNext(day, today, at("09:30"))
        XCTAssertEqual(pause.after, Slot(eyebrow: "Danach · 10:30", title: "Deutsch", detail: "A112", alert: false))
        XCTAssertEqual(pause.left, 4)
        let during = nowNext(day, today, at("13:40"))
        XCTAssertNil(during.after)
        XCTAssertEqual(during.left, 1)
        let over = nowNext(day, today, at("14:20"))
        XCTAssertNil(over.after)
        XCTAssertEqual(over.end, "14:15")
        XCTAssertEqual(over.left, 0)
        XCTAssertNil(nowNext(nil, today, at("08:00")).end)
    }

    func testShortSubjects() {
        XCTAssertEqual(shortSubject("Katholische Religionslehre"), "Religion")
        XCTAssertEqual(shortSubject("Evangelische Religionslehre"), "Religion")
        XCTAssertEqual(shortSubject("Praktische Philosophie"), "Philosophie")
        XCTAssertEqual(shortSubject("Sozialwissenschaften"), "Sowi")
        XCTAssertEqual(shortSubject("Mathematik"), "Mathematik")
        XCTAssertEqual(shortSubject("Deutsch"), "Deutsch")
    }

    func testCompactEyebrows() {
        XCTAssertEqual(compactEyebrow("Pause · bis 11:35"), "Pause bis 11:35")
        XCTAssertEqual(compactEyebrow("Jetzt · bis 11:15"), "Jetzt bis 11:15")
        XCTAssertEqual(compactEyebrow("Freistunde · bis 12:20"), "Frei bis 12:20")
        XCTAssertEqual(compactEyebrow("Morgen · Beginn 07:55"), "Morgen ab 07:55")
        XCTAssertEqual(compactEyebrow("Gleich · 07:55"), "Gleich 07:55")
        XCTAssertEqual(compactEyebrow("Danach · 11:35"), "Danach 11:35")
    }

    func testBoundaries() {
        XCTAssertEqual(nextBoundary(day, today, at("06:00")), at("06:55"))
        XCTAssertEqual(nextBoundary(day, today, at("06:55")), at("07:40"))
        XCTAssertEqual(nextBoundary(day, today, at("07:40")), at("07:55"))
        XCTAssertEqual(nextBoundary(day, today, at("08:00")), at("08:25"))
        XCTAssertEqual(nextBoundary(day, today, at("14:15")), MIDNIGHT)
        XCTAssertEqual(nextBoundary(day, "2026-12-07", at("10:00")), MIDNIGHT)
        XCTAssertEqual(nextBoundary(nil, today, at("10:00")), MIDNIGHT)
    }

    func testTimelineAndReload() throws {
        let start = try XCTUnwrap(WidgetClock.date(today, at("06:00")))
        let timeline = WidgetClock.timeline(day, from: start)
        let minutes = timeline.map(WidgetClock.minutes)
        for text in ["06:55", "07:40", "07:55", "08:40", "09:25", "14:15"] {
            XCTAssertTrue(minutes.contains(at(text)))
        }
        XCTAssertEqual(timeline, Array(Set(timeline)).sorted())
        for (first, second) in zip(timeline, timeline.dropFirst()) {
            XCTAssertLessThanOrEqual(second.timeIntervalSince(first), 3600)
        }
        let nearEnd = try XCTUnwrap(WidgetClock.date(today, at("14:10")))
        XCTAssertEqual(WidgetClock.reload(day, from: nearEnd), WidgetClock.date(today, at("14:15")))
        let late = try XCTUnwrap(WidgetClock.date(today, at("23:50")))
        XCTAssertEqual(WidgetClock.reload(day, from: late), parseDate("2026-12-09"))
        XCTAssertEqual(WidgetClock.reload(day, from: start), start.addingTimeInterval(1800))
    }

    func testBerlinClockHandlesDaylightSavingTransitions() throws {
        for date in ["2027-03-28", "2027-10-31"] {
            let time = try XCTUnwrap(WidgetClock.date(date, at("07:55")))
            XCTAssertEqual(WidgetClock.timestamp(time), "Stand 07:55")
            XCTAssertEqual(WidgetClock.date(date, MIDNIGHT), parseDate(addDays(date, 1)))
        }
    }
}

// Extracted day fields from the two Android Heute fixtures.
private enum WidgetFixtures {
    static let school = try! JSONDecoder().decode(DayDto.self, from: Data(#"""
    {
      "date": "2026-12-08",
      "school_day": true,
      "break": null,
      "lessons": [
        {
          "hour": "1",
          "start": "07:55",
          "end": "08:40",
          "subject": "Englisch",
          "room": "A115",
          "state": "regular"
        },
        {
          "hour": "2",
          "start": "08:40",
          "end": "09:25",
          "subject": "Physik",
          "room": "N12",
          "state": "regular"
        },
        {
          "hour": "3",
          "start": "09:45",
          "end": "10:30",
          "subject": "Physik",
          "room": "N12",
          "state": "regular"
        },
        {
          "hour": "4",
          "start": "10:30",
          "end": "11:15",
          "subject": "Deutsch",
          "room": "A112",
          "state": "regular"
        },
        {
          "hour": "5",
          "start": "11:35",
          "end": "12:20",
          "subject": "Sport",
          "room": "Turnhalle 2",
          "state": "regular"
        },
        {
          "hour": "6",
          "start": "12:20",
          "end": "13:05",
          "subject": "Sport",
          "room": "",
          "state": "eva"
        },
        {
          "hour": "7",
          "start": "13:30",
          "end": "14:15",
          "subject": "Informatik",
          "room": "C014",
          "state": "regular"
        }
      ],
      "has_eva": true,
      "changes": [
        {
          "hour": "6",
          "start": "12:20",
          "end": "13:05",
          "subject": "Sport",
          "room": "",
          "state": "eva"
        }
      ]
    }
    """#.utf8))
    static let holiday = try! JSONDecoder().decode(DayDto.self, from: Data(#"""
    {
      "date": "2026-12-23",
      "school_day": false,
      "break": {
        "name": "Weihnachtsferien",
        "until": "2027-01-06",
        "back": "2027-01-07",
        "kind": "school"
      },
      "lessons": [
        {
          "hour": "",
          "start": "11:35",
          "end": "12:20",
          "subject": "Deutsch",
          "room": "",
          "state": "exam"
        }
      ],
      "has_eva": false,
      "changes": []
    }
    """#.utf8))
}
