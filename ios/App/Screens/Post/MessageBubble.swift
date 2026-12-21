import ImageIO
import SwiftUI
import UIKit

struct MessageBubble: View {
    @Environment(AppModel.self) private var model
    @Environment(\.displayScale) private var scale
    @Environment(\.dynamicTypeSize) private var typeSize
    let message: ThreadMessage
    let subscriptionID: String
    let maxWidth: CGFloat

    private var sender: String {
        message.mine ? "Ich" : (message.sender.isEmpty ? "Unbekannt" : message.sender)
    }

    private var linkedText: AttributedString {
        var result = AttributedString()
        for part in linkParts(message.text) {
            var fragment = AttributedString(part.text)
            if let raw = part.url, let url = URL(string: raw), url.host != nil {
                fragment.link = url
                fragment.foregroundColor = SchoolColor.blue
                fragment.underlineStyle = .single
            }
            result.append(fragment)
        }
        return result
    }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: SchoolRadius.card, style: .continuous)
        VStack(alignment: .leading, spacing: 8) {
            let layout = typeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
                : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 16))
            layout {
                Text(sender).font(SchoolFont.msgName).foregroundStyle(SchoolColor.ink)
                Text(messageTime(message.at)).font(SchoolFont.msgTime).foregroundStyle(SchoolColor.faint)
            }
            .accessibilityElement(children: .combine)
            if !message.text.isEmpty {
                Text(linkedText)
                    .font(SchoolFont.msgText).foregroundStyle(SchoolColor.text)
                    .fixedSize(horizontal: false, vertical: true)
                    .tint(SchoolColor.blue)
                    .textSelection(.enabled)
                    .environment(\.openURL, OpenURLAction { url in
                        model.openExternal(url.absoluteString)
                        return .handled
                    })
            }
            ForEach(message.attachments, id: \.id) { file in
                MessageAttachment(file: file, path: filePath(subscriptionID, message.id, file.id))
            }
        }
        .padding(.horizontal, 14)
        .padding(.top, 10)
        .padding(.bottom, 12)
        .background(message.mine ? SchoolColor.sunken : SchoolColor.surface, in: shape)
        .overlay { shape.strokeBorder(SchoolColor.border, lineWidth: 1 / scale).allowsHitTesting(false) }
        .frame(maxWidth: min(600, maxWidth), alignment: message.mine ? .trailing : .leading)
        .frame(maxWidth: .infinity, alignment: message.mine ? .trailing : .leading)
    }
}

private struct MessageAttachment: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dynamicTypeSize) private var typeSize
    let file: ThreadAttachment
    let path: String
    @State private var preview: UIImage?
    @State private var loadingFailed = false
    @State private var busy = false

    private var inlineImage: Bool { PREVIEW_IMAGES.contains(file.type) && !loadingFailed }
    private var viewable: Bool { inlineImage || file.type == "application/pdf" }

    var body: some View {
        Button(action: open) {
            if inlineImage {
                Group {
                    if let preview {
                        Image(uiImage: preview)
                            .resizable().scaledToFit()
                            .frame(maxWidth: 240, maxHeight: 300, alignment: .leading)
                    } else {
                        ProgressView().frame(maxWidth: 240, minHeight: 130)
                    }
                }
                .background(SchoolColor.sunken)
                .clipShape(RoundedRectangle(cornerRadius: SchoolRadius.control))
                .task(id: path) { await loadPreview() }
            } else {
                fileChip
            }
        }
        .buttonStyle(.plain)
        .disabled(busy)
        .hoverEffect(.highlight)
        .accessibilityLabel([file.name, fileSize(file.size)].filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityHint(viewable ? "Ansehen" : "Herunterladen")
    }

    private var fileChip: some View {
        HStack(alignment: .center, spacing: 8) {
            if busy {
                ProgressView().controlSize(.small)
            } else {
                icon(viewable ? "eye" : "download-simple").resizable().frame(width: 16, height: 16)
            }
            let layout = typeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 3))
                : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 8))
            layout {
                Text(file.name).font(SchoolFont.fileName)
                if file.size > 0 {
                    Text(fileSize(file.size)).font(SchoolFont.fileSize)
                        .foregroundStyle(SchoolColor.faint)
                }
            }
        }
        .foregroundStyle(SchoolColor.ink)
        .fixedSize(horizontal: false, vertical: true)
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .frame(minHeight: 34)
        .background(SchoolColor.surface, in: RoundedRectangle(cornerRadius: SchoolRadius.control))
        .overlay { RoundedRectangle(cornerRadius: SchoolRadius.control).strokeBorder(SchoolColor.borderStrong) }
    }

    private func loadPreview() async {
        guard preview == nil, !loadingFailed else { return }
        do {
            let data = try await model.api.download(path)
            let image = await Self.thumbnail(data)
            try Task.checkCancellation()
            preview = image
            loadingFailed = image == nil
        } catch is CancellationError {
            return
        } catch {
            loadingFailed = true
        }
    }

    // Decode the first frame off the main actor at the preview size, even for large photos.
    private nonisolated static func thumbnail(_ data: Data) async -> UIImage? {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: 900,
            kCGImageSourceShouldCacheImmediately: true
        ]
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: image)
    }

    private func open() {
        guard !busy else { return }
        busy = true
        let endpoint = viewable ? path : path + "?download=1"
        Task { @MainActor in
            defer { busy = false }
            do {
                try await model.openFile(endpoint, name: file.name)
            } catch is CancellationError {
                return
            } catch {
                model.toast = SchoolToast(error.localizedDescription, error: true)
            }
        }
    }
}
