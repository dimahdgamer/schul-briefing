import SwiftUI
import Observation
import UIKit

@MainActor
@Observable
final class MoodlePageModel {
    private(set) var overview: MoodleOverview?
    private(set) var detail: MoodleCourseDetail?
    private(set) var assignment: MoodleAssignment?
    private(set) var loadingError: String?
    private(set) var pendingPins = Set<Int64>()
    private(set) var fetchingFile = false
    private(set) var updating = false
    private var request = UUID()
    private var previousRoute: HashRoute?

    func load(_ route: HashRoute, model: AppModel) async {
        let identifier = UUID()
        request = identifier
        loadingError = nil
        let course = digitsOrNull(route["course"])
        if previousRoute != route {
            detail = nil
            assignment = nil
            previousRoute = route
        }
        let api = model.api
        // Show the stored page at once. The server answer replaces it.
        if overview == nil {
            let cached: MoodleOverview? = await api.cached("/moodle")
            guard request == identifier, !Task.isCancelled else { return }
            overview = cached
        }
        // An assignment must come from the server, because its text goes into the form.
        if let course, digitsOrNull(route["assign"]) == nil, detail == nil {
            let cached: MoodleCourseDetail? = await api.cached("/moodle/courses/\(course)")
            guard request == identifier, !Task.isCancelled else { return }
            detail = cached
        }
        do {
            let data: MoodleOverview = try await api.get("/moodle")
            guard request == identifier, !Task.isCancelled else { return }
            overview = data
            guard data.status.available, data.status.connected, !data.status.needsLogin, let course else {
                detail = nil
                assignment = nil
                return
            }
            if let cmid = digitsOrNull(route["assign"]) {
                let value: MoodleAssignment = try await api.get("/moodle/assign/\(course)/\(cmid)")
                guard request == identifier, !Task.isCancelled else { return }
                assignment = value
            } else {
                let value: MoodleCourseDetail = try await api.get("/moodle/courses/\(course)")
                guard request == identifier, !Task.isCancelled else { return }
                detail = value
            }
        } catch is CancellationError {
            return
        } catch {
            // A Moodle token can expire while the main app session is still valid.
            if let failure = error as? ApiError, failure.status == 409,
               let data: MoodleOverview = try? await api.get("/moodle"),
               data.status.needsLogin, request == identifier, !Task.isCancelled {
                overview = data
                assignment = nil
                detail = nil
                return
            }
            guard request == identifier else { return }
            // Keep a page that is already visible.
            let shown = course == nil ? overview != nil
                : digitsOrNull(route["assign"]) == nil ? detail != nil : assignment != nil
            if shown { model.toast = SchoolToast(error.localizedDescription, error: true) }
            else { loadingError = error.localizedDescription }
        }
    }

    func connected(_ data: MoodleOverview, model: AppModel) async {
        request = UUID()
        model.moodleForms.removeAll()
        await model.api.clearMoodle()
        await model.api.storeCached("/moodle", value: data)
        detail = nil
        assignment = nil
        overview = data
        loadingError = nil
        model.toast = SchoolToast(data.status.connected ? "Moodle verbunden" : "Moodle getrennt")
        if !data.status.connected { model.open(HashRoute("moodle")) }
        await model.dataChanged()
    }

    func update(model: AppModel, course: MoodleCourse? = nil, disconnect: Bool = false) {
        guard !updating, pendingPins.isEmpty else { return }
        updating = true
        Task { @MainActor in
            defer { updating = false }
            do {
                if disconnect {
                    let result: MoodleOverview = try await model.api.post("/moodle/disconnect")
                    await connected(result, model: model)
                    return
                }
                if let course {
                    let path = "/moodle/courses/\(course.id)"
                    let result: MoodleCourseDetail = try await model.api.get(path + "?refresh=1")
                    guard !(await model.api.offline) else { throw ApiError.offline() }
                    await model.api.storeCached(path, value: result)
                    detail = result
                    model.toast = SchoolToast("Kurs aktualisiert")
                } else {
                    let result: MoodleOverview = try await model.api.post("/moodle/refresh")
                    await model.api.storeCached("/moodle", value: result)
                    overview = result
                    model.toast = SchoolToast("Moodle aktualisiert")
                }
            } catch is CancellationError {
                return
            } catch {
                model.toast = SchoolToast(error.localizedDescription, error: true)
            }
            await model.dataChanged()
        }
    }

