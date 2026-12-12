import SwiftUI
import ZzdCore

public struct RootView: View {
  @StateObject private var model: AppModel
  private var synthetic: Bool {
    #if DEBUG
      ProcessInfo.processInfo.arguments.contains("--synthetic-ui")
    #else
      false
    #endif
  }
  public init() {
    #if DEBUG
      if ProcessInfo.processInfo.arguments.contains("--synthetic-ui")
        || ProcessInfo.processInfo.arguments.contains("--synthetic-login")
        || ProcessInfo.processInfo.arguments.contains("--markdown-ui")
        || ProcessInfo.processInfo.arguments.contains("--recall-ui")
        || ProcessInfo.processInfo.arguments.contains("--progress-ui")
        || ProcessInfo.processInfo.arguments.contains("--video-edition-ui")
        || ProcessInfo.processInfo.arguments.contains("--link-card-ui")
      {
        let api = APIClient(
          transport: SyntheticUITransport(
            loggedIn: !ProcessInfo.processInfo.arguments.contains("--synthetic-login")),
          vault: EmptyVault())
        _model = StateObject(
          wrappedValue: AppModel(api: api, downloader: SyntheticAssetDownloader()))
        return
      }
    #endif
    _model = StateObject(wrappedValue: AppModel())
  }
  public var body: some View {
    #if os(iOS)
      #if DEBUG
      if ProcessInfo.processInfo.arguments.contains("--homework-detail-ui") {
        HomeworkDetailFixture()
      } else if ProcessInfo.processInfo.arguments.contains("--album-ui") {
        AlbumFixture()
      } else if ProcessInfo.processInfo.arguments.contains("--daily-note-ui") {
        DailyNoteFixture()
      } else if ProcessInfo.processInfo.arguments.contains("--finance-receipt-ui") {
        FinanceReceiptFixture()
      } else if ProcessInfo.processInfo.arguments.contains("--steps-photo-ui") {
        StepsPhotoFixture()
      } else if ProcessInfo.processInfo.arguments.contains("--link-card-ui") {
        LinkCardFixture()
      } else if ProcessInfo.processInfo.arguments.contains("--video-edition-ui") {
        VideoDiaryFixture()
      } else if ProcessInfo.processInfo.arguments.contains("--progress-ui") {
        AssistantProgressFixture()
      } else if ProcessInfo.processInfo.arguments.contains("--recall-ui") {
        ChatRecallFixture()
      } else if ProcessInfo.processInfo.arguments.contains("--markdown-ui") {
        AssistantMarkdownFixture()
      } else {
        ParityRoot().environmentObject(model).task { await model.restore() }
      }
      #else
      ParityRoot().environmentObject(model).task { await model.restore() }
      #endif
    #else
      VStack(spacing: 0) {
        if synthetic {
          Text("合成界面验收 · 不连接正式服务器")
            .font(.system(size: 13)).frame(maxWidth: .infinity)
            .padding(6).background(Color.yellow.opacity(0.25))
        }
        Group {
          if model.restoring {
            ProgressView("正在恢复登录…")
          } else if let member = model.member {
            TabView {
              NavigationStack { ConversationsView() }.tabItem {
                Label("信息", systemImage: "bubble.left.and.bubble.right")
              }
              NavigationStack { DirectoryView() }.tabItem { Label("通讯录", systemImage: "person.2") }
              NavigationStack { CheckinView() }.tabItem {
                Label("打卡", systemImage: "checkmark.circle")
              }
              NavigationStack { ActivitiesView() }.tabItem { Label("活动", systemImage: "calendar") }
              NavigationStack { ProfileView(member: member) }.tabItem {
                Label("我的", systemImage: "person.crop.circle")
              }
            }.id(member.memberId)
          } else {
            LoginView()
          }
        }
      }
      .environmentObject(model).tint(Palette.green)
      .task { await model.restore() }
    #endif
  }
}
private struct LoginView: View {
  @EnvironmentObject private var model: AppModel
  @State private var name = ""
  @State private var password = ""
  var body: some View {
    NavigationStack {
      Form {
        Section {
          Text("自在队").font(.system(size: 32, design: .serif)).foregroundStyle(Palette.green)
          Text("一起成长，记录每一天").font(.system(size: 16))
        }
        Section("登录现有账号") {
          TextField("姓名或学号", text: $name).textContentType(.username).accessibilityIdentifier(
            "loginName")
          SecureField("密码", text: $password).textContentType(.password).accessibilityIdentifier(
            "password")
          Button("登录") {
            let value = password
            password = ""
            Task {
              await model.login(
                name: name.trimmingCharacters(in: .whitespacesAndNewlines), password: value)
            }
          }.disabled(
            model.busy || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
              || password.isEmpty
          ).accessibilityIdentifier("login")
          if model.busy { ProgressView("正在连接…") }
          if !model.error.isEmpty { Failure(message: model.error) }
        }
        Section {
          Text("iPhone 自用测试版 · 前台刷新消息").font(.system(size: 13))
          Text("连接现有自在队账号。登录密码不会保存到本机文件。").font(.system(size: 13)).foregroundStyle(.secondary)
        }
      }.formStyle(.grouped)
    }
  }
}

private struct ProfileView: View {
  @EnvironmentObject private var model: AppModel
  @Environment(\.openURL) private var openURL
  let member: Member
  @State private var error = ""
  @State private var opening = false
  var body: some View {
    List {
      Section {
        Text(member.name).font(.system(size: 26, design: .serif))
        Text("学号 " + member.studentNo)
        if member.isTest { Text("隔离测试账号").foregroundStyle(.orange) }
      }
      Section {
        NavigationLink("我的联系方式") { ContactView(id: member.memberId) }
        NavigationLink("我的作业档案") { ArchiveView() }
        Button("打开作业网站") {
          Task {
            guard !opening else { return }
            opening = true
            error = ""
            defer { opening = false }
            do {
              let r = try await model.read("/auth/web-handoff", method: "POST")
              guard let raw = r["url"].text, let u = URLComponents(string: raw),
                u.scheme == "https", u.host == "zzd.goodsilk.cn", u.port == nil, u.user == nil,
                u.password == nil, u.path == "/open-from-oa", u.query == nil,
                u.fragment?.hasPrefix("ticket=") == true, let url = u.url
              else { throw ClientError.invalidResponse }
              openURL(url)
            } catch { self.error = error.localizedDescription }
          }
        }.disabled(opening)
      }
      Section("测试版本") {
        Text("iOS 0.1.0 · 首批迁移").font(.system(size: 14))
        Text("免费本机签名需定期通过 Xcode 续签。锁屏远程消息提醒未启用。").font(.system(size: 14)).foregroundStyle(
          .secondary)
      }
      if !error.isEmpty { Failure(message: error) }
      Section {
        Button("退出登录", role: .destructive) { Task { await model.logout() } }.disabled(model.busy)
      }
    }.navigationTitle("我的")
  }
}
