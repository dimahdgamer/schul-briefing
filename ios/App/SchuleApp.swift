import SwiftUI

@main
@MainActor
struct SchuleApp: App {
    @UIApplicationDelegateAdaptor(SchoolAppDelegate.self) private var delegate
    @Environment(\.scenePhase) private var phase
    @State private var model = AppModel.shared

    var body: some Scene {
        WindowGroup {
            SchoolRoot()
                .environment(model)
                .environment(\.locale, Locale(identifier: "de_DE"))
                .environment(\.timeZone, Berlin.timeZone)
                .tint(SchoolColor.ink)
                .preferredColorScheme(scheme)
                .onOpenURL { url in
                    guard url.scheme?.lowercased() == "schule" else { return }
                    model.open(HashRoute.parse(url.absoluteString))
                }
                .task {
                    if model.phase == .booting { await model.start() }
                    #if DEBUG
                    await DemoStart.run(model)
                    #endif
                }
        }
        .onChange(of: phase) { _, value in
            if value == .background { model.enteredBackground() }
            if value == .active { Task { await model.becameActive() } }
        }
        .backgroundTask(.appRefresh(BackgroundRefresh.identifier)) {
            await AppModel.shared.backgroundRefresh()
        }
    }

    private var scheme: ColorScheme? {
        switch model.theme {
        case .light: return .light
        case .dark: return .dark
        case .system: return nil
        }
    }
}

private struct SchoolRoot: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        ZStack {
            SchoolColor.bg.ignoresSafeArea()
            switch model.phase {
            case .booting:
                SkeletonPage().padding(SchoolSpacing.pagePad)
            case .signedOut:
                LoginScreen()
            case .signedIn:
                AppShell()
            case .failed(let reason):
                VStack {
                    SchoolError(message: reason) { Task { await model.start() } }
                    SchoolButton("Abmelden", kind: .ghost, symbol: "sign-out") {
                        Task { await model.logout() }
                    }
                }
                .padding(SchoolSpacing.pagePad)
            }
        }
    }
}
