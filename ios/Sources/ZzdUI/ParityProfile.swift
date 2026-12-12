#if os(iOS)
  import SwiftUI
  import UIKit
  import ZzdCore

  struct ParityContactPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @Environment(\.openURL) var openURL
    let id: String
    @State private var response: ContactResponse?
    @State private var phone = ""
    @State private var address = ""
    @State private var editing = false
    @State private var busy = false
    @State private var error = ""
    @State private var message = ""
    @State private var request = RequestIdentity()
    @State private var blocked = false
    @State private var confirmBlock = false
    var body: some View {
      OaPage(
        title: id == model.member?.memberId ? "个人资料" : "队友资料",
        actions: { ContactExportButton().font(.system(size: 16)) }
      ) {
        ScrollView {
          VStack(spacing: 16) {
            if let r = response {
              OaCard {
                HStack(spacing: 14) {
                  OaAvatar(name: r.member.name, number: r.member.studentNo, size: 52)
                  VStack(alignment: .leading, spacing: 6) {
                    Text(r.member.name).font(.system(size: 24, weight: .semibold))
                    Text("学号：" + r.member.studentNo).font(.system(size: 14))
                  }
                }
                Text("职务：" + (r.member.title?.isEmpty == false ? r.member.title! : "未填写"))
                Text(r.member.active ? "账号已启用" : "账号已停用").font(.system(size: 14)).foregroundStyle(
                  Oa.sub)
              }
              OaCard(title: "联系方式") {
                if editing {
                  OaField(label: "电话", text: $phone).keyboardType(.phonePad)
                    .accessibilityIdentifier("contactPhone")
                  OaField(label: "地址", text: $address, lines: 3).accessibilityIdentifier(
                    "contactAddress")
                  OaButton(busy ? "保存中…" : "保存", solid: true, enabled: !busy) {
                    Task { await save() }
                  }.accessibilityIdentifier("contactSave")
                  OaButton("取消", enabled: !busy) { editing = false }
                } else {
                  Text("电话：" + (r.member.phone?.isEmpty == false ? r.member.phone! : "未填写"))
                  Text("地址：" + (r.member.address?.isEmpty == false ? r.member.address! : "未填写"))
                  if r.member.incomplete {
                    Text("电话或地址尚未填写完整").font(.system(size: 14)).foregroundStyle(.red)
                  }
                  if r.canEdit {
                    OaButton("编辑联系方式") {
                      phone = r.member.phone ?? ""
                      address = r.member.address ?? ""
                      editing = true
                      message = ""
                    }.accessibilityIdentifier("contactEdit")
                  }
                  if let phone = r.member.phone, !phone.isEmpty {
                    OaButton("拨打电话") {
                      var c = URLComponents()
                      c.scheme = "tel"
                      c.path = phone.filter { $0.isNumber || $0 == "+" }
                      if let url = c.url { openURL(url) }
                    }
                  }
                  if id != model.member?.memberId, r.member.active {
                    OaButton("发消息", solid: true, enabled: !busy && !blocked) { Task { await openChat() } }
                    OaButton(blocked ? "解除屏蔽" : "屏蔽成员",enabled:!busy && !model.isDemo){confirmBlock=true}
                  }
                }
              }
            } else if error.isEmpty {
              ProgressView("正在读取资料…")
            }
            if !message.isEmpty { Text(message).foregroundStyle(Oa.blue) }
            OaError(error: error) { Task { await load() } }
          }.padding(16)
        }
      }.task { await load() }.alert(blocked ? "解除屏蔽？" : "屏蔽这个成员？",isPresented:$confirmBlock){
        Button(blocked ? "解除" : "屏蔽",role:.destructive){Task{await setBlock()}}
        Button("取消",role:.cancel){}
      }message:{Text("屏蔽后不再显示对方的聊天消息、引用和附件，双方不能继续私聊；可随时解除。")}
    }
    private func load() async {
      do {
        response = try await model.read("/social/directory/\(try safeID(id))").decode(
          ContactResponse.self)
        if !model.isDemo,id != model.member?.memberId {
          let safety=try await model.read("/social/safety")
          blocked=(safety["blocks"].rows ?? []).contains{$0.s("memberId")==id}
        }
        error = ""
      } catch { self.error = error.localizedDescription }
    }
    private func save() async {
      guard let r = response, r.canEdit, !busy else { return }
      busy = true
      defer { busy = false }
      do {
        var edit = ContactEdit(requestID: "", profile: r.member, phone: phone, address: address)
        try edit.validate()
        let key = request.key(for: edit.body.fingerprint)
        edit = ContactEdit(requestID: key, profile: r.member, phone: phone, address: address)
        _ = try await model.read(
          "/social/directory/\(try safeID(id))", method: "PATCH", body: edit.body)
        await load()
        editing = false
        message = "联系方式已保存"
      } catch { self.error = error.localizedDescription }
    }
    private func setBlock()async{
      busy=true;defer{busy=false};do{_=try await model.read("/social/safety/blocks",method:"POST",body:.object(["clientRequestId":.string(UUID().uuidString),"memberId":.string(id),"blocked":.bool(!blocked)]));blocked.toggle();message=blocked ? "已屏蔽" : "已解除屏蔽";error=""}catch{self.error=error.localizedDescription}
    }
    private func openChat() async {
      guard !busy else { return }
      busy = true
      defer { busy = false }
      do {
        let r = try await model.read(
          "/social/conversations", method: "POST",
          body: .body(["clientRequestId": UUID().uuidString, "memberId": try safeID(id)]))
        router.push(.chat, r.s("conversationId"), response?.member.name ?? "私聊")
      } catch { self.error = error.localizedDescription }
    }
  }
  struct OaMenuRow: View {
    let title: String
    let icon: String
    var status = ""
    var statusColor = Oa.sub
    var action: () -> Void
    var body: some View {
      Button(action: action) {
        HStack(spacing: 14) {
          Image(systemName: icon).font(.system(size: 23)).foregroundStyle(Oa.blue).frame(width: 26)
          Text(title).font(.system(size: 17)).foregroundStyle(Oa.text)
          Spacer(minLength: 8)
          if !status.isEmpty { Text(status).font(.system(size: 14)).foregroundStyle(statusColor) }
          Image(systemName: "chevron.right").font(.system(size: 15)).foregroundStyle(Oa.sub)
        }.padding(.horizontal, 16).frame(minHeight: 58).contentShape(Rectangle())
      }.buttonStyle(.plain).accessibilityIdentifier("menu-" + title)
    }
  }
  struct OaWebsiteButton: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.openURL) var openURL
    @State private var busy = false
    @State private var error = ""
    var body: some View {
      Button(busy ? "认证中…" : "网页版") { Task { await open() } }.font(.system(size: 16))
        .disabled(busy).alert("无法打开网站", isPresented: Binding(get: { !error.isEmpty }, set: { if !$0 { error = "" } })) { Button("确定") { error = "" } } message: { Text(error) }
    }
    private func open() async {
      guard !busy else { return }; busy = true; defer { busy = false }
      do {
        if model.reviewEnvironment { error="独立测试资料在 App 内访问，网页版使用正式团队账号。";return }
        if model.isDemo { openURL(URL(string: "https://zzd.goodsilk.cn/?demo=1")!); return }
        let r = try await model.read("/auth/web-handoff", method: "POST")
        guard let c = URLComponents(string: r.s("url")), c.scheme == "https", c.host == "zzd.goodsilk.cn", c.port == nil, c.user == nil, c.password == nil, c.path == "/open-from-oa", c.query == nil, c.fragment?.hasPrefix("ticket=") == true, let url = c.url else { throw ClientError.invalidResponse }
        openURL(url)
      } catch { self.error = error.localizedDescription }
    }
  }
  struct ParityProfilePage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @Environment(\.dismiss) var dismiss
    let member: Member
    @State private var profile: ContactProfile?
    @State private var error = ""
    @State private var confirmLogout = false
    private var version: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "待确认" }
    var body: some View {
      OaPage(title: "我的", root: true, actions: { EmptyView() }) {
        ScrollView {
          VStack(spacing: 16) {
            Button { router.push(.contact, member.memberId) } label: {
              HStack(spacing: 16) {
                OaAvatar(name: member.name, number: member.studentNo, size: 58)
                VStack(alignment: .leading, spacing: 6) {
                  Text(member.name).font(.system(size: 22, weight: .semibold)).foregroundStyle(Oa.text)
                  Text(!error.isEmpty ? "个人资料读取失败" : profile == nil ? "个人资料读取中…" : profile!.incomplete ? "个人资料待完善" : "个人资料")
                    .font(.system(size: 14)).foregroundStyle(profile?.incomplete == true ? Color.red : Oa.sub)
                }
                Spacer(minLength: 6)
                Image(systemName: "chevron.right").foregroundStyle(Oa.sub)
              }.padding(18).frame(maxWidth: .infinity, alignment: .leading).background(.white, in: RoundedRectangle(cornerRadius: 16))
            }.buttonStyle(.plain).accessibilityIdentifier("profile-personal")
            if !error.isEmpty { OaError(error: error) { Task { await load() } } }
            VStack(spacing: 0) {
              OaMenuRow(title: "作业档案", icon: "doc.text") { router.push(.archive) }
              Divider().padding(.leading, 56)
              OaMenuRow(title: "我的乐捐", icon: "heart") { router.push(.ledger) }
              Divider().padding(.leading, 56)
              OaMenuRow(title: "AI 记忆", icon: "brain") { router.push(.memory, member.memberId) }.disabled(model.isDemo)
            }.background(.white, in: RoundedRectangle(cornerRadius: 16))
            VStack(spacing: 0) {
              OaMenuRow(title: "通知设置", icon: "bell", status: "前台提醒") { router.push(.notificationSettings) }
              Divider().padding(.leading, 56)
              OaMenuRow(title: "内容与安全", icon: "hand.raised") { router.push(.contentSafety) }.disabled(model.isDemo)
              Divider().padding(.leading, 56)
              OaMenuRow(title: "关于与更新", icon: "info.circle", status: "v" + version) { router.push(.version) }
            }.background(.white, in: RoundedRectangle(cornerRadius: 16))
            Button(model.isDemo ? "退出演示" : "退出登录") { if model.isDemo { dismiss() } else { confirmLogout = true } }
              .font(.system(size: 17)).frame(maxWidth: .infinity, minHeight: 52).background(.white, in: RoundedRectangle(cornerRadius: 16)).buttonStyle(.plain).foregroundStyle(Oa.blue)
            #if DEBUG
              if ProcessInfo.processInfo.arguments.contains("--synthetic-ui") { Button("页面验收清单") { router.push(.audit) }.font(.system(size: 14)) }
            #endif
          }.padding(.horizontal, 16).padding(.vertical, 14)
        }
      }.task(id: router.tab) { if router.tab == 4 { await load() } }
        .onChange(of: router.path.isEmpty) { _, empty in if empty && router.tab == 4 { Task { await load() } } }
        .alert("退出登录", isPresented: $confirmLogout) { Button("退出登录", role: .destructive) { Task { await model.logout() } }; Button("取消", role: .cancel) {} }
    }
    private func load() async {
      do { profile = try await model.read("/social/directory/\(try safeID(member.memberId))").decode(ContactResponse.self).member; error = "" }
      catch { self.error = error.localizedDescription }
    }
  }
  struct ParityNotificationSettings: View {
    @Environment(\.openURL) var openURL
    var body: some View {
      OaPage(title: "通知设置", actions: { EmptyView() }) {
        ScrollView { VStack(spacing: 16) {
          OaCard(title: "消息提醒") {
            Text("当前使用前台刷新消息")
            Text("此自用签名版本尚未启用APNs锁屏远程推送。").font(.system(size: 14)).foregroundStyle(Oa.sub)
            OaButton("系统通知设置") { if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) } }
          }
        }.padding(16) }
      }
    }
  }
  struct ParityVersionPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @State private var notes = false
    @State private var diagnostic = false
    private var version: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "待确认" }
    var body: some View {
      OaPage(title: "关于与更新", actions: { EmptyView() }) {
        ScrollView { VStack(spacing: 16) {
          OaCard(title: "自在队") {
            Text("当前版本 iOS v" + version)
            OaButton("安装与更新") { notes = true }
            OaButton("版本说明") { router.push(.versionNotes) }
            if notes {
              Text("商店版本通过 App Store 更新；本机测试版由 Mac 构建并覆盖安装。").font(.system(size: 14)).foregroundStyle(Oa.sub)
            }
            Link("隐私政策", destination: URL(string: "https://zzd.goodsilk.cn/app-info/privacy.html")!)
            Link("帮助与支持", destination: URL(string: "https://zzd.goodsilk.cn/app-info/support.html")!)
          }
          OaCard {
            DisclosureGroup("诊断信息", isExpanded: $diagnostic) {
              VStack(alignment: .leading, spacing: 10) {
                Text(model.isDemo ? "资料来源：合成演示" : "资料来源：自在队共用后台")
                Text("作业上传：" + (router.caps.yes("upload") ? "已接通" : "待读取"))
                Text("会话与通讯录：" + (router.caps.yes("messages") ? "已接通" : "待读取"))
                Text("活动：" + (router.caps.yes("activities") ? "已接通" : "待读取"))
                Text("乐捐账本：" + (router.caps.yes("ledger") ? "已接通" : "待读取"))
                Text("文件保存在本机不代表已正式提交。")
              }.font(.system(size: 14)).foregroundStyle(Oa.sub).padding(.top, 8)
            }
          }
        }.padding(16) }
      }
    }
  }

  struct ParityVersionNotesPage: View {
    @State private var catalog: ReleaseNotesCatalog?
    @State private var error = ""
    @State private var platform = 0
    private var version: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "" }
    private var build: Int { Int(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "") ?? 0 }
    var body: some View {
      OaPage(title: "版本说明", actions: {
        if let catalog {
          Text("第 \(catalog.updateCount) 次更新").font(.system(size: 14)).foregroundStyle(Oa.blue)
        }
      }) {
        ScrollView {
          LazyVStack(alignment: .leading, spacing: 16) {
            Text("当前版本 iOS v\(version)（\(build)）").font(.system(size: 20, weight: .semibold))
            if let catalog {
              Text("APK历史 \(catalog.android.count) 版 · iOS更新 \(catalog.ios.count) 版")
                .font(.system(size: 14)).foregroundStyle(Oa.sub)
              Text("继承APK历史，iOS更新继续累计；首个记录版本为起点。")
                .font(.system(size: 14)).foregroundStyle(Oa.sub)
              Picker("更新平台", selection: $platform) {
                Text("全部").tag(0)
                Text("iOS").tag(1)
                Text("APK").tag(2)
              }.pickerStyle(.segmented).accessibilityIdentifier("release-platform")
              if platform != 2 {
                Text("iOS更新").font(.system(size: 20, weight: .semibold))
                ForEach(catalog.ios) { entry in releaseCard(entry, platform: "iOS") }
              }
              if platform != 1 {
                Text("APK更新历史").font(.system(size: 20, weight: .semibold))
                ForEach(catalog.android) { entry in releaseCard(entry, platform: "APK") }
              }
              Text("资料来源：APK共用发布记录与iOS发布记录，随安装包保存。")
                .font(.system(size: 14)).foregroundStyle(Oa.sub)
            } else if error.isEmpty {
              ProgressView("正在读取版本说明…")
            }
            OaError(error: error)
          }.padding(16)
        }
      }.task {
        do {
          guard let android = Bundle.main.url(forResource: "android", withExtension: "json"),
                let ios = Bundle.main.url(forResource: "ios", withExtension: "json") else {
            throw ClientError.notReady("安装包缺少完整版本说明，请重新安装")
          }
          catalog = try ReleaseNotesCatalog(android: Data(contentsOf: android), ios: Data(contentsOf: ios),
                                            installedVersion: version, installedBuild: build)
        } catch { self.error = error.localizedDescription }
      }
    }
    private func releaseCard(_ entry: ReleaseNote, platform: String) -> some View {
      OaCard(title: "\(platform) v\(entry.versionName) · \(entry.date)") {
        ForEach(Array(entry.notes.enumerated()), id: \.offset) { _, note in
          Text("• " + note).font(.system(size: 15)).fixedSize(horizontal: false, vertical: true)
        }
      }.accessibilityIdentifier("release-\(platform)-\(entry.versionCode)")
    }
  }

#endif
