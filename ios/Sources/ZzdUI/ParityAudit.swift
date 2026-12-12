#if DEBUG && os(iOS)
  import SwiftUI
  import ZzdCore

  struct ParityAuditPage: View {
    @EnvironmentObject var router: ParityRouter
    private let entries: [(String, PageRoute)] = [
      ("04 群聊消息", PageRoute(.chat, "synthetic-group", "自在队全员群 · 合成")),
      ("05 聊天信息", PageRoute(.chatInfo, "synthetic-group")),
      ("06 群公告", PageRoute(.announcement, "synthetic-group")),
      ("07 聊天搜索", PageRoute(.search, "synthetic-group", "自在队全员群 · 合成", "all")),
      ("09 转发选择", PageRoute(.forward, "synthetic-group", "", "[\"synthetic-message-1\"]")),
      ("10 收藏", PageRoute(.favorites, "synthetic-group")),
      ("10 消息编号", PageRoute(.code, "synthetic-group")),
      ("16 本人资料", PageRoute(.contact, "synthetic-ui-member")),
      ("16 队友资料", PageRoute(.contact, "synthetic-a")),
      ("22 草稿编辑", PageRoute(.submission, "steps", "", "{\"date\":\"2026-10-19\"}")),
      ("24 作业档案", PageRoute(.archive)),
      ("25 作业详情", PageRoute(.assignment, "synthetic-assignment")),
      ("26 请假", PageRoute(.leave)),
      ("27 出国", PageRoute(.travel)),
      ("29 我的群聊作业", PageRoute(.homework)),
      ("30 作业确认", PageRoute(.homeworkReview, "synthetic-asset")),
      ("31 我的乐捐", PageRoute(.ledger)),
      ("34 活动相册", PageRoute(.activityAlbum, "synthetic-activity")),
      ("35 活动介绍", PageRoute(.activityInfo, "synthetic-activity")),
      ("36 活动报名", PageRoute(.registration, "synthetic-activity")),
      ("37 报名名单", PageRoute(.roster, "synthetic-activity")),
      ("38 发布活动", PageRoute(.activityEditor)),
      ("40 上传活动照片", PageRoute(.activityUpload, "synthetic-activity")),
      ("43 本人AI记忆", PageRoute(.memory, "synthetic-ui-member")),
      ("44 管理群内记忆", PageRoute(.memory, "synthetic-a")),
      ("45 版本说明", PageRoute(.version)),
      ("49 群管理", PageRoute(.groupManage, "synthetic-club")),
    ]
    var body: some View {
      OaPage(title: "页面验收清单", actions: { EmptyView() }) {
        List {
          Text("仅合成数据 · 不连接正式服务器。独立交互模式通过各页面的真实控件进入。").font(.system(size: 14))
          ForEach(entries, id: \.0) { label, route in
            Button(label) { router.path.append(route) }.frame(minHeight: 44)
          }
        }
      }
    }
  }
#endif