    func togglePin(_ course: MoodleCourse, model: AppModel) {
        guard !updating, !pendingPins.contains(course.id) else { return }
        let selected = !course.selected
        let limit = overview?.status.maxSelected ?? 10
        let maximum = limit > 0 ? min(limit, 10) : 10
        if selected && (overview?.courses.filter(\.selected).count ?? 0) >= maximum {
            model.toast = SchoolToast("Höchstens \(maximum) Kurse lassen sich automatisch aktualisieren.", error: true)
            return
        }
        pendingPins.insert(course.id)
        if selected { model.toast = SchoolToast("Kurs wird geladen …") }
        Task { @MainActor in
            defer { pendingPins.remove(course.id) }
            do {
                let path = "/moodle/courses/\(course.id)"
                let result: MoodleCourse = try await model.api.put(path, body: ["selected": selected])
                if var data = overview, let index = data.courses.firstIndex(where: { $0.id == course.id }) {
                    data.courses[index] = result
                    overview = data
                    await model.api.storeCached("/moodle", value: data)
                }
                if var current = detail, current.course.id == course.id {
                    current.course = result
                    detail = current
                    await model.api.storeCached(path, value: current)
                }
                model.toast = SchoolToast(selected ? "Wird jetzt automatisch aktualisiert" : "Offline-Dateien entfernt")
            } catch is CancellationError {
                return
            } catch {
                model.toast = SchoolToast(error.localizedDescription, error: true)
            }
            await model.dataChanged()
        }
    }

    func openFile(_ file: MoodleFile, course: Int64, download: Bool, model: AppModel) {
        guard !fetchingFile else { return }
        fetchingFile = true
        Task { @MainActor in
            defer { fetchingFile = false }
            do {
                let path = filePath(course, file.id) + (download ? "?download=1" : "")
                try await model.openFile(path, name: file.name)
            } catch is CancellationError {
                return
            } catch {
                model.toast = SchoolToast(error.localizedDescription, error: true)
            }
        }
    }

    func didSubmit(_ result: MoodleAssignment, model: AppModel) async {
        request = UUID()
        assignment = result
        await model.api.storeCached("/moodle/assign/\(result.course.id)/\(result.cmid)", value: result)
        await model.dataChanged()
    }
}

struct MoodleScreen: View {
    let route: HashRoute
    @Environment(AppModel.self) private var model
    @Environment(\.schoolWidth) private var width
    @State private var page = MoodlePageModel()
    @State private var form = MoodleAssignForm()
    @State private var reload = 0

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let error = page.loadingError {
                SchoolError(message: error) { reload &+= 1 }
            } else if let data = page.overview {
                content(data)
            } else {
                SkeletonPage(rows: 5)
            }
        }
        .environment(page)
        .task(id: "\(route.hash):\(model.refreshRevision):\(reload)") {
            if let course = digitsOrNull(route["course"]), let cmid = digitsOrNull(route["assign"]) {
                let key = assignHash(course, cmid)
                let active = model.moodleForms[key] ?? MoodleAssignForm()
                model.moodleForms[key] = active
                form = active
            }
            await page.load(route, model: model)
        }
    }

    @ViewBuilder private func content(_ data: MoodleOverview) -> some View {
        if !data.status.available {
            MoodleTitle(title: "Moodle")
            MoodleEmpty(title: "Nicht eingerichtet", text: "Für diese App ist kein Moodle hinterlegt (MOODLE_URL in der .env).")
        } else if !data.status.connected || data.status.needsLogin {
            MoodleConnect(status: data.status)
        } else if let course = digitsOrNull(route["course"]) {
            if let cmid = digitsOrNull(route["assign"]) {
                if let assignment = page.assignment, assignment.course.id == course, assignment.cmid == cmid {
                    MoodleAssignView(assignment: assignment, today: data.today, form: form)
                } else {
                    SkeletonPage(rows: 5)
                }
            } else if width >= 1100 {
                HStack(alignment: .top, spacing: 24) {
                    MoodleList(data: data, courses: true, selectedCourse: course)
                        .frame(maxWidth: 350)
                    coursePanel(course)
                }
            } else {
                coursePanel(course)
            }
        } else {
            MoodleList(data: data, courses: route["tab"] == "kurse")
        }
    }

    @ViewBuilder private func coursePanel(_ course: Int64) -> some View {
        if let detail = page.detail, detail.course.id == course {
            MoodleCourseView(detail: detail).id(course)
        } else {
            SkeletonPage(rows: 5)
        }
    }
}

