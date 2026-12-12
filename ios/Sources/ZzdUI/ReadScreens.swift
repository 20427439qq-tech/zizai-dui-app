import SwiftUI
import ZzdCore

struct ConversationsView: View {
    @EnvironmentObject private var model: AppModel
    @State private var rows: [JSON]?
    @State private var error = ""
    @Environment(\.scenePhase) private var phase
    var body: some View {
        List {
            if let rows {
                if rows.isEmpty { Text("暂无会话") }
                ForEach(rows, id: \.identity) { row in
                    if let id = row["conversationId"].text {
                        NavigationLink { MessagesView(id: id, title: row["name"].text ?? "会话") } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                Text(row["name"].text ?? "会话").font(.system(size: 17, weight: .semibold))
                                if let text = row["lastText"].text, !text.isEmpty { Text(text).font(.system(size: 14)).foregroundStyle(.secondary).lineLimit(2) }
                                if let count = row["unreadCount"].int, count > 0 { Text("\(count) 条未读").font(.system(size: 13)).foregroundStyle(Palette.green) }
                            }
                        }
                    }
                }
            } else if error.isEmpty { ProgressView("正在读取会话…") }
            if !error.isEmpty { Failure(message: error); Button("重新读取") { Task { await load() } } }
        }.navigationTitle("信息").refreshable { await load() }
            .task(id: phase) { guard phase == .active else { return }; while !Task.isCancelled { await load(); do { try await Task.sleep(nanoseconds: 5_000_000_000) } catch { return } } }
    }
    private func load() async { do { let r = try await model.read("/social/conversations"); rows = try r["items"].requiredRows(idKey: "conversationId"); error = "" } catch is CancellationError {} catch { self.error = error.localizedDescription } }
}

struct MessagesView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.scenePhase) private var phase
    let id: String
    let title: String
    @State private var rows: [JSON] = []
    @State private var error = ""
    @State private var loaded = false
    @State private var nextCursor: Int?
    @State private var historyMode = false
    var body: some View {
        ScrollViewReader { proxy in
            List {
                if nextCursor != nil { Button("加载更早消息") { Task { await older() } } }
                if !loaded && error.isEmpty { ProgressView("正在读取消息…") }
                if loaded && rows.isEmpty { Text("暂无消息") }
                if !error.isEmpty { Failure(message: error) }
                ForEach(rows, id: \.identity) { row in
                    VStack(alignment: .leading, spacing: 8) {
                        Text(row["senderName"].text ?? row["name"].text ?? "队友").font(.system(size: 14, weight: .semibold)).foregroundStyle(Palette.green)
                        if row["recalledAt"].text != nil { Text("消息已撤回").foregroundStyle(.secondary) }
                        else {
                            Text(row["text"].text ?? "").font(.system(size: 16)).textSelection(.enabled)
                            ForEach(Array((row["attachments"].rows ?? []).enumerated()), id: \.offset) { _, a in Text("附件：" + (a["originalName"].text ?? "待确认")).font(.system(size: 14)).foregroundStyle(.secondary) }
                        }
                        if let time = row["createdAt"].text { Text(displayTime(time) + " 北京时间").font(.system(size: 13)).foregroundStyle(.secondary) }
                    }.id(row["messageId"].text ?? "")
                }
                Text("本批先接通消息读取，发送与媒体预览正在迁移。").font(.system(size: 13)).foregroundStyle(.secondary)
            }
            .task(id: phase) {
                guard phase == .active else { return }
                var first = true
                while !Task.isCancelled {
                    if !historyMode { await load() }
                    if first { if let last = rows.last?["messageId"].text { proxy.scrollTo(last, anchor: .bottom) }; first = false }
                    do { try await Task.sleep(nanoseconds: 5_000_000_000) } catch { return }
                }
            }
        }.navigationTitle(title).compactTitle()
            .toolbar { if historyMode { Button("回到最新") { historyMode = false; Task { await load() } } } }
    }
    private func load() async {
        do {
            let r = try await model.read("/social/conversations/\(try safeID(id))/messages")
            // Replace the current server window so recalls/hides do not survive a stale merge.
            rows = try r["items"].requiredRows(idKey: "messageId"); nextCursor = r["nextCursor"].int; loaded = true; error = ""
        } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
    private func older() async {
        guard let nextCursor else { return }
        historyMode = true
        do {
            let r = try await model.read("/social/conversations/\(try safeID(id))/messages", query: ["before": String(nextCursor)])
            let ids = Set(rows.compactMap { $0["messageId"].text }); rows = (try r["items"].requiredRows(idKey: "messageId")).filter { !ids.contains($0["messageId"].text ?? "") } + rows
            self.nextCursor = r["nextCursor"].int
        } catch { self.error = error.localizedDescription }
    }
}

