import AppIntents
import SwiftUI
import WidgetKit

@main
struct SchuleWidgets: WidgetBundle {
    var body: some Widget {
        StundenplanWidgets().body
        PlanWidgets().body
        WeitereWidgets().body
        LessonActivityWidget()
        if #available(iOS 18.0, *) {
            SchuleControls().body
        }
    }
}

private struct StundenplanWidgets: WidgetBundle {
    var body: some Widget {
        StundenplanWidget()
        StundenplanBreitWidget()
        BeginnSchlussWidget()
    }
}

private struct PlanWidgets: WidgetBundle {
    var body: some Widget {
        TagesplanWidget()
        HausaufgabenWidget()
        KlausurWidget()
        BusWidget()
        AenderungenWidget()
    }
}

private struct WeitereWidgets: WidgetBundle {
    var body: some Widget {
        MoodleFristenWidget()
        WocheWidget()
        FerienWidget()
        PostWidget()
        SchulblickWidget()
    }
}

@available(iOS 18.0, *)
private struct SchuleControls: WidgetBundle {
    var body: some Widget {
        LessonControl()
        HeuteControl()
    }
}

struct StundenplanWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.schedule.rawValue, provider: OverviewProvider(kind: .schedule)) { entry in
            WidgetSurface(entry: entry, kind: .schedule) { StundenplanView(entry: entry) }
        }
        .configurationDisplayName("Stundenplan")
        .supportedFamilies([.systemSmall, .accessoryRectangular, .accessoryInline])
    }
}

struct StundenplanBreitWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.wide.rawValue, provider: OverviewProvider(kind: .wide)) { entry in
            WidgetSurface(entry: entry, kind: .wide) { StundenplanBreitView(entry: entry) }
        }
        .configurationDisplayName("Stundenplan breit")
        .supportedFamilies([.systemMedium])
    }
}

struct BeginnSchlussWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.hours.rawValue, provider: OverviewProvider(kind: .hours)) { entry in
            WidgetSurface(entry: entry, kind: .hours) { BeginnSchlussView(entry: entry) }
        }
        .configurationDisplayName("Beginn & Schluss")
        .supportedFamilies([.accessoryInline, .accessoryRectangular, .systemSmall])
    }
}

struct TagesplanWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: SchoolWidgetKind.day.rawValue, intent: TagesplanIntent.self, provider: TagesplanProvider()) { entry in
            WidgetSurface(entry: entry, kind: .day) { TagesplanView(entry: entry) }
        }
        .configurationDisplayName("Tagesplan")
        .supportedFamilies([.systemLarge, .systemExtraLarge])
    }
}

struct HausaufgabenWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: SchoolWidgetKind.homework.rawValue, intent: HausaufgabenIntent.self, provider: HausaufgabenProvider()) { entry in
            WidgetSurface(entry: entry, kind: .homework) { HausaufgabenView(entry: entry) }
        }
        .configurationDisplayName("Hausaufgaben")
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

struct KlausurWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.exam.rawValue, provider: OverviewProvider(kind: .exam)) { entry in
            WidgetSurface(entry: entry, kind: .exam) { KlausurView(entry: entry) }
        }
        .configurationDisplayName("Nächste Klausur")
        .supportedFamilies([.systemSmall, .accessoryCircular, .accessoryRectangular])
    }
}

struct BusWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.bus.rawValue, provider: OverviewProvider(kind: .bus)) { entry in
            WidgetSurface(entry: entry, kind: .bus) { BusView(entry: entry) }
        }
        .configurationDisplayName("Bus")
        .supportedFamilies([.systemSmall, .accessoryRectangular, .accessoryInline])
    }
}

struct AenderungenWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.changes.rawValue, provider: OverviewProvider(kind: .changes)) { entry in
            WidgetSurface(entry: entry, kind: .changes) { AenderungenView(entry: entry) }
        }
        .configurationDisplayName("Änderungen")
        .supportedFamilies([.systemMedium])
    }
}

struct MoodleFristenWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.moodle.rawValue, provider: OverviewProvider(kind: .moodle)) { entry in
            WidgetSurface(entry: entry, kind: .moodle) { MoodleFristenView(entry: entry) }
        }
        .configurationDisplayName("Moodle-Fristen")
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

struct WocheWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.week.rawValue, provider: OverviewProvider(kind: .week)) { entry in
            WidgetSurface(entry: entry, kind: .week) { WocheWidgetView(entry: entry) }
        }
        .configurationDisplayName("Woche")
        .supportedFamilies([.systemLarge, .systemExtraLarge])
    }
}

struct FerienWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.holiday.rawValue, provider: OverviewProvider(kind: .holiday)) { entry in
            WidgetSurface(entry: entry, kind: .holiday) { FerienView(entry: entry) }
        }
        .configurationDisplayName("Ferien-Countdown")
        .supportedFamilies([.systemSmall, .accessoryCircular])
    }
}

struct PostWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.post.rawValue, provider: OverviewProvider(kind: .post)) { entry in
            WidgetSurface(entry: entry, kind: .post) { PostWidgetView(entry: entry) }
        }
        .configurationDisplayName("Post")
        .supportedFamilies([.systemSmall])
    }
}

struct SchulblickWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: SchoolWidgetKind.glance.rawValue, provider: OverviewProvider(kind: .glance)) { entry in
            WidgetSurface(entry: entry, kind: .glance) { SchulblickView(entry: entry) }
        }
        .configurationDisplayName("Schulblick (Kombi)")
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}
