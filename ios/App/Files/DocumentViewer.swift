import QuickLook
import SafariServices
import SwiftUI

enum SchoolPresentation: Identifiable {
    case browser(URL)
    case attachment(Attachment)

    var id: String {
        switch self {
        case .browser(let url): return url.absoluteString
        case .attachment(let file): return file.id.uuidString
        }
    }
}

extension AppModel {
    func openExternal(_ address: String) {
        guard let url = URL(string: address), let scheme = url.scheme?.lowercased() else { return }
        switch scheme {
        case "http", "https":
            guard url.host != nil, url.user == nil, url.password == nil else { return }
            presentation = .browser(url)
        case "mailto", "webcal":
            UIApplication.shared.open(url)
        default:
            return
        }
    }

    func openFile(_ path: String, name: String) async throws {
        let version = SharedStore.shared.accountRevision
        let file = try await api.attachment(path, name: name)
        guard phase == .signedIn, version == SharedStore.shared.accountRevision,
              !Task.isCancelled, presentation == nil else {
            file.remove()
            throw CancellationError()
        }
        presentation = .attachment(file)
    }
}

struct SchoolDocumentViewer: View {
    @Environment(\.dismiss) private var dismiss
    let content: SchoolPresentation

    var body: some View {
        switch content {
        case .browser(let url):
            SchoolBrowser(url: url).ignoresSafeArea()
        case .attachment(let file):
            NavigationStack {
                VStack(spacing: 20) {
                    if file.preview && QLPreviewController.canPreview(file.url as NSURL) {
                        DocumentPreview(url: file.url)
                    } else {
                        Spacer()
                        icon("download-simple").resizable().frame(width: 38, height: 38)
                        Text(file.url.lastPathComponent).font(SchoolFont.rowTitle)
                            .multilineTextAlignment(.center).padding(.horizontal)
                        Spacer()
                    }
                    ShareLink(item: file.url) {
                        Label("Teilen", systemImage: "square.and.arrow.up")
                            .font(SchoolFont.button).frame(maxWidth: .infinity, minHeight: 44)
                    }
                    .buttonStyle(.bordered)
                    .padding([.horizontal, .bottom])
                }
                .navigationTitle(file.url.lastPathComponent)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Schließen") { dismiss() }
                    }
                }
            }
            .onDisappear { file.remove() }
        }
    }
}

private struct SchoolBrowser: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> SFSafariViewController {
        SFSafariViewController(url: url)
    }

    func updateUIViewController(_ controller: SFSafariViewController, context: Context) {}
}

private struct DocumentPreview: UIViewControllerRepresentable {
    let url: URL

    final class Coordinator: NSObject, QLPreviewControllerDataSource {
        let file: NSURL

        init(_ url: URL) { file = url as NSURL }

        func numberOfPreviewItems(in controller: QLPreviewController) -> Int { 1 }

        func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> QLPreviewItem {
            file
        }
    }

    func makeCoordinator() -> Coordinator { Coordinator(url) }

    func makeUIViewController(context: Context) -> QLPreviewController {
        let controller = QLPreviewController()
        controller.dataSource = context.coordinator
        return controller
    }

    func updateUIViewController(_ controller: QLPreviewController, context: Context) {}
}
