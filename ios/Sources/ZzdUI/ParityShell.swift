#if os(iOS)
  import SwiftUI
  import ZzdCore
  import UIKit

  enum Oa {
    static let blue = Color(hex: 0x1F4E8C), soft = Color(hex: 0xE8EEF7), page = Color(hex: 0xF6F7FA)
    static let text = Color(hex: 0x1C2333), sub = Color(hex: 0x626C80), line = Color(hex: 0xE3E7EE),
      bar = Color(hex: 0xEDEDED)
    static let ink = Color(hex: 0x173D32), cream = Color(hex: 0xF5F3EB),
      paper = Color(hex: 0xFFFEF9), muted = Color(hex: 0x55645B), amber = Color(hex: 0x8A5A2B)
  }
  extension Color {
    init(hex: UInt32) {
      self.init(
        red: Double((hex >> 16) & 255) / 255, green: Double((hex >> 8) & 255) / 255,
        blue: Double(hex & 255) / 255)
    }
  }
  enum PageKind: String, Hashable {
    case directory, financeForm, financeReceipt, financeExpense, chat, chatInfo, announcement, search, favorites, code, forward, contact, archive,
      assignment, submission, stepsPhotos, leave, travel, homework, homeworkReview, ledger, activityAlbum,
      activityInfo, registration, roster, activityEditor, activityPrompt, activityUpload,
      activityPhoto, media, memory, memoryAdmin, memoryEdit, version, versionNotes, notificationSettings, groupManage, contentSafety
    #if DEBUG
      case audit
    #endif
  }
  struct PageRoute: Hashable {
    var kind: PageKind
    var id = ""
    var title = ""
    var argument = ""
    init(_ kind: PageKind, _ id: String = "", _ title: String = "", _ argument: String = "") {
      self.kind = kind
      self.id = id
      self.title = title
      self.argument = argument
    }
    var json: JSON { (try? JSONDecoder().decode(JSON.self, from: Data(argument.utf8))) ?? .null }
  }
  @MainActor final class ParityRouter: ObservableObject {
    @Published var path: [PageRoute] = []
    @Published var tab = 0
    @Published var caps: JSON = .null
    @Published var catalog: JSON = .null
    @Published var dismissedMentions: [String: String] = [:]
    @Published var groupName = "自在队全员群"
    @Published var groupLocation: JSON = .null
    @Published var groupEntryRevision = 0
    var groupID: String { caps.s("assignmentGroupId") }
    var activeChatID: String? {
      if let page = path.last { return page.kind == .chat ? page.id : nil }
      return tab == 0 && !groupID.isEmpty ? groupID : nil
    }
    func push(_ kind: PageKind, _ id: String = "", _ title: String = "", _ argument: String = "") {
      path.append(PageRoute(kind, id, title, argument))
    }
    func back() {
      if !path.isEmpty { path.removeLast() }
    }
  }
  struct OaHeader<Actions: View>: View {
    let title: String
    var back: (() -> Void)?
    @ViewBuilder var actions: Actions
    var body: some View {
      Text(title).font(.system(size: 22, weight: .semibold)).lineLimit(1)
        .padding(.horizontal, 88).frame(maxWidth: .infinity).frame(height: 56)
        .overlay(alignment: .leading) {
          if let back {
            Button(action: back) {
              HStack(spacing: 2) {
                Image(systemName: "chevron.left")
                Text("返回")
              }.font(.system(size: 16)).frame(minWidth: 58, minHeight: 44)
            }.buttonStyle(.plain).padding(.leading, 10).accessibilityIdentifier("pageBack")
          }
        }
        .overlay(alignment: .trailing) { actions.padding(.trailing, 10) }
        .background(Oa.bar).foregroundStyle(Oa.text)

    }
  }
  struct OaPage<Content: View, Actions: View>: View {
    @EnvironmentObject var router: ParityRouter
    @EnvironmentObject var model: AppModel
    let title: String
    var root = false
    var background = Oa.page
    var backAction: (() -> Void)? = nil
    @ViewBuilder var actions: Actions
    @ViewBuilder var content: Content
    var body: some View {
      VStack(spacing: 0) {
        if model.reviewEnvironment && model.member != nil {
          Text("独立测试环境 · 仅含测试资料").font(.system(size:14)).frame(maxWidth:.infinity).padding(6).background(Oa.soft)
        }
        OaHeader(title: title, back: root ? nil : (backAction ?? { router.back() }), actions: { actions })
        content.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
      }.background(background).toolbar(.hidden, for: .navigationBar).navigationBarBackButtonHidden(
        true
      ).background(PopGestureBridge()).tint(Oa.blue)
    }
  }
  struct OaCard<Content: View>: View {
    var title = ""
    var color = Color.white
    @ViewBuilder var content: Content
    var body: some View {
      VStack(alignment: .leading, spacing: 10) {
        if !title.isEmpty { Text(title).font(.system(size: 18, weight: .semibold)) }
        content
      }.frame(maxWidth: .infinity, alignment: .leading).padding(18).background(
        color, in: RoundedRectangle(cornerRadius: 16))
    }
  }
  struct OaButton: View {
    let title: String
    var solid = false
    var ink = Oa.blue
    var enabled = true
    var action: () -> Void
    init(
      _ title: String, solid: Bool = false, ink: Color = Oa.blue, enabled: Bool = true,
      action: @escaping () -> Void
    ) {
      self.title = title
      self.solid = solid
      self.ink = ink
      self.enabled = enabled
      self.action = action
    }
    var body: some View {
      Button(action: action) {
        Text(title).font(.system(size: 16, weight: .medium)).frame(
          maxWidth: .infinity, minHeight: 48
        ).foregroundStyle(solid ? Color.white : ink).background(
          solid ? ink : Color.clear, in: RoundedRectangle(cornerRadius: 10)
        ).overlay(
          RoundedRectangle(cornerRadius: 10).stroke(solid ? .clear : ink.opacity(0.6), lineWidth: 1)
        )
      }.buttonStyle(.plain).disabled(!enabled).opacity(enabled ? 1 : 0.45)
    }
  }
  struct OaField: View {
    let label: String
    @Binding var text: String
    var lines = 1
    var body: some View {
      VStack(alignment: .leading, spacing: 5) {
        if !label.isEmpty { Text(label).font(.system(size: 13)).foregroundStyle(Oa.sub) }
        TextField(label, text: $text, axis: lines > 1 ? .vertical : .horizontal).font(
          .system(size: 16)
        ).lineLimit(lines...max(lines, lines == 1 ? 1 : 8)).textInputAutocapitalization(.never)
          .autocorrectionDisabled().padding(12).frame(minHeight: 48).background(
            .white, in: RoundedRectangle(cornerRadius: 10)
          ).overlay(RoundedRectangle(cornerRadius: 10).stroke(Oa.line, lineWidth: 1))
      }
    }
  }
  struct OaDateField: View {
    let label: String
    @Binding var value: String
    var body: some View {
      VStack(alignment: .leading, spacing: 4) {
        Text(label).font(.system(size: 13)).foregroundStyle(Oa.sub)
        DatePicker(
          label,
          selection: Binding(
            get: { DateFormat.parse(value) ?? Date() }, set: { value = DateFormat.day($0) }),
          displayedComponents: .date
        ).labelsHidden().environment(\.timeZone, TimeZone(secondsFromGMT: 0)!).environment(
          \.locale, Locale(identifier: "zh_CN")
        ).datePickerStyle(.compact).frame(maxWidth: .infinity, alignment: .leading)
      }.padding(10).background(.white, in: RoundedRectangle(cornerRadius: 10)).overlay(
        RoundedRectangle(cornerRadius: 10).stroke(Oa.line, lineWidth: 1))
    }
  }
  enum DateFormat {
    static var utcCalendar: Calendar {
      var c = Calendar(identifier: .gregorian)
      c.timeZone = TimeZone(secondsFromGMT: 0)!
      return c
    }
    static func formatter() -> DateFormatter {
      let f = DateFormatter()
      f.locale = Locale(identifier: "en_US_POSIX")
      f.timeZone = TimeZone(secondsFromGMT: 0)
      f.dateFormat = "yyyy-MM-dd"
      return f
    }
    static func parse(_ raw: String) -> Date? { formatter().date(from: raw) }
    static func day(_ date: Date) -> String { formatter().string(from: date) }
    static func shift(_ raw: String, _ days: Int) -> String {
      guard let d = parse(raw), let next = utcCalendar.date(byAdding: .day, value: days, to: d)
      else { return raw }
      return day(next)
    }
    static func display(_ raw: String) -> String {
      guard let d = parse(raw) else { return raw }
      let f = formatter()
      f.locale = Locale(identifier: "zh_CN")
      f.dateFormat = "M月d日 EEEE"
      return f.string(from: d)
    }
  }
  struct OaAvatar: View {
    let name: String
    var number = ""
    var size: CGFloat = 44
    var body: some View {
      ZStack(alignment: .topLeading) {
        RoundedRectangle(cornerRadius: 8).fill(Oa.blue)
        Text(String(name.suffix(2))).font(.system(size: 16, weight: .medium)).foregroundStyle(
          .white
        ).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom).padding(.bottom, 4)
        if !number.isEmpty {
          Text(number).font(.system(size: 12)).foregroundStyle(.white).padding(3)
        }
        if ["哆啦A梦", "自在DOT"].contains(name) {
          AsyncImage(url:URL(string:"https://zzd.goodsilk.cn/api/v1/dot/avatar")) { image in image.resizable().scaledToFill() } placeholder: { Text("哆").foregroundStyle(.white) }
            .frame(width:size,height:size).clipShape(RoundedRectangle(cornerRadius:8))
        }
      }.frame(width: size, height: size).accessibilityLabel("头像：" + name)
    }
  }
  struct OaRow: View {
    let title: String
    var value = ""
    var action: (() -> Void)?
    var body: some View {
      Button {
        action?()
      } label: {
        HStack {
          Text(title).font(.system(size: 16))
          Spacer()
          if !value.isEmpty { Text(value).font(.system(size: 14)).foregroundStyle(Oa.sub) }
          if action != nil {
            Image(systemName: "chevron.right").font(.system(size: 14)).foregroundStyle(Oa.sub)
          }
        }.foregroundStyle(Oa.text).padding(.horizontal, 16).frame(minHeight: 54).background(.white)
      }.buttonStyle(.plain).disabled(action == nil).accessibilityElement(children: .combine)
    }
  }
  struct OaError: View {
    let error: String
    var retry: (() -> Void)? = nil
    var body: some View {
      if !error.isEmpty {
        VStack(alignment: .leading, spacing: 8) {
          Failure(message: error)
          if let retry { Button("重新读取", action: retry).frame(minHeight: 44) }
        }.padding(.vertical, 6)
      }
    }
  }
  struct PopGestureBridge: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { UIViewController() }
    func updateUIViewController(_ c: UIViewController, context: Context) {
      DispatchQueue.main.async {
        c.navigationController?.interactivePopGestureRecognizer?.isEnabled =
          (c.navigationController?.viewControllers.count ?? 0) > 1
        c.navigationController?.interactivePopGestureRecognizer?.delegate = nil
      }
    }
  }
  struct ParityRoot: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.scenePhase) private var scenePhase
    @StateObject private var router = ParityRouter()
    @State private var error = ""
    private let labels = ["群聊", "财务", "学习", "活动", "我的"]
    private let icons = [
      "envelope", "banknote", "list.bullet.rectangle", "calendar", "person.crop.circle",
    ]
    private var synthetic: Bool {
      #if DEBUG
        ProcessInfo.processInfo.arguments.contains("--synthetic-ui")
      #else
        false
      #endif
    }
    var body: some View {
      VStack(spacing: 0) {
        if synthetic {
          Text("合成界面验收 · 不连接正式服务器").font(.system(size: 13)).frame(maxWidth: .infinity).padding(6)
            .background(.yellow.opacity(0.2))
        }
        if model.restoring {
          ProgressView("正在恢复登录…").frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if model.member != nil && model.passwordChangeRequired {
          ParityForcedPasswordPage()
        } else if let member = model.member, member.canManagePasswords == true {
          NavigationStack(path: $router.path) {
            ParityDirectoryPage(adminHome: true)
              .navigationDestination(for: PageRoute.self) { route in ParityRouteHost(route: route) }
          }.id(member.memberId)
        } else if let member = model.member {
          NavigationStack(path: $router.path) {
            VStack(spacing: 0) {
              ZStack {
                Group {
                  if !router.groupID.isEmpty {
                    ParityChatPage(
                      id: router.groupID, title: router.groupName, root: true,
                      locateID: router.groupLocation.s("messageId"),
                      locateQuery: router.groupLocation.s("query")
                    )
                    .id(router.groupID)
                  } else {
                    OaPage(title: "自在队全员群", root: true, actions: { EmptyView() }) {
                      if error.isEmpty {
                        ProgressView("正在读取群聊…")
                      } else {
                        OaError(error: error) { Task { await bootstrap() } }
                      }
                    }
                  }
                }.opacity(router.tab == 0 ? 1 : 0).allowsHitTesting(router.tab == 0)
                  .accessibilityHidden(router.tab != 0)
                ParityFinancePage().opacity(router.tab == 1 ? 1 : 0).allowsHitTesting(
                  router.tab == 1
                ).accessibilityHidden(router.tab != 1)
                ParityCheckinPage().opacity(router.tab == 2 ? 1 : 0).allowsHitTesting(
                  router.tab == 2
                ).accessibilityHidden(router.tab != 2)
                ParityActivitiesPage().opacity(router.tab == 3 ? 1 : 0).allowsHitTesting(
                  router.tab == 3
                ).accessibilityHidden(router.tab != 3)
                ParityProfilePage(member: member).opacity(router.tab == 4 ? 1 : 0).allowsHitTesting(
                  router.tab == 4
                ).accessibilityHidden(router.tab != 4)
              }.frame(maxWidth: .infinity, maxHeight: .infinity)
              HStack(spacing: 0) {
                ForEach(0..<5) { n in
                  Button {
                    UIApplication.shared.sendAction(
                      #selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
                    router.tab = n
                    if n == 0 {
                      router.groupLocation = .null
                      router.groupEntryRevision += 1
                    }
                  } label: {
                    VStack(spacing: 4) {
                      Image(systemName: icons[n]).font(.system(size: 23))
                      Text(labels[n]).font(.system(size: 13))
                    }.foregroundStyle(router.tab == n ? Oa.blue : Oa.sub).frame(
                      maxWidth: .infinity, minHeight: 56)
                  }.buttonStyle(.plain).accessibilityIdentifier("tab-\(n)")
                }
              }.background(Oa.bar)
            }.toolbar(.hidden, for: .navigationBar)
              .navigationDestination(for: PageRoute.self) { route in ParityRouteHost(route: route) }
          }.id(member.memberId)
            .task(id: member.memberId) { await bootstrap() }
        } else {
          ParityLoginPage()
        }
      }.task(id: "\(scenePhase)-\(model.member?.memberId ?? "")-\(model.passwordChangeRequired)") {
        if scenePhase == .active && !synthetic { await model.prepareVoiceShare() }
      }.task(id: "\(scenePhase)-\(model.member?.memberId ?? "")-\(router.groupID)") {
        if scenePhase == .active && !synthetic { openSharedRecording() }
      }.onChange(of: model.member?.memberId) { _, id in
        if id == nil {
          router.path = []
          router.caps = .null
          router.catalog = .null
          router.dismissedMentions = [:]
          router.groupLocation = .null
          router.tab = 0
        }
      }.environmentObject(router).preferredColorScheme(.light).font(.system(size: 16))
        .foregroundStyle(Oa.text).tint(Oa.blue).background(Oa.page)
    }
    private func openSharedRecording() {
      guard !model.isDemo, !model.passwordChangeRequired, let member = model.member,
        !router.groupID.isEmpty, let message = VoiceShareFiles.shared()?.takeSentRecording(
          memberId: member.memberId, conversationId: router.groupID, reviewEnvironment: model.reviewEnvironment)
      else { return }
      router.path = []
      router.tab = 0
      router.groupLocation = .body(["messageId": message.uuidString.lowercased()])
      router.groupEntryRevision += 1
    }
    private func bootstrap() async {
      guard model.member != nil, !model.passwordChangeRequired,
        model.member?.canManagePasswords != true else { return }
      router.path = []
      router.tab = 0
      router.dismissedMentions = [:]
      router.groupLocation = .null
      router.groupName = "自在队全员群"
      router.caps = .null
      router.catalog = .null
      do {
        router.caps = try await model.read("/mobile/capabilities")
        router.catalog = try await model.read("/catalog")
        let id = try safeID(router.groupID)
        let group = try await model.read("/social/groups/\(id)")
        router.groupName = group.s("name", "自在队全员群")
        error = ""
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
  }
  struct ParityRouteHost: View {
    let route: PageRoute
    var body: some View {
      Group {
        switch route.kind {
        case .chat:
          ParityChatPage(
            id: route.id, title: route.title, locateID: route.json.s("messageId", route.argument),
            locateQuery: route.json.s("query"))
        case .chatInfo, .announcement, .groupManage: ParityGroupPage(route: route)
        case .search, .favorites, .code, .forward: ParityChatToolsPage(route: route)
        case .contact: ParityContactPage(id: route.id)
        case .archive: ParityArchivePage()
        case .assignment: ParityAssignmentPage(id: route.id)
        case .submission: ParitySubmissionPage(route: route)
        case .stepsPhotos: ParityStepsPhotos(date: route.id, chooseOnOpen: route.argument == "choose")
        case .leave, .travel: ParityAbsencePage(travel: route.kind == .travel)
        case .homework, .homeworkReview: ParityHomeworkPage(route: route)
        case .directory: ParityDirectoryPage()
        case .financeForm:
          let target = route.id.split(separator: ":", maxSplits: 1)
          ParityFinanceForm(kind: target.first.map(String.init) ?? route.id,
            chargeDate: target.count == 2 ? String(target[1]) : nil)
        case .financeReceipt: ParityFinanceReceipt(initial:route.json)
        case .financeExpense:
          FinanceExpenseDetail(initial:route.json)
        case .ledger: ParityLedgerPage()
        case .activityAlbum, .activityInfo, .registration, .roster, .activityPhoto:
          ParityActivityDetailPage(route: route)
        case .activityEditor, .activityPrompt: ParityActivityEditorPage(route: route)
        case .activityUpload: ParityAlbumUploadPage(id: route.id, activity: route.json)
        case .media: ParityMediaPage(route: route)
        case .memory, .memoryAdmin, .memoryEdit: ParityMemoryPage(route: route)
        case .version: ParityVersionPage()
        case .versionNotes: ParityVersionNotesPage()
        case .notificationSettings: ParityNotificationSettings()
        case .contentSafety: ContentSafetyPage()
        #if DEBUG
          case .audit: ParityAuditPage()
        #endif
        }
      }.toolbar(.hidden, for: .navigationBar)
    }
  }
  struct ParityLoginPage: View {
    @EnvironmentObject var model: AppModel
    @State private var name = ""
    @State private var password = ""
    @State private var visible = false
    @State private var demo = false
    @State private var reviewEnvironment = false
    var body: some View {
      ScrollView {
        VStack(spacing: 14) {
          Text("自在").font(.system(size: 26, weight: .bold)).foregroundStyle(.white).frame(
            width: 84, height: 84
          ).background(Oa.blue, in: RoundedRectangle(cornerRadius: 22))
          Text("自在队").font(.system(size: 26, weight: .semibold))
          Text("每日积累 · 有迹可循").foregroundStyle(Oa.sub).padding(.bottom, 14)
          OaField(label: "姓名", text: $name).overlay(alignment: .bottomLeading) {
            if name.isEmpty {
              Text("通讯录中的完整姓名").font(.system(size: 13)).foregroundStyle(Oa.sub).padding(
                .leading, 12
              ).offset(y: 22)
            }
          }.padding(.bottom, 12)
          VStack(alignment: .leading, spacing: 5) {
            Text("密码").font(.system(size: 13)).foregroundStyle(Oa.sub)
            HStack {
              Group {
                if visible {
                  TextField("密码", text: $password)
                } else {
                  SecureField("密码", text: $password)
                }
              }.textContentType(.password)
              Button(visible ? "隐藏" : "显示") { visible.toggle() }
            }.padding(12).frame(minHeight: 48).background(
              .white, in: RoundedRectangle(cornerRadius: 10)
            ).overlay(RoundedRectangle(cornerRadius: 10).stroke(Oa.line))
          }
          OaError(error: model.error)
          OaButton(
            model.busy ? "正在连接…" : "登录自在队", solid: true,
            enabled: !model.busy && !name.trimmingCharacters(in: .whitespaces).isEmpty
              && !password.isEmpty
          ) {
            let p = password
            password = ""
            Task {
              await model.login(
                name: name.trimmingCharacters(in: .whitespacesAndNewlines), password: p, reviewEnvironment:reviewEnvironment)
            }
          }.padding(.top, 10)
          Text("使用通讯录中的姓名登录\n网站与 App 使用同一姓名和密码").font(.system(size: 14)).foregroundStyle(Oa.sub)
            .multilineTextAlignment(.center)
          HStack(spacing: 24) {
            Link("隐私政策", destination: URL(string: "https://zzd.goodsilk.cn/app-info/privacy.html")!)
            Link("帮助与支持", destination: URL(string: "https://zzd.goodsilk.cn/app-info/support.html")!)
          }.font(.system(size: 14)).foregroundStyle(Oa.blue).padding(.top, 4)
          DisclosureGroup("测试与审核") {
            Toggle("使用独立测试环境",isOn:$reviewEnvironment).font(.system(size:14)).accessibilityIdentifier("review-environment")
            Text("仅专用测试账号可登录，资料与正式团队完全隔离。正常成员请保持关闭。").font(.system(size:14)).foregroundStyle(Oa.sub)
          }.font(.system(size:14)).padding(.top,8)
          OaButton("查看界面演示") { demo = true }.padding(.top, 22)
          Text("演示不读取真实作业，不生成正式打卡或乐捐").font(.system(size: 13)).foregroundStyle(Oa.sub)
        }.padding(.horizontal, 32).padding(.vertical, 44)
      }.background(Oa.page).fullScreenCover(isPresented: $demo) { ProductDemoView() }
    }
  }
#endif
