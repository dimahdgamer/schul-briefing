import Foundation
import Observation

@MainActor
@Observable
final class AufgabenState {
    var homework: HomeworkPage?
    var exams: ExamsPage?
    var own: OwnData?
    var absences: Absences?
    var eva: EvaStats?
    var comparison: EvaCompare?
    var failure: String?
    var hideDone = false
    var onlyUnexcused = false
    var olderOpen = false
    var subjectTableOpen = false
    var evaPeriod: String?
    var editor: AufgabenDraft?
    var preparingEditor = false
    var changingComparison = false
    var pending: [String: Bool] = [:]
    var lingering: Set<String> = []

    func load(_ tab: String, model: AppModel) async {
        failure = nil
        hideDone = model.prefs.hideDone
        onlyUnexcused = model.prefs.onlyUnexcused
        do {
            switch tab {
            case "klausuren":
                try await fetch("/exams", model.api, \.exams)
            case "beurlaubung":
                try await fetch("/own", model.api, \.own)
            case "fehlzeiten":
                try await fetch("/absences", model.api, \.absences)
            case "eva":
                try await fetch("/eva", model.api, \.eva)
                try await fetch("/eva/compare", model.api, \.comparison)
            default:
                try await fetch("/homework", model.api, \.homework)
            }
        } catch is CancellationError {
            return
        } catch {
            guard !Task.isCancelled else { return }
            let loaded: Bool
            switch tab {
            case "klausuren": loaded = exams != nil
            case "beurlaubung": loaded = own != nil
            case "fehlzeiten": loaded = absences != nil
            case "eva": loaded = eva != nil && comparison != nil
            default: loaded = homework != nil
            }
            if !loaded { failure = error.localizedDescription }
        }
    }

    private func fetch<Value: Decodable & Sendable>(
        _ path: String, _ api: Api, _ key: ReferenceWritableKeyPath<AufgabenState, Value?>
    ) async throws {
        if self[keyPath: key] == nil, let cached: Value = await api.cached(path) {
            try Task.checkCancellation()
            self[keyPath: key] = cached
        }
        let fresh: Value = try await api.get(path)
        try Task.checkCancellation()
        self[keyPath: key] = fresh
    }

    func edit(_ kind: AufgabenKind, id: String? = nil, model: AppModel) {
        guard !preparingEditor, editor == nil else { return }
        preparingEditor = true
        Task {
            defer { preparingEditor = false }
            do {
                let current: OwnData = try await model.api.get("/own")
                guard model.navigation.visibleRoute == .aufgaben,
                      tabOf(model.navigation.root(.aufgaben)["tab"]) == kind.rawValue else { return }
                own = current
                editor = try AufgabenDraft(kind: kind, existingID: id, own: current)
            } catch is CancellationError {
                return
            } catch {
                model.toast = SchoolToast(error.localizedDescription, error: true)
            }
        }
    }

    func toggle(_ item: Homework, model: AppModel) {
        guard pending[item.id] == nil else { return }
        let checked = !item.done
        pending[item.id] = checked
        let removeLater = hideDone && checked
        if removeLater { lingering.insert(item.id) }
        // Keep the write alive when the user switches tabs.
        Task {
            do {
                let path = "/homework/" + (try taskPathComponent(item.id))
                let _: Ok = try await model.api.post(path, body: ["done": checked])
                if var page = homework, let index = page.items.firstIndex(where: { $0.id == item.id }) {
                    page.items[index].done = checked
                    homework = page
                    await model.api.storeCached("/homework", value: page)
                }
                if removeLater { try await Task.sleep(for: .milliseconds(450)) }
            } catch {
                lingering.remove(item.id)
                pending[item.id] = nil
                if !(error is CancellationError) {
                    model.toast = SchoolToast(error.localizedDescription, error: true)
                }
                return
            }
            lingering.remove(item.id)
            pending[item.id] = nil
            await model.dataChanged()
        }
    }

    func compare(_ enabled: Bool, model: AppModel) {
        guard !changingComparison else { return }
        changingComparison = true
        Task {
            defer { changingComparison = false }
            do {
                let updated: EvaCompare = try await model.api.put("/eva/compare", body: ["enabled": enabled])
                comparison = updated
                await model.api.storeCached("/eva/compare", value: updated)
                await model.dataChanged()
            } catch is CancellationError {
                return
            } catch {
                model.toast = SchoolToast(error.localizedDescription, error: true)
            }
        }
    }
}

func taskPathComponent(_ id: String) throws -> String {
    let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "-._~"))
    guard !id.isEmpty, id != ".", id != "..",
          let encoded = id.addingPercentEncoding(withAllowedCharacters: allowed) else {
        throw URLError(.badURL)
    }
    return encoded
}
