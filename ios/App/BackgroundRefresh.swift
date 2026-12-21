import BackgroundTasks
import Foundation

enum BackgroundRefresh {
    static let identifier: String = {
        guard let value = Bundle.main.object(forInfoDictionaryKey: "RefreshTaskIdentifier") as? String else {
            preconditionFailure("Missing RefreshTaskIdentifier in Info.plist")
        }
        return value
    }()

    static func schedule() {
        let request = BGAppRefreshTaskRequest(identifier: identifier)
        request.earliestBeginDate = Date(timeIntervalSinceNow: 15 * 60)
        try? BGTaskScheduler.shared.submit(request)
    }

    static func cancel() {
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: identifier)
    }
}