private struct MoodleConnect: View {
    private enum Field { case username, password, visiblePassword }

    let status: MoodleStatus
    @Environment(AppModel.self) private var model
    @Environment(MoodlePageModel.self) private var page
    @Environment(\.scenePhase) private var scenePhase
    @FocusState private var focus: Field?
    @State private var username = ""
    @State private var password = ""
    @State private var visible = false
    @State private var message = ""
    @State private var busy = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            MoodleTitle(title: "Moodle")
            SchoolCard {
                VStack(alignment: .leading, spacing: 10) {
                    Text(status.needsLogin
                         ? "Die Moodle-Anmeldung ist abgelaufen. Bitte melde dich neu an."
                         : "Verbinde dein Moodle-Konto. Danach siehst du hier deine Fristen, Kurse und Dateien.")
                        .font(SchoolFont.body).foregroundStyle(SchoolColor.text)
                        .padding(.bottom, 6)
                    Text("Benutzername").font(SchoolFont.fieldLabel)
                    TextField("Benutzername", text: $username)
                        .focused($focus, equals: .username)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                        .textContentType(.username).submitLabel(.next)
                        .onSubmit { focus = visible ? .visiblePassword : .password }
                        .padding(.trailing, 12).schoolInput(focused: focus == .username)
                    Text("Passwort").font(SchoolFont.fieldLabel)
                    passwordField
                    Text(message).font(SchoolFont.formError).foregroundStyle(SchoolColor.red)
                        .frame(minHeight: 20).accessibilityHidden(message.isEmpty)
                    SchoolButton(busy ? "Verbinde …" : "Verbinden", kind: .primary, large: true, fullWidth: true, action: submit)
                    Text("Die App speichert nur einen Zugangsschlüssel von Moodle, nicht dein Passwort. Du kannst die Verbindung jederzeit trennen.")
                        .font(SchoolFont.body).foregroundStyle(SchoolColor.muted)
                        .padding(.top, 5)
                }
                .foregroundStyle(SchoolColor.ink)
                .disabled(busy)
            }
        }
        .onAppear { if username.isEmpty { username = status.username ?? "" } }
        .onChange(of: scenePhase) { _, phase in if phase != .active { visible = false } }
        .onDisappear { password = ""; visible = false }
    }

    private var passwordField: some View {
        HStack(spacing: 0) {
            Group {
                if visible {
                    TextField("Moodle-Passwort", text: $password).focused($focus, equals: .visiblePassword)
                } else {
                    SecureField("Moodle-Passwort", text: $password).focused($focus, equals: .password)
                }
            }
            .privacySensitive()
            .textContentType(.password)
            .autocorrectionDisabled().textInputAutocapitalization(.never)
            .submitLabel(.go).onSubmit(submit)
            Button {
                let editing = focus == .password || focus == .visiblePassword
                visible.toggle()
                if editing { focus = visible ? .visiblePassword : .password }
            } label: {
                icon(visible ? "eye-slash" : "eye").resizable().frame(width: 20, height: 20)
                    .foregroundStyle(SchoolColor.muted).frame(width: 44, height: 44).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(visible ? "Passwort verbergen" : "Passwort anzeigen")
        }
        .schoolInput(focused: focus == .password || focus == .visiblePassword)
    }

    private func submit() {
        guard !busy else { return }
        let login = username.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !login.isEmpty, !password.isEmpty else {
            show("Bitte Benutzername und Passwort eingeben.")
            return
        }
        busy = true
        message = ""
        let credentials = ["username": login, "password": password]
        focus = nil
        visible = false
        Task { @MainActor in
            defer { busy = false }
            do {
                let result: MoodleOverview = try await model.api.post("/moodle/connect", body: credentials)
                password = ""
                await page.connected(result, model: model)
            } catch is CancellationError {
                return
            } catch {
                show(error.localizedDescription)
            }
        }
    }

    private func show(_ error: String) {
        message = error
        UIAccessibility.post(notification: .announcement, argument: error)
    }
}
