#if os(iOS)
import SwiftUI
import ZzdCore

/// The restricted session mounts only this page; ordinary pages are never constructed.
struct ParityForcedPasswordPage: View {
  @EnvironmentObject var model: AppModel
  @State private var password = ""
  @State private var confirmation = ""
  @State private var busy = false
  @State private var error = ""
  private var valid: Bool {
    (6...128).contains(password.count) && password != "2026" && password == confirmation
  }
  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 18) {
        Text("请修改默认密码").font(.system(size: 26, weight: .semibold))
        Text("为保护账号，请设置 6–128 位新密码，不能使用默认密码 2026。完成后可进入自在队。")
          .font(.system(size: 16)).foregroundStyle(Oa.sub)
        SecureField("新密码", text: $password).textContentType(.newPassword)
          .textInputAutocapitalization(.never).autocorrectionDisabled()
          .padding(14).background(.white, in: RoundedRectangle(cornerRadius: 10))
          .accessibilityIdentifier("newPassword")
        SecureField("确认新密码", text: $confirmation).textContentType(.newPassword)
          .textInputAutocapitalization(.never).autocorrectionDisabled()
          .padding(14).background(.white, in: RoundedRectangle(cornerRadius: 10))
          .accessibilityIdentifier("confirmPassword")
        if !confirmation.isEmpty && password != confirmation {
          Failure(message: "两次输入的密码不一致")
        }
        if !error.isEmpty { Failure(message: error) }
        OaButton(busy ? "提交中" : "确认修改", solid: true, ink: busy ? .gray : Oa.blue,
          enabled: !busy && valid) { Task { await submit() } }
          .accessibilityIdentifier("changePassword")
        Button(busy ? "读取中" : "重新检查改密要求") { Task { await refreshRequirement() } }
          .disabled(busy || model.busy).frame(maxWidth: .infinity, minHeight: 44)
        Button("退出登录") { Task { await model.logout() } }.disabled(busy || model.busy)
          .frame(maxWidth: .infinity, minHeight: 44)
      }.padding(24)
    }.background(Oa.page).scrollDismissesKeyboard(.interactively)
  }
  private func refreshRequirement() async {
    guard !busy else { return }
    busy = true
    error = ""
    defer { busy = false }
    do {
      try await model.refreshIdentity()
      if model.passwordChangeRequired { error = "当前仍需修改默认密码" }
    } catch { self.error = error.localizedDescription }
  }
  private func submit() async {
    guard !busy && valid else { return }
    busy = true
    error = ""
    defer { busy = false }
    do {
      try await model.changePassword(newPassword: password, confirmPassword: confirmation)
      password = ""
      confirmation = ""
    } catch { self.error = error.localizedDescription }
  }
}
#endif
