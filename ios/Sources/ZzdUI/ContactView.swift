import SwiftUI
import UniformTypeIdentifiers
import ZzdCore

struct ContactView: View {
    @EnvironmentObject private var model: AppModel
    let id: String
    var onSaved: (ContactProfile) -> Void = { _ in }
    @State private var response: ContactResponse?
    @State private var phone = ""
    @State private var address = ""
    @State private var editing = false
    @State private var busy = false
    @State private var error = ""
    @State private var message = ""
    @State private var requestID = UUID().uuidString.lowercased()
    @State private var loadRevision = 0
    var body: some View {
        List {
            if let response {
                let p = response.member
                Section {
                    Text(p.name).font(.system(size: 26, design: .serif))
                    Text("学号：" + p.studentNo)
                    Text("职务：" + (p.title?.isEmpty == false ? p.title! : "未填写"))
                    Text(p.active ? "账号已启用" : "账号已停用").font(.system(size: 14)).foregroundStyle(.secondary)
                }
                Section("联系方式") {
                    if editing {
                        TextField("电话", text: $phone).accessibilityIdentifier("contactPhone")
                        TextField("地址", text: $address, axis: .vertical).lineLimit(2...5).accessibilityIdentifier("contactAddress")
                        Button("保存") { Task { await save() } }.disabled(busy).accessibilityIdentifier("contactSave")
                        Button("取消") { editing = false }.disabled(busy)
                    } else {
                        Text("电话：" + (p.phone?.isEmpty == false ? p.phone! : "未填写"))
                        Text("地址：" + (p.address?.isEmpty == false ? p.address! : "未填写"))
                        if p.incomplete { Text("电话或地址尚未填写完整").font(.system(size: 14)).foregroundStyle(.red) }
                        if response.canEdit { Button("编辑联系方式") { phone = p.phone ?? ""; address = p.address ?? ""; editing = true; requestID = UUID().uuidString.lowercased(); message = "" }.accessibilityIdentifier("contactEdit") }
                    }
                }.disabled(busy)
                SourceLine(time: "当前成员资料 · 编辑权限由服务器校验")
            } else if error.isEmpty { ProgressView("正在读取资料…") }
            if busy { ProgressView("正在保存…") }
            if !message.isEmpty { Text(message).foregroundStyle(Palette.green) }
            if !error.isEmpty { Failure(message: error); Button("重新读取") { Task { await load() } } }
        }.navigationTitle(id == model.member?.memberId ? "个人资料" : "队友资料").compactTitle()
            .toolbar { ContactExportButton() }
            .task(id: id) { response = nil; editing = false; await load() }
            .onChange(of: phone) { _, _ in if !busy { requestID = UUID().uuidString.lowercased() } }
            .onChange(of: address) { _, _ in if !busy { requestID = UUID().uuidString.lowercased() } }
    }
    private func load() async {
        loadRevision += 1; let attempt = loadRevision, target = id; error = ""
        do { let fresh = try await model.read("/social/directory/\(try safeID(target))").decode(ContactResponse.self); guard attempt == loadRevision, target == id else { return }; response = fresh }
        catch is CancellationError {} catch { if attempt == loadRevision { self.error = error.localizedDescription } }
    }
    private func save() async {
        guard let response, response.canEdit, !busy else { return }
        guard phone.count <= 40, address.count <= 1500 else { error = "电话最多40字，地址最多1500字"; return }
        busy = true; error = ""; defer { busy = false }
        let edit = ContactEdit(requestID: requestID, profile: response.member, phone: phone, address: address)
        do {
            try edit.validate()
            let result = try await model.read("/social/directory/\(try safeID(id))", method: "PATCH", body: edit.body)
            let profile = try result["member"].decode(ContactProfile.self)
            onSaved(profile); editing = false; message = "联系方式已保存"
            await load()
        } catch { self.error = error.localizedDescription }
    }
}

struct ExcelDocument: FileDocument {
    static var readableContentTypes: [UTType] { [UTType(filenameExtension: "xlsx") ?? .data] }
    var data: Data
    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: data) }
}
struct ContactExportButton: View {
    @EnvironmentObject private var model: AppModel
    @State private var document: ExcelDocument?
    @State private var name = "队友资料.xlsx"
    @State private var exporting = false
    @State private var busy = false
    @State private var error = ""
    var body: some View {
        Button(busy ? "导出中…" : "全部导出") { Task {
            busy = true; defer { busy = false }
            do {
                let r = try await model.read("/social/directory/export")
                guard r["contentType"].text == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", let encoded = r["base64"].text, let data = Data(base64Encoded: encoded), (100...5_242_880).contains(data.count), data.prefix(2) == Data([80, 75]) else { throw ClientError.invalidResponse }
                name = String((r["fileName"].text ?? "队友资料.xlsx").split(whereSeparator: { $0 == "/" || $0 == "\\" }).last ?? "队友资料.xlsx")
                document = ExcelDocument(data: data); exporting = true
            } catch { self.error = error.localizedDescription }
        } }.disabled(busy || model.isDemo)
            .fileExporter(isPresented: $exporting, document: document, contentType: UTType(filenameExtension: "xlsx") ?? .data, defaultFilename: name) { result in document = nil; if case .failure(let e) = result, (e as NSError).code != NSUserCancelledError { error = e.localizedDescription } }
            .alert("导出失败", isPresented: Binding(get: { !error.isEmpty }, set: { if !$0 { error = "" } })) { Button("知道了") { error = "" } } message: { Text(error) }
    }
}
