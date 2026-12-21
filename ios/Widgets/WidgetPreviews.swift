#if DEBUG
import SwiftUI
import WidgetKit

// Selected fields from api/beispiele. The dates keep the sample lessons reproducible.
private enum WidgetPreview {
    private static func decode<T: Decodable>(_ text: String) -> T {
        try! JSONDecoder().decode(T.self, from: Data(text.utf8))
    }

    static let overview: OverviewDto = decode(#"""
    {
      "today": "2026-12-21",
      "day": {
        "date": "2026-12-22",
        "label": "Dienstag, 22. Dezember",
        "school_day": true,
        "lessons": [
          {
            "hour": "1",
            "start": "07:55",
            "end": "08:40",
            "subject": "Englisch",
            "teacher": "Yilmaz",
            "room": "A115",
            "state": "regular"
          },
          {
            "hour": "2",
            "start": "08:40",
            "end": "09:25",
            "subject": "Physik",
            "teacher": "Lindner",
            "room": "N12",
            "state": "regular"
          },
          {
            "hour": "3",
            "start": "09:45",
            "end": "10:30",
            "subject": "Physik",
            "teacher": "Lindner",
            "room": "N12",
            "state": "regular"
          },
          {
            "hour": "4",
            "start": "10:30",
            "end": "11:15",
            "subject": "Deutsch",
            "teacher": "Hoffmann",
            "room": "A112",
            "state": "regular"
          },
          {
            "hour": "5–6",
            "start": "11:35",
            "end": "13:05",
            "subject": "Sport",
            "teacher": "Neumann",
            "room": "Turnhalle 2",
            "state": "regular",
            "lesson_count": 2
          },
          {
            "hour": "7",
            "start": "13:30",
            "end": "14:15",
            "subject": "Informatik",
            "teacher": "Krüger",
            "room": "B112",
            "state": "room-change",
            "original_room": "C014"
          }
        ],
        "start": "07:55",
        "end": "14:15",
        "changes": [
          {
            "hour": "7",
            "start": "13:30",
            "end": "14:15",
            "subject": "Informatik",
            "teacher": "Krüger",
            "room": "B112",
            "state": "room-change",
            "original_room": "C014"
          }
        ]
      },
      "following_school_day": "2027-01-07",
      "next_exam": {
        "id": "1001",
        "subject": "Mathematik",
        "date": "2026-12-24",
        "start": "09:45",
        "end": "10:30",
        "hour": "3",
        "type": "Klassenarbeit",
        "comment": ""
      },
      "open_homework": 3,
      "unread_letters": 1,
      "unread_messages": 1,
      "holidays": [
        {
          "name": "Weihnachtsferien",
          "start": "2026-12-23",
          "end": "2027-01-06",
          "kind": "school"
        },
        {
          "name": "1. Weihnachtsfeiertag",
          "start": "2026-12-25",
          "end": "2026-12-25",
          "kind": "public"
        },
        {
          "name": "Neujahr",
          "start": "2027-01-01",
          "end": "2027-01-01",
          "kind": "public"
        }
      ]
    }
    """#)

    static let week: WeekDto = decode(#"""
    {
      "monday": "2026-12-21",
      "days": [
        {
          "date": "2026-12-21",
          "short": "Mo 21.12.",
          "lessons": [
            {
              "hour": "1–2",
              "start": "07:55",
              "end": "09:25",
              "subject": "Mathematik",
              "teacher": "Kowalski",
              "room": "A204",
              "state": "regular",
              "lesson_count": 2
            },
            {
              "hour": "3",
              "start": "09:45",
              "end": "10:30",
              "subject": "Deutsch",
              "teacher": "Hoffmann",
              "room": "A112",
              "state": "regular"
            },
            {
              "hour": "4",
              "start": "10:30",
              "end": "11:15",
              "subject": "Englisch",
              "teacher": "Yilmaz",
              "room": "A115",
              "state": "regular"
            },
            {
              "hour": "5",
              "start": "11:35",
              "end": "12:20",
              "subject": "Biologie",
              "teacher": "Schäfer",
              "room": "N03",
              "state": "regular"
            },
            {
              "hour": "6",
              "start": "12:20",
              "end": "13:05",
              "subject": "Geschichte",
              "teacher": "Becker",
              "room": "A208",
              "state": "cancelled",
              "original_room": "A208"
            }
          ]
        },
        {
          "date": "2026-12-22",
          "short": "Di 22.12.",
          "lessons": [
            {
              "hour": "1",
              "start": "07:55",
              "end": "08:40",
              "subject": "Englisch",
              "teacher": "Yilmaz",
              "room": "A115",
              "state": "regular"
            },
            {
              "hour": "2",
              "start": "08:40",
              "end": "09:25",
              "subject": "Physik",
              "teacher": "Lindner",
              "room": "N12",
              "state": "regular"
            },
            {
              "hour": "3",
              "start": "09:45",
              "end": "10:30",
              "subject": "Physik",
              "teacher": "Lindner",
              "room": "N12",
              "state": "regular"
            },
            {
              "hour": "4",
              "start": "10:30",
              "end": "11:15",
              "subject": "Deutsch",
              "teacher": "Hoffmann",
              "room": "A112",
              "state": "regular"
            },
            {
              "hour": "5–6",
              "start": "11:35",
              "end": "13:05",
              "subject": "Sport",
              "teacher": "Neumann",
              "room": "Turnhalle 2",
              "state": "regular",
              "lesson_count": 2
            },
            {
              "hour": "7",
              "start": "13:30",
              "end": "14:15",
              "subject": "Informatik",
              "teacher": "Krüger",
              "room": "B112",
              "state": "room-change",
              "original_room": "C014"
            }
          ]
        },
        {
          "date": "2026-12-23",
          "short": "Mi 23.12.",
          "holiday": "Weihnachtsferien"
        },
        {
          "date": "2026-12-24",
          "short": "Do 24.12.",
          "holiday": "Weihnachtsferien",
          "exams": [
            {
              "id": "1001",
              "subject": "Mathematik",
              "date": "2026-12-24",
              "start": "09:45",
              "end": "10:30",
              "hour": "3",
              "type": "Klassenarbeit",
              "comment": "",
              "span": "3"
            }
          ]
        },
        {
          "date": "2026-12-25",
          "short": "Fr 25.12.",
          "holiday": "Weihnachtsferien"
        }
      ]
    }
    """#)

    static let homework: HomeworkPage = decode(#"""
    {
      "items": [
        {
          "id": "hw-a8269a5d36e3",
          "subject": "Deutsch",
          "text": "Lesen bis S. 120",
          "due": "2026-12-15",
          "due_estimated": false,
          "eva": false,
          "done": false
        },
        {
          "id": "hw-2ed53bef19d2",
          "subject": "Englisch",
          "text": "Write a short e-mail to a friend (120 words)",
          "due": "2026-12-15",
          "due_estimated": false,
          "eva": false,
          "done": false
        },
        {
          "id": "hw-adbcc535a329",
          "subject": "Englisch",
          "text": "Vocabulary Unit 3 lernen",
          "due": "2026-12-17",
          "due_estimated": false,
          "eva": false,
          "done": false
        },
        {
          "id": "hw-e68ccafce14f",
          "subject": "Französisch",
          "text": "Vokabeln Leçon 4",
          "due": "2026-12-17",
          "due_estimated": false,
          "eva": false,
          "done": false
        },
        {
          "id": "hw-4a94a629ec22",
          "subject": "Erdkunde",
          "text": "Klimadiagramm Kairo auswerten",
          "due": "2026-12-18",
          "due_estimated": false,
          "eva": false,
          "done": false
        },
        {
          "id": "hw-fbacd0adc777",
          "subject": "Mathematik",
          "text": "Arbeitsblatt Lineare Funktionen fertig machen",
          "due": "2026-12-18",
          "due_estimated": false,
          "eva": false,
          "done": false
        },
        {
          "id": "hw-9fcebb977fd2",
          "subject": "Deutsch",
          "text": "Gedicht analysieren (Strophe 1–3)",
          "due": "2026-12-21",
          "due_estimated": false,
          "eva": false,
          "done": false
        },
        {
          "id": "hw-f5294b6f16c2",
          "subject": "Mathematik",
          "text": "Übungsaufgaben zur Klassenarbeit, S. 92",
          "due": "2026-12-21",
          "due_estimated": false,
          "eva": false,
          "done": false
        },
        {
          "id": "hw-0a420fa80745",
          "subject": "Informatik",
          "text": "Python-Programm zur Notenberechnung erweitern",
          "due": "2026-12-22",
          "due_estimated": false,
          "eva": false,
          "done": false
        }
      ]
    }
    """#)

    static let moodle: MoodleOverview = decode(#"""
    {
      "deadlines": [
        {
          "id": "501",
          "name": "Abgabe Referat",
          "course_id": 7,
          "course": "Mathematik Q1",
          "module": "assign",
          "due": "2026-12-21T23:13+01:00",
          "date": "2026-12-21",
          "time": "23:13",
          "overdue": false,
          "action": "Abgabe hinzufügen",
          "url": "https://moodle.example.org/mod/assign/view.php?id=99",
          "cmid": 99
        }
      ],
      "status": {
        "connected": true
      }
    }
    """#)

    static let bus: BusDto = decode(#"""
    {
      "enabled": false
    }
    """#)

    static let inbox: Inbox = decode(#"""
    {
      "threads": [
        {
          "subscription_id": "501",
          "subject": "Material für Kunst",
          "sender": "Vogt, Kunst",
          "last_at": "2026-12-21T07:12:00",
          "unread": 1
        },
        {
          "subscription_id": "502",
          "subject": "AG Robotik",
          "sender": "Krüger",
          "last_at": "2026-12-18T15:40:00",
          "unread": 0
        }
      ]
    }
    """#)

    private static var payload: WidgetPayload {
        WidgetPayload(overview: overview, following: DayDto(date: "2027-01-07"), homework: homework,
                      bus: bus, moodle: moodle, week: week, inbox: inbox, owner: true,
                      savedAt: parseTimestamp("2026-12-22T08:12:00"))
    }

    static var school: SchoolEntry {
        SchoolEntry(date: parseTimestamp("2026-12-22T08:18:00")!, data: payload)
    }

    static var holiday: SchoolEntry {
        var data = payload
        let date = parseTimestamp("2026-12-23T09:00:00")!
        let rest = BreakDto(name: "Weihnachtsferien", until: "2027-01-06", back: "2027-01-07", kind: "school")
        data.overview?.day = DayDto(date: "2026-12-23", brk: rest)
        data.savedAt = date
        data.bus = BusDto(enabled: true, state: "none", text: "Kein Unterricht, kein Bus nötig.")
        data.homework?.items = []
        data.moodle?.deadlines = []
        data.owner = false
        return SchoolEntry(date: date, data: data)
    }

    static var empty: SchoolEntry {
        SchoolEntry(date: parseTimestamp("2026-12-24T08:00:00")!)
    }

    static var error: SchoolEntry {
        var data = payload
        data.stale = true
        data.bus = BusDto(enabled: true, state: "error", text: "Auskunft nicht erreichbar")
        data.moodle?.status.connected = false
        return SchoolEntry(date: parseTimestamp("2026-12-24T09:00:00")!, data: data)
    }
}

#Preview(as: .accessoryRectangular) {
    StundenplanWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemMedium) {
    StundenplanBreitWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemLarge) {
    TagesplanWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemMedium) {
    HausaufgabenWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .accessoryCircular) {
    KlausurWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemSmall) {
    BusWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemMedium) {
    AenderungenWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemLarge) {
    MoodleFristenWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemExtraLarge) {
    WocheWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .accessoryInline) {
    BeginnSchlussWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemSmall) {
    FerienWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemSmall) {
    PostWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#Preview(as: .systemLarge) {
    SchulblickWidget()
} timeline: {
    WidgetPreview.school
    WidgetPreview.holiday
    WidgetPreview.empty
    WidgetPreview.error
}

#endif
