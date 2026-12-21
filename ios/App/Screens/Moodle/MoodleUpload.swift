import Foundation
import Observation
import UIKit
import UniformTypeIdentifiers

struct MoodlePickedFile: Sendable {
    let url: URL
    let name: String
    let size: Int64
    let mime: String

    static func pickerTypes(_ types: String) -> [UTType] {
        guard let extensions = acceptExtensions(types) else { return [.data] }
        var allowed: [UTType] = []
        for suffix in extensions {
            guard let type = UTType(filenameExtension: suffix), !type.isDynamic else { return [.data] }
            if !allowed.contains(type) { allowed.append(type) }
        }
        return allowed
    }

    // Only keep the scoped URL in memory. Load one file at a time after confirmation.
    static func describe(_ urls: [URL]) async throws -> [MoodlePickedFile] {
        try urls.map { url in
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            let values = try url.resourceValues(forKeys: [.fileSizeKey, .contentTypeKey, .isDirectoryKey])
            if values.isDirectory == true { throw CocoaError(.fileReadUnsupportedScheme) }
            let type = values.contentType ?? UTType(filenameExtension: url.pathExtension)
            return MoodlePickedFile(
                url: url, name: url.lastPathComponent, size: Int64(values.fileSize ?? -1),
                mime: type?.preferredMIMEType ?? "application/octet-stream"
            )
        }
    }

    func read(maxBytes: Int64) async throws -> Data {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let coordinator = NSFileCoordinator(filePresenter: nil)
        var coordinationError: NSError?
        var readResult: Result<Data, Error>?
        coordinator.coordinate(readingItemAt: url, options: [], error: &coordinationError) { coordinated in
            readResult = Result {
                let handle = try FileHandle(forReadingFrom: coordinated)
                defer { try? handle.close() }
                let length = try handle.seekToEnd()
                guard length > 0 else { throw ApiError(400, message: "Die Datei ist leer.") }
                if maxBytes > 0 && length > maxBytes {
                    throw ApiError(413, message: "Eine Datei ist größer als \(mdlSize(maxBytes)).")
                }
                guard length <= moodleUploadCap else {
                    throw ApiError(413, message: "Die Datei ist zu groß für die App (höchstens 95 MB).")
                }
                guard size < 0 || length == size else { throw CocoaError(.fileReadUnknown) }
                try handle.seek(toOffset: 0)
                guard let data = try handle.read(upToCount: Int(length) + 1), data.count == length else {
                    throw CocoaError(.fileReadUnknown)
                }
                return data
            }
        }
        if let coordinationError { throw coordinationError }
        guard let readResult else { throw CocoaError(.fileReadUnknown) }
        return try readResult.get()
    }
}

// Freeze exactly what the user confirmed, including removals and the optional statement.
struct MoodleSubmission {
    let assignment: MoodleAssignment
    let picked: [MoodlePickedFile]
    let text: String?
    let kept: [MoodleFile]
    let removed: [MoodleFile]
    let accepted: Bool
    let final: Bool
    let accountRevision = SharedStore.shared.accountRevision
    let moodleRevision = SharedStore.shared.moodleRevision

    var question: String {
        confirmText(assignment.name, final, kept.map(\.name) + picked.map(\.name), removed.map(\.name))
    }

    func checkAccount() throws {
        guard accountRevision == SharedStore.shared.accountRevision,
              moodleRevision == SharedStore.shared.moodleRevision,
              SharedStore.shared.role != nil else { throw CancellationError() }
    }

    func payload(draft: Int64) -> JSONBody {
        .object([
            "draft": .integer(draft),
            "keep": .array(kept.map { .string($0.id) }),
            "text": text.map(JSONBody.string) ?? .null,
            "final": .boolean(final),
            "accept": .boolean(accepted)
        ])
    }
}

@MainActor
@Observable
final class MoodleAssignForm {
    var picked: [MoodlePickedFile] = []
    var text: String?
    var removed = Set<String>()
    var accepted = false
    var error = ""
    var busy = false
    var progress: String?
    var pending: MoodleSubmission?
    var completed = 0

    func select(_ result: Result<[URL], Error>) {
        guard !busy else { return }
        busy = true
        Task { @MainActor in
            defer { busy = false }
            do {
                let urls = try result.get()
                guard !urls.isEmpty else { return }
                let choice = try await MoodlePickedFile.describe(urls)
                picked = choice
                error = ""
            } catch let problem as CocoaError where problem.code == .userCancelled {
                return
            } catch {
                show(error.localizedDescription)
            }
        }
    }

    func prepare(_ assignment: MoodleAssignment, final: Bool) {
        guard !busy, pending == nil, assignment.canEdit, !assignment.assign.nosubmissions else { return }
        let info = assignment.assign
        if info.textEnabled, (text ?? assignment.submittedText ?? "").unicodeScalars.count > 20_000 { return }
        let statement = !info.statement.isEmpty
        let submission = MoodleSubmission(
            assignment: assignment,
            picked: info.fileEnabled ? picked : [],
            text: info.textEnabled ? (text ?? assignment.submittedText ?? "") : nil,
            kept: assignment.submittedFiles.filter { !removed.contains($0.id) },
            removed: assignment.submittedFiles.filter { removed.contains($0.id) },
            accepted: statement && accepted, final: final
        )
        error = ""
        if let problem = validateSubmission(
            info, submission.picked.map(\.size), submission.kept.count, submission.text, statement, submission.accepted, final
        ) {
            show(problem)
            return
        }
        if submission.picked.contains(where: { $0.size > moodleUploadCap }) {
            show("Die Datei ist zu groß für die App (höchstens 95 MB).")
            return
        }
        if submission.picked.contains(where: { $0.size == 0 }) {
            show("Die Datei ist leer.")
            return
        }
        pending = submission
    }

    func send(_ submission: MoodleSubmission, model: AppModel, page: MoodlePageModel) {
        guard !busy else { return }
        busy = true
        pending = nil
        let assignment = submission.assignment
        let base = "/moodle/assign/\(assignment.course.id)/\(assignment.cmid)"
        Task { @MainActor in
            defer {
                busy = false
                progress = nil
            }
            do {
                var draft: Int64 = 0
                for (index, file) in submission.picked.enumerated() {
                    try submission.checkAccount()
                    progress = "Lade hoch \(index + 1)/\(submission.picked.count) …"
                    let data = try await file.read(maxBytes: assignment.assign.maxBytes)
                    try submission.checkAccount()
                    let path = base + "/upload" + query(("name", file.name), ("draft", draft))
                    do {
                        let response = try await model.api.upload(path, data: data, mimeType: file.mime)
                        draft = response.draft
                    } catch let error as ApiError {
                        throw ApiError(error.status, message: uploadErrorText(error, file.name), detail: error.detail)
                    }
                }
                try submission.checkAccount()
                progress = "Gebe ab …"
                let result: MoodleAssignment = try await model.api.post(
                    base + "/submit", body: submission.payload(draft: draft)
                )
                try submission.checkAccount()
                picked = []
                text = nil
                removed.removeAll()
                accepted = false
                completed &+= 1
                model.toast = SchoolToast(submission.final ? "Abgegeben" : "Entwurf gespeichert")
                await page.didSubmit(result, model: model)
            } catch is CancellationError {
                return
            } catch {
                show(error.localizedDescription)
                if (error as? ApiError)?.status == 409 { await model.dataChanged() }
            }
        }
    }

    private func show(_ problem: String) {
        error = problem
        UIAccessibility.post(notification: .announcement, argument: problem)
    }
}