struct DirectoryView: View {
    @EnvironmentObject private var model: AppModel
    @State private var rows: [JSON]?
    @State private var query = ""
    @State private var error = ""
    @State private var ownProfile: ContactProfile?
    @State private var ownOpen = false
    var body: some View {
        List {
            if let rows {
                if rows.isEmpty { Text("暂无联系人") }
                ForEach(rows.filter { query.isEmpty || ($0["name"].text ?? "").contains(query) || ($0["studentNo"].text ?? "").contains(query) }, id: \.identity) { row in
                    HStack {
                        VStack(alignment: .leading, spacing: 6) { Text(row["name"].text ?? "待确认").font(.system(size: 17, weight: .semibold)); Text("学号 " + (row["studentNo"].text ?? "待确认")).font(.system(size: 14)).foregroundStyle(.secondary) }
                        Spacer()
                        if let id = row["memberId"].text {
                            NavigationLink("资料") { ContactView(id: id, onSaved: updateProfile) }
                                .font(.system(size: 14)).foregroundStyle(contactIncomplete(row) ? Color.red : Color.blue)
                        }
                    }
                }
            } else if error.isEmpty { ProgressView("正在读取通讯录…") }
            if !error.isEmpty { Failure(message: error); Button("重试") { Task { await load() } } }
        }.navigationTitle("私聊").compactTitle().searchable(text: $query, prompt: "姓名、学号").task { await load() }.refreshable { await load() }
            .toolbar { Button("本人资料") { ownOpen = true }.foregroundStyle(ownProfile.map { $0.incomplete ? Color.red : Color.blue } ?? Color.secondary).accessibilityIdentifier(ownProfile.map { $0.incomplete ? "ownProfileIncomplete" : "ownProfileComplete" } ?? "ownProfileUnknown") }
            .navigationDestination(isPresented: $ownOpen) { if let id = model.member?.memberId { ContactView(id: id) { ownProfile = $0 } } }
            .onChange(of: ownOpen) { _, open in if !open { Task { await loadOwn() } } }
    }
    private func load() async { do { rows = try await model.read("/social/directory")["members"].requiredRows(idKey: "memberId"); error = "" } catch { self.error = error.localizedDescription }; await loadOwn() }
    private func loadOwn() async {
        guard let id = model.member?.memberId else { return }
        do { ownProfile = try await model.read("/social/directory/\(try safeID(id))").decode(ContactResponse.self).member }
        catch { ownProfile = nil; self.error = "本人资料读取失败：" + error.localizedDescription }
    }
    private func contactIncomplete(_ row: JSON) -> Bool { (row["phone"].text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || (row["address"].text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    private func updateProfile(_ profile: ContactProfile) {
        if profile.memberId == model.member?.memberId { ownProfile = profile }
        if let data = try? JSONEncoder().encode(profile), let updated = try? JSONDecoder().decode(JSON.self, from: data) {
            rows = rows?.map { $0["memberId"].text == profile.memberId ? updated : $0 }
        }
    }
}

struct ActivitiesView: View {
    @EnvironmentObject private var model: AppModel
    @State private var rows: [JSON]?
    @State private var cursor: String?
    @State private var error = ""
    @State private var loading = false
    var body: some View {
        List {
            if let rows {
                if rows.isEmpty { Text("暂无活动") }
                ForEach(rows, id: \.identity) { a in
                    VStack(alignment: .leading, spacing: 8) {
                        Text(a["title"].text ?? "待确认").font(.system(size: 22, design: .serif))
                        Text((a["startDate"].text ?? "待确认") + " — " + (a["endDate"].text ?? "待确认")).font(.system(size: 14))
                        Text(a["location"].text ?? "地点待确认").font(.system(size: 16))
                        if let description = a["description"].text { Text(description).font(.system(size: 14)) }
                    }.padding(.vertical, 8)
                }
                if cursor != nil { Button("查看更多") { Task { await load(more: true) } }.disabled(loading) }
            } else if error.isEmpty { ProgressView("正在读取活动…") }
            if !error.isEmpty { Failure(message: error); Button("重试") { Task { await load() } } }
        }.navigationTitle("活动").task { await load() }.refreshable { await load() }
    }
    private func load(more: Bool = false) async {
        guard !loading else { return }; loading = true; defer { loading = false }
        do {
            let r = try await model.read("/activities", query: more ? ["cursor": cursor ?? ""] : [:])
            let fresh = try r["items"].requiredRows(idKey: "activityId")
            if more { let seen = Set((rows ?? []).map(\.identity)); rows = (rows ?? []) + fresh.filter { !seen.contains($0.identity) } }
            else { rows = fresh }
            cursor = r["nextCursor"].text; error = ""
        } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
}

struct ArchiveView: View {
    @EnvironmentObject private var model: AppModel
    @State private var rows: [JSON]?
    @State private var page = 1
    @State private var total: Double?
    @State private var error = ""
    @State private var range = ""
    @State private var loadRevision = 0
    var body: some View {
        List {
            if !range.isEmpty { Text(range).font(.system(size: 14)); Text("只读 · 每页20条").font(.system(size: 13)) }
            if let rows {
                if rows.isEmpty { Text("此范围暂无已归档作业") }
                ForEach(rows, id: \.identity) { a in
                    if let id = a["assignmentId"].text {
                        NavigationLink { AssignmentView(id: id) } label: { VStack(alignment: .leading, spacing: 6) { Text(a["title"].text ?? "作业").font(.system(size: 17)); Text((a["name"].text ?? "待确认") + " · " + (a["assignmentDate"].text ?? "待确认")).font(.system(size: 14)) } }
                    }
                }
                HStack { Button("上一页") { page -= 1 }.disabled(page <= 1); Spacer(); Text("第\(page)页"); Spacer(); Button("下一页") { page += 1 }.disabled(Double(page * 20) >= (total ?? 0)) }
            } else if error.isEmpty { ProgressView("正在读取档案…") }
            if !error.isEmpty { Failure(message: error) }
        }.navigationTitle("作业档案").task(id: page) { await load() }.refreshable { await load() }
    }
    private func load() async {
        loadRevision += 1; let attempt = loadRevision, requestedPage = page
        do {
            let r = try await model.read("/assignments", query: ["range": "30", "page": String(requestedPage), "pageSize": "20"])
            guard attempt == loadRevision, requestedPage == page else { return }
            rows = try r["items"].requiredRows(idKey: "assignmentId"); total = r["total"].number
            range = (r["startDate"].text ?? "待确认") + " 至 " + (r["endDate"].text ?? "待确认"); error = ""
        } catch is CancellationError {} catch { if attempt == loadRevision { self.error = error.localizedDescription } }
    }
}

struct AssignmentView: View {
    @EnvironmentObject private var model: AppModel
    let id: String
    @State private var value: JSON?
    @State private var error = ""
    var body: some View {
        List {
            if let value {
                Text(value["title"].text ?? "作业详情").font(.system(size: 24, design: .serif))
                Text((value["name"].text ?? "待确认") + " · 学号 " + (value["studentNo"].text ?? "待确认"))
                Text("作业日期：" + (value["assignmentDate"].text ?? "待确认"))
                Text("提交时间：" + displayTime(value["submittedAt"].text) + " 北京时间").font(.system(size: 14))
                ForEach(Array((value["attachments"].rows ?? []).enumerated()), id: \.offset) { _, a in
                    VStack(alignment: .leading, spacing: 6) { Text(a["originalName"].text ?? "附件"); Text(a["status"].text == "archived" ? "服务器已归档" : "归档待确认").font(.system(size: 14)).foregroundStyle(.secondary) }
                }
                SourceLine(time: "归档原始记录 · 只读")
            } else if error.isEmpty { ProgressView("正在读取详情…") }
            if !error.isEmpty { Failure(message: error) }
        }.navigationTitle("作业详情").compactTitle().task { do { value = try await model.read("/assignments/\(try safeID(id))") } catch { self.error = error.localizedDescription } }
    }
}
