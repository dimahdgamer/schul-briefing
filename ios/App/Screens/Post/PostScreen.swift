import SwiftUI

struct PostScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.schoolWidth) private var width
    let route: HashRoute

    private var threadID: String? {
        guard let id = route["thread"], !id.isEmpty else { return nil }
        return id
    }

    var body: some View {
        Group {
            if model.isOwner {
                HStack(alignment: .top, spacing: 0) {
                    if threadID == nil || width >= 720 {
                        InboxView(selected: threadID)
                            .frame(width: threadID == nil ? nil : min(width, SchoolSpacing.maxContentWidth) * 0.43)
                    }
                    if let threadID {
                        ThreadView(id: threadID).id(threadID)
                    }
                }
                .frame(maxWidth: SchoolSpacing.maxContentWidth + 2 * SchoolSpacing.pagePad)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .privacySensitive()
            }
        }
    }
}

private struct InboxView: View {
    @Environment(AppModel.self) private var model
    let selected: String?
    @State private var inbox: Inbox?
    @State private var error: String?
    @State private var request = UUID()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: SchoolSpacing.sectionGap) {
                if let inbox {
                    let count = unreadTotal(inbox.threads, inbox.letters)
                    FeedHeading(title: "Post", aside: count > 0 ? "\(count) ungelesen" : nil)
                        .padding(.bottom, 8)
                    section("Nachrichten", count: inbox.threads.count, empty: "Keine Nachrichten vorhanden.") {
                        ForEach(Array(inbox.threads.prefix(30).enumerated()), id: \.offset) { index, thread in
                            if index > 0 { SchoolDivider() }
                            threadRow(thread)
                        }
                    }
                    section("Elternbriefe", count: inbox.letters.count, empty: "Keine Briefe vorhanden.") {
                        ForEach(Array(inbox.letters.enumerated()), id: \.offset) { index, letter in
                            if index > 0 { SchoolDivider() }
                            letterRow(letter)
                        }
                    }
                    Text("Nachrichten öffnen hier und gelten in Schulmanager dann als gelesen. Briefe öffnen in Schulmanager, erst dort gilt ein Brief als gelesen.")
                        .font(SchoolFont.footStatus).foregroundStyle(SchoolColor.faint)
                        .padding(.top, 10)
                } else if let error {
                    SchoolError(message: error) { Task { await load() } }
                } else {
                    SkeletonPage(rows: 6)
                }
            }
            .padding(.horizontal, SchoolSpacing.pagePad)
            .padding(.top, SchoolSpacing.pageTop)
            .padding(.bottom, SchoolSpacing.pageBottomExtra)
        }
        .refreshable { await load() }
        .task(id: model.refreshRevision) { await load() }
    }

    private func section<Content: View>(
        _ title: String, count: Int, empty: String, @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: SchoolSpacing.sectionTitleGap) {
            HStack(alignment: .firstTextBaseline) {
                Text(title).font(SchoolFont.sectionTitle).foregroundStyle(SchoolColor.ink)
                Spacer(minLength: 4)
                Text(String(count)).font(SchoolFont.sectionAside).foregroundStyle(SchoolColor.muted)
            }
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
            if count == 0 {
                Text(empty).font(SchoolFont.empty).foregroundStyle(SchoolColor.muted)
                    .padding(.vertical, 18)
            } else {
                SchoolCard(padded: false, content: content)
            }
        }
    }

    private func threadRow(_ thread: InboxThread) -> some View {
        let unread = thread.unread > 0
        let isSelected = selected != nil && selected == thread.subscriptionId
        return Button {
            if let id = thread.subscriptionId, !id.isEmpty {
                if id != selected { model.open(HashRoute("post", ["thread": id])) }
            } else {
                model.openExternal(thread.url)
            }
        } label: {
            FeedRow(
                title: thread.subject, symbol: "chat-circle-text", tone: unread ? .blue : .neutral,
                unread: unread, subtitle: threadSub(thread)
            ) {
                if unread {
                    SchoolTag("\(thread.unread) neu", tone: .blue)
                } else {
                    Text(timeAgo(thread.lastAt)).font(SchoolFont.rowAside).foregroundStyle(SchoolColor.faint)
                }
            }
            .background(isSelected ? SchoolColor.sunken : Color.clear)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .hoverEffect(.highlight)
    }

    private func letterRow(_ letter: InboxLetter) -> some View {
        Button {
            model.openExternal(letter.url)
        } label: {
            FeedRow(
                title: letter.title, symbol: "envelope-simple", tone: letter.unread ? .blue : .neutral,
                unread: letter.unread, subtitle: letterMeta(letter), deadline: letterDeadline(letter)
            ) {
                icon("arrow-right").resizable().frame(width: 16, height: 16).foregroundStyle(SchoolColor.ink)
            }
        }
        .buttonStyle(.plain)
        .accessibilityHint("In Schulmanager öffnen")
        .hoverEffect(.highlight)
    }

    private func load() async {
        let token = UUID()
        request = token
        error = nil
        if inbox == nil {
            let cached: Inbox? = await model.api.cached("/inbox")
            guard request == token, !Task.isCancelled else { return }
            inbox = cached
        }
        do {
            let updated: Inbox = try await model.api.get("/inbox")
            guard request == token, !Task.isCancelled else { return }
            inbox = updated
        } catch is CancellationError {
            return
        } catch {
            guard request == token else { return }
            if inbox == nil { self.error = error.localizedDescription }
            else { model.toast = SchoolToast(error.localizedDescription, error: true) }
        }
    }
}
