import SwiftUI

struct VerlaufScreen: View {
    @Environment(AppModel.self) private var model
    @State private var page: VerlaufPage?
    @State private var error: String?
    @State private var more = false
    @State private var paging = false
    @State private var request = UUID()

    private let limit = 40
    private var path: String { "/events?limit=\(limit)" }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let page {
                timeline(page)
            } else if let error {
                SchoolError(message: error) { Task { await load() } }
            } else {
                SkeletonPage(rows: 5)
            }
        }
        .task(id: model.refreshRevision) { await load() }
    }

    private func timeline(_ page: VerlaufPage) -> some View {
        let groups = groupByDay(page.items, todayIso())
        return LazyVStack(alignment: .leading, spacing: 0) {
            FeedHeading(title: "Verlauf", aside: page.unseen > 0 ? "\(page.unseen) neu" : nil)
                .padding(.bottom, 10)
            if page.items.isEmpty {
                Text("Noch ruhig").font(SchoolFont.emptyTitle).foregroundStyle(SchoolColor.ink)
                    .padding(.top, 28).padding(.bottom, 6)
                Text("Änderungen im Schulmanager erscheinen hier.")
                    .font(SchoolFont.empty).foregroundStyle(SchoolColor.muted)
            }
            ForEach(Array(groups.enumerated()), id: \.offset) { index, group in
                VStack(alignment: .leading, spacing: SchoolSpacing.sectionTitleGap) {
                    if !group.heading.isEmpty {
                        Text(group.heading)
                            .font(SchoolFont.sectionTitle).foregroundStyle(SchoolColor.ink)
                            .accessibilityAddTraits(.isHeader)
                    }
                    SchoolCard(padded: false) {
                        ForEach(group.items, id: \.id) { event in
                            if event.id != group.items.first?.id { SchoolDivider() }
                            eventRow(event)
                        }
                    }
                }
                .padding(.top, index == 0 ? 0 : 26)
            }
            if more, !page.items.isEmpty {
                SchoolButton("Ältere laden") { Task { await loadMore() } }
                    .disabled(paging)
                    .hoverEffect(.highlight)
                    .padding(.top, 20)
                    .frame(maxWidth: .infinity)
            }
        }
    }

    @ViewBuilder private func eventRow(_ event: VerlaufEvent) -> some View {
        let category = categoryOf(event.category)
        let row = FeedRow(
            title: event.title, symbol: category.icon, tone: SchoolTone(rawValue: category.tone) ?? .neutral,
            unseen: !event.seen, detail: event.body
        ) {
            VStack(alignment: .trailing, spacing: 3) {
                Text(timeOf(event.createdAt)).font(SchoolFont.rowAside)
                if event.pushed { icon("bell-simple").resizable().frame(width: 16, height: 16) }
            }
            .foregroundStyle(SchoolColor.faint)
        }
        .accessibilityLabel([category.label, event.title, event.body, timeOf(event.createdAt)]
            .filter { !$0.isEmpty }.joined(separator: ", "))
        if let link = eventLink(event.url) {
            Button { model.open(HashRoute.parse(link)) } label: { row }
                .buttonStyle(.plain)
                .hoverEffect(.highlight)
        } else {
            row
        }
    }

    private func load() async {
        guard model.navigation.visibleRoute == .verlauf else { return }
        let token = UUID()
        request = token
        error = nil
        paging = false
        if page == nil {
            let cached: VerlaufPage? = await model.api.cached(path)
            guard request == token, !Task.isCancelled else { return }
            page = cached
            more = (cached?.items.count ?? 0) >= limit
        }

        let fresh: VerlaufPage
        do {
            // A cached result might not contain everything that /events/seen will mark.
            fresh = try await model.api.getFresh(path)
        } catch is CancellationError {
            return
        } catch {
            guard request == token else { return }
            if page == nil { self.error = error.localizedDescription }
            else if (error as? ApiError)?.status != 0 { model.toast = SchoolToast(error.localizedDescription, error: true) }
            return
        }
        guard request == token, model.navigation.visibleRoute == .verlauf, !Task.isCancelled else { return }
        page = fresh
        more = fresh.items.count >= limit
        guard fresh.unseen > 0 else { model.clearBadge(); return }
        do {
            let response: Ok = try await model.api.post("/events/seen")
            guard response.ok, request == token, !Task.isCancelled else { return }
            model.clearBadge()
            await model.api.storeCached(path, value: fresh.markedSeen())
            await model.refreshBadge()
        } catch {
            // Keep the badge until the next successful visit.
        }
    }

    private func loadMore() async {
        guard !paging, more, let lastID = page?.items.last?.id else { return }
        let token = request
        paging = true
        defer { if token == request { paging = false } }
        do {
            let older: VerlaufPage = try await model.api.get("\(path)&before=\(lastID)")
            guard token == request, page?.items.last?.id == lastID, !Task.isCancelled else { return }
            page?.appendOlder(older)
            more = older.items.count >= limit && page?.items.last?.id != lastID
        } catch is CancellationError {
            return
        } catch {
            if token == request { model.toast = SchoolToast(error.localizedDescription, error: true) }
        }
    }
}
