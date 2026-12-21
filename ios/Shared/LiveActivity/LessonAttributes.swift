import ActivityKit
import Foundation

struct LessonAttributes: ActivityAttributes {
    typealias ContentState = LiveLessonState
    let day: String
    let limit: Date
}

enum LessonControlStatus {
    static let kind = "laufende-stunde"

    static var running: Bool {
        let store = SharedStore.shared
        guard store.role != nil,
              let until = store.defaults.object(forKey: "lessonActiveUntil") as? Date else { return false }
        return until > Date()
    }
}
