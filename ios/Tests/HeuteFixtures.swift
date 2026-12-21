// Original Android demo fixtures.
let overviewJSON = #"""
{
  "today": "2026-12-07",
  "now": "23:55",
  "day": {
    "date": "2026-12-08",
    "label": "Dienstag, 8. Dezember",
    "school_day": true,
    "break": null,
    "lessons": [
      {
        "id": "2026-12-08#1#Englisch",
        "date": "2026-12-08",
        "hour": "1",
        "start": "07:55",
        "end": "08:40",
        "subject": "Englisch",
        "abbr": "E",
        "course": "E G1",
        "teacher": "Yilmaz",
        "room": "A115",
        "state": "regular",
        "original_subject": "",
        "original_teacher": "",
        "original_room": "",
        "comment": ""
      },
      {
        "id": "2026-12-08#2#Physik",
        "date": "2026-12-08",
        "hour": "2",
        "start": "08:40",
        "end": "09:25",
        "subject": "Physik",
        "abbr": "PH",
        "course": "PH G1",
        "teacher": "Lindner",
        "room": "N12",
        "state": "regular",
        "original_subject": "",
        "original_teacher": "",
        "original_room": "",
        "comment": ""
      },
      {
        "id": "2026-12-08#3#Physik",
        "date": "2026-12-08",
        "hour": "3",
        "start": "09:45",
        "end": "10:30",
        "subject": "Physik",
        "abbr": "PH",
        "course": "PH G1",
        "teacher": "Lindner",
        "room": "N12",
        "state": "regular",
        "original_subject": "",
        "original_teacher": "",
        "original_room": "",
        "comment": ""
      },
      {
        "id": "2026-12-08#4#Deutsch",
        "date": "2026-12-08",
        "hour": "4",
        "start": "10:30",
        "end": "11:15",
        "subject": "Deutsch",
        "abbr": "D",
        "course": "D G1",
        "teacher": "Hoffmann",
        "room": "A112",
        "state": "regular",
        "original_subject": "",
        "original_teacher": "",
        "original_room": "",
        "comment": ""
      },
      {
        "id": "2026-12-08#5#Sport",
        "date": "2026-12-08",
        "hour": "5",
        "start": "11:35",
        "end": "12:20",
        "subject": "Sport",
        "abbr": "SP",
        "course": "SP G1",
        "teacher": "Neumann",
        "room": "Turnhalle 2",
        "state": "regular",
        "original_subject": "",
        "original_teacher": "",
        "original_room": "",
        "comment": ""
      },
      {
        "id": "2026-12-08#6#Sport",
        "date": "2026-12-08",
        "hour": "6",
        "start": "12:20",
        "end": "13:05",
        "subject": "Sport",
        "abbr": "SP",
        "course": "SP G1",
        "teacher": "Neumann",
        "room": "",
        "state": "eva",
        "original_subject": "Sport",
        "original_teacher": "Neumann",
        "original_room": "Turnhalle 2",
        "comment": ""
      },
      {
        "id": "2026-12-08#7#Informatik",
        "date": "2026-12-08",
        "hour": "7",
        "start": "13:30",
        "end": "14:15",
        "subject": "Informatik",
        "abbr": "IF",
        "course": "IF G1",
        "teacher": "Krüger",
        "room": "C014",
        "state": "regular",
        "original_subject": "",
        "original_teacher": "",
        "original_room": "",
        "comment": ""
      }
    ],
    "start": "07:55",
    "end": "14:15",
    "planned_start": "07:55",
    "planned_end": "14:15",
    "late_start": false,
    "early_end": false,
    "all_cancelled": false,
    "has_eva": true,
    "eva": [
      {
        "subject": "Sport",
        "hour": "6",
        "tasks": []
      }
    ],
    "leaves": [],
    "full_leave": false,
    "changes": [
      {
        "id": "2026-12-08#6#Sport",
        "date": "2026-12-08",
        "hour": "6",
        "start": "12:20",
        "end": "13:05",
        "subject": "Sport",
        "abbr": "SP",
        "course": "SP G1",
        "teacher": "Neumann",
        "room": "",
        "state": "eva",
        "original_subject": "Sport",
        "original_teacher": "Neumann",
        "original_room": "Turnhalle 2",
        "comment": ""
      }
    ],
    "homework_due": [
      {
        "id": "hw-15eb0c01bee5",
        "subject": "Informatik",
        "text": "Python-Programm zur Notenberechnung erweitern",
        "assigned": "2026-12-04",
        "due": "2026-12-08",
        "due_estimated": false,
        "eva": false,
        "teacher": "Krüger",
        "done": false
      }
    ],
    "exams_today": [],
    "exams_upcoming": [
      {
        "id": "1001",
        "subject": "Mathematik",
        "date": "2026-12-10",
        "start": "09:45",
        "end": "10:30",
        "hour": "3",
        "type": "Klassenarbeit",
        "comment": ""
      },
      {
        "id": "1002",
        "subject": "Englisch",
        "date": "2026-12-16",
        "start": "09:45",
        "end": "10:30",
        "hour": "3",
        "type": "Test",
        "comment": ""
      }
    ],
    "events": [],
    "in_window": true
  },
  "next_school_day": "2026-12-08",
  "prev_school_day": "2026-12-07",
  "following_school_day": "2026-12-09",
  "next_exam": {
    "id": "1001",
    "subject": "Mathematik",
    "date": "2026-12-10",
    "start": "09:45",
    "end": "10:30",
    "hour": "3",
    "type": "Klassenarbeit",
    "comment": ""
  },
  "open_homework": 3,
  "has_courses": false,
  "unexcused_absences": 2,
  "unread_letters": 1,
  "unread_messages": 1,
  "unseen_events": 0,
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
  ],
  "status": {
    "last_success": "2026-12-07T23:36:45+01:00",
    "last_attempt": "2026-12-07T23:36:45+01:00",
    "last_error": null,
    "module_errors": {},
    "disabled_modules": [],
    "account": {
      "name": "Demo Schüler",
      "class": "9b",
      "demo": true
    },
    "running": false,
    "demo": true,
    "devices": 0,
    "next_briefing": {
      "date": "2026-12-08",
      "time": "07:00",
      "first_hour": "1",
      "mode": "auto"
    }
  }
}
"""#

let overviewBreakJSON = #"""
{
  "today": "2026-12-08",
  "now": "00:05",
  "day": {
    "date": "2026-12-23",
    "label": "Mittwoch, 23. Dezember",
    "school_day": false,
    "break": {
      "name": "Weihnachtsferien",
      "until": "2027-01-06",
      "back": "2027-01-07",
      "kind": "school"
    },
    "lessons": [
      {
        "id": "exam:1003",
        "date": "2026-12-23",
        "hour": "",
        "start": "11:35",
        "end": "12:20",
        "subject": "Deutsch",
        "abbr": "",
        "course": "",
        "teacher": "",
        "room": "",
        "state": "exam",
        "exam_type": "Klassenarbeit",
        "original_subject": "",
        "original_teacher": "",
        "original_room": "",
        "comment": ""
      }
    ],
    "start": "11:35",
    "end": "12:20",
    "planned_start": "11:35",
    "planned_end": "12:20",
    "late_start": false,
    "early_end": false,
    "all_cancelled": false,
    "has_eva": false,
    "eva": [],
    "leaves": [],
    "full_leave": false,
    "changes": [],
    "homework_due": [],
    "exams_today": [
      {
        "id": "1003",
        "subject": "Deutsch",
        "date": "2026-12-23",
        "start": "11:35",
        "end": "12:20",
        "hour": "5",
        "type": "Klassenarbeit",
        "comment": ""
      }
    ],
    "exams_upcoming": [
      {
        "id": "1003",
        "subject": "Deutsch",
        "date": "2026-12-23",
        "start": "11:35",
        "end": "12:20",
        "hour": "5",
        "type": "Klassenarbeit",
        "comment": ""
      },
      {
        "id": "1004",
        "subject": "Biologie",
        "date": "2026-12-31",
        "start": "10:30",
        "end": "11:15",
        "hour": "4",
        "type": "Test",
        "comment": ""
      }
    ],
    "events": [],
    "in_window": true
  },
  "next_school_day": "2026-12-09",
  "prev_school_day": "2026-12-22",
  "following_school_day": "2027-01-07",
  "next_exam": {
    "id": "1001",
    "subject": "Mathematik",
    "date": "2026-12-10",
    "start": "09:45",
    "end": "10:30",
    "hour": "3",
    "type": "Klassenarbeit",
    "comment": ""
  },
  "open_homework": 2,
  "has_courses": false,
  "unexcused_absences": 2,
  "unread_letters": 1,
  "unread_messages": 1,
  "unseen_events": 0,
  "holidays": [
    {
      "name": "Weihnachtsferien",
      "start": "2026-12-23",
      "end": "2027-01-06",
      "kind": "school"
    }
  ]
}
"""#

