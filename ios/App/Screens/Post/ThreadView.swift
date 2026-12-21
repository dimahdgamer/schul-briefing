import SwiftUI

struct ThreadView: View {
    @Environment(AppModel.self) private var model
    let id: String

    @State private var page: ThreadPage?
    @State private var draft: ReplyDraft?
    @State private var error: String?
    @State private var request = UUID()
    @State private var paging = false
    @State private var readID: String?
    @State private var marked = false
    @State private var scrollTarget: ScrollTarget?
    @State private var firstFrame = CGRect.zero

    private struct ScrollTarget: Equatable {
        let id: String
        let anchor: UnitPoint
        let token = UUID()
    }

    private var path: String { "/thread/\(enc(id))" }
    private var active: Bool {
        model.isOwner && model.navigation.selected == .post &&
        model.navigation.paths[.post]?.last?["thread"] == id
    }

    var body: some View {
        GeometryReader { frame in
            ScrollViewReader { reader in
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        if let page {
                            conversation(page, width: frame.size.width, height: frame.size.height)
                        } else if let error {
                            SchoolError(message: error) { Task { await load() } }
                        } else {
                            SkeletonPage(rows: 4)
                        }
                    }
                    .padding(.horizontal, SchoolSpacing.pagePad)
                    .padding(.top, SchoolSpacing.pageTop)
                    .padding(.bottom, SchoolSpacing.pageBottomExtra)
                }
                .coordinateSpace(name: "conversation")
                .scrollDismissesKeyboard(.interactively)
                .refreshable { await load() }
                .onChange(of: scrollTarget) { _, target in
                    guard let target else { return }
                    reader.scrollTo(target.id, anchor: target.anchor)
                }
                .task(id: model.refreshRevision) { await load() }
                .task(id: page?.readThrough) {
                    if let newest = page?.readThrough { await markRead(through: newest) }
                }
            }
        }
    }

    @ViewBuilder private func conversation(_ content: ThreadPage, width: CGFloat, height: CGFloat) -> some View {
        let thread = content.thread
        Text(thread.subject)
            .font(SchoolFont.threadTitle)
            .foregroundStyle(SchoolColor.ink)
            .accessibilityAddTraits(.isHeader)
            .padding(.top, 4)
        if !threadMeta(thread).isEmpty {
            Text(threadMeta(thread))
                .font(SchoolFont.rowSub).foregroundStyle(SchoolColor.muted)
                .padding(.top, 10)
        }

        if content.more, !content.items.isEmpty {
            SchoolButton("Ältere Nachrichten laden", small: true) {
                Task { await loadOlder(viewport: height) }
            }
            .disabled(paging)
            .hoverEffect(.highlight)
            .padding(.top, 20)
            .frame(maxWidth: .infinity)
        }

        if content.items.isEmpty {
            Text("Keine Nachrichten in dieser Unterhaltung.")
                .font(SchoolFont.empty).foregroundStyle(SchoolColor.muted)
                .padding(.vertical, 16)
        } else {
            LazyVStack(spacing: 10) {
                ForEach(content.items, id: \.id) { message in
                    MessageBubble(
                        message: message, subscriptionID: id,
                        maxWidth: max(0, (width - 2 * SchoolSpacing.pagePad) * 0.9)
                    )
                    .onGeometryChange(for: CGRect.self) { proxy in
                        message.id == content.items.first?.id
                            ? proxy.frame(in: .named("conversation")) : .zero
                    } action: { rect in
                        if message.id == content.items.first?.id { firstFrame = rect }
                    }
                    .id(message.id)
                }
            }
            .padding(.top, 14)
        }

        if thread.canAnswer, let draft {
            ReplyComposer(page: $page, draft: draft, sent: sent)
                .padding(.top, 22)
        } else if !thread.canAnswer {
            Text("In dieser Unterhaltung sind keine Antworten möglich.")
                .font(SchoolFont.fieldHelp).foregroundStyle(SchoolColor.muted)
                .padding(.top, 22)
        }

        if !thread.url.isEmpty {
            SchoolButton("In Schulmanager öffnen", symbol: "arrow-right", small: true) {
                model.openExternal(thread.url)
            }
            .hoverEffect(.highlight)
            .padding(.top, 22)
        }
        Text(marked ? "In Schulmanager als gelesen markiert." : "Beim Öffnen gilt die Unterhaltung in Schulmanager als gelesen.")
            .font(SchoolFont.footStatus).foregroundStyle(SchoolColor.faint)
            .padding(.top, 38)
    }

    private func load() async {
        guard active else { return }
        guard id != ".", id != ".." else { error = "Unterhaltung nicht gefunden"; return }
        let token = UUID()
        request = token
        error = nil
        paging = false
        do {
            var result: ThreadPage = try await model.api.get(path)
            guard request == token, active, !Task.isCancelled else { return }
            try result.normalize(for: id)
            let previousLast = page?.items.last?.id
            let current = model.postDrafts[id] ?? ReplyDraft()
            model.postDrafts[id] = current
            draft = current
            page = result
            if let newest = result.items.last?.id, previousLast != newest {
                scrollTarget = ScrollTarget(id: newest, anchor: .bottom)
            }
        } catch is CancellationError {
            return
        } catch {
            guard request == token else { return }
            if page == nil { self.error = error.localizedDescription }
            else { model.toast = SchoolToast(error.localizedDescription, error: true) }
        }
    }

    private func markRead(through newest: String) async {
        guard active, readID != newest, !Task.isCancelled else { return }
        readID = newest
        do {
            let result: ThreadReadResult = try await model.api.post(path + "/read", body: ["message_id": newest])
            guard readID == newest, !Task.isCancelled else { return }
            marked = result.unread == 0
            // Refresh both the inbox and the overview, including the widgets.
            if result.changed { await model.dataChanged() }
        } catch is CancellationError {
            if readID == newest { readID = nil }
        } catch {
            guard readID == newest else { return }
            readID = nil
            model.toast = SchoolToast(error.localizedDescription, error: true)
        }
    }

    private func loadOlder(viewport: CGFloat) async {
        guard active, !paging, page?.more == true, let oldest = page?.items.first?.id else { return }
        let token = request
        paging = true
        defer { if token == request { paging = false } }
        do {
            var older: ThreadPage = try await model.api.get("\(path)?before=\(enc(oldest))")
            guard request == token, active, page?.items.first?.id == oldest else { return }
            try older.normalize(for: id)
            // Preserve the on-screen position of the previously oldest message.
            let room = viewport - firstFrame.height
            let fraction = room > 0 ? min(1, max(0, firstFrame.minY / room)) : 0
            page?.prepend(older)
            scrollTarget = ScrollTarget(id: oldest, anchor: UnitPoint(x: 0.5, y: fraction))
        } catch is CancellationError {
            return
        } catch {
            if request == token { model.toast = SchoolToast(error.localizedDescription, error: true) }
        }
    }

    private func sent(_ result: SendResult) {
        if let message = result.message, !message.id.isEmpty {
            if page?.items.contains(where: { $0.id == message.id }) == false { page?.items.append(message) }
            scrollTarget = ScrollTarget(id: message.id, anchor: .bottom)
        }
        model.toast = SchoolToast(result.duplicate ? "Diese Nachricht war schon gesendet." : "Nachricht gesendet.")
        // Also reload when the server accepted the text but could not return a message.
        Task { await model.dataChanged() }
    }
}
