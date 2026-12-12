#if os(iOS)
  import SwiftUI
  import UIKit
  import ZzdCore

  func activityDates(_ a: JSON) -> String {
    a.s("startDate").replacingOccurrences(of: "-", with: ".") + " — "
      + a.s("endDate").replacingOccurrences(of: "-", with: ".")
  }
  func activityStatus(_ a: JSON) -> String {
    ["cancelled": "已取消", "ended": "已结束", "ongoing": "进行中", "upcoming": "未开始"][a.s("status")]
      ?? (a.yes("cancelled") ? "已取消" : "未开始")
  }
  let activityTimeZone = TimeZone(identifier: "Asia/Shanghai")!

  private struct ActivityMap: Identifiable {
    let name: String
    let url: URL
    var id: String { name }

    @MainActor static func available(for address: String) -> [Self] {
      let candidates: [(String, String, [URLQueryItem])] = [
        ("高德地图", "iosamap://path", [
          .init(name: "sourceApplication", value: "自在队"), .init(name: "dname", value: address),
          .init(name: "t", value: "0"), .init(name: "m", value: "0"),
        ]),
        ("苹果地图", "maps://", [.init(name: "daddr", value: address)]),
        ("百度地图", "baidumap://map/direction", [
          .init(name: "origin", value: "我的位置"), .init(name: "destination", value: address),
          .init(name: "mode", value: "driving"), .init(name: "src", value: "ios.goodsilk.zizai"),
        ]),
        ("Google 地图", "comgooglemaps://", [.init(name: "daddr", value: address)]),
      ]
      return candidates.compactMap { name, base, query in
        guard var components = URLComponents(string: base) else { return nil }
        components.queryItems = query
        components.percentEncodedQuery = components.percentEncodedQuery?.replacingOccurrences(of: "+", with: "%2B")
        guard let url = components.url, UIApplication.shared.canOpenURL(url) else { return nil }
        return Self(name: name, url: url)
      }
    }
  }

  struct ParityActivitiesPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    @State private var rows: [JSON] = []
    @State private var cursor: String?
    @State private var error = ""
    @State private var busy = false
    @State private var loaded = false
    @State private var search = false
    @State private var query = ""
    @State private var navigationAddress: String?
    @State private var mapUnavailable = false
    var body: some View {
      OaPage(
        title: "活动", root: true,
        actions: {
          HStack {
            Button {
              search = true
            } label: {
              Image(systemName: "magnifyingglass").font(.system(size: 23))
            }.accessibilityLabel("搜索活动")
            Button(model.isDemo ? "刷新" : "发布活动") {
              if model.isDemo { Task { await load(false) } } else { router.push(.activityEditor) }
            }
          }
        }
      ) {
        VStack(spacing: 0) {
          if search {
            HStack {
              OaField(label: "搜索活动", text: $query)
              Button("取消") {
                query = ""
                search = false
              }
            }.padding(12)
          }
          ScrollView {
            LazyVStack(spacing: 14) {
              OaError(error: error) { Task { await load(false) } }
              if busy && !loaded { ProgressView() }
              if loaded && rows.isEmpty {
                OaCard(title: "暂无活动") {
                  Text("一起记录相聚的时光。每位队友都可以发起活动、上传和查看活动照片。").font(.system(size: 14))
                }
              }
              ForEach(
                rows.filter { query.isEmpty || $0.s("title").contains(query) }, id: \.identity
              ) { a in activityCard(a) }
              if cursor != nil {
                OaButton(busy ? "正在读取" : "加载更多活动", enabled: !busy) { Task { await load(true) } }
              }
            }.padding(16)
          }.refreshable { await load(false) }
        }
      }.task(id: router.path.isEmpty && router.tab == 3) {
        if router.path.isEmpty && router.tab == 3 { await load(false) }
      }
      .confirmationDialog("选择导航 App", isPresented: Binding(
        get: { navigationAddress != nil }, set: { if !$0 { navigationAddress = nil } }
      ), titleVisibility: .visible, presenting: navigationAddress) { address in
        ForEach(ActivityMap.available(for: address)) { map in
          Button(map.name) { UIApplication.shared.open(map.url) { if !$0 { mapUnavailable = true } } }
        }
        Button("复制报到地址") { UIPasteboard.general.string = address }
        Button("取消", role: .cancel) {}
      } message: {
        Text($0)
      }
      .alert("无法打开地图 App", isPresented: $mapUnavailable) {
        Button("好", role: .cancel) {}
      }
    }
    private func activityCard(_ a: JSON) -> some View {
      VStack(spacing: 0) {
        if a["cover"] != .null {
          Button {
            router.push(.activityAlbum, a.s("activityId"), a.s("title"))
          } label: {
            VerifiedThumbnail(asset: a["cover"], scope: "cover").frame(height: 190)
          }
        }
        VStack(alignment: .leading, spacing: 8) {
          HStack(alignment: .top) {
            Button {
              router.push(.activityAlbum, a.s("activityId"), a.s("title"))
            } label: {
              Text(a.s("title")).font(.system(size: 22, weight: .semibold)).foregroundStyle(Oa.text)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            if a.yes("cancelled") {
              Text("已取消").font(.system(size: 13))
            } else {
              Button(a.yes("onLeave") ? "已请假" : a.yes("registered") ? "已报名" : "报名") {
                router.push(.registration, a.s("activityId"))
              }.font(.system(size: 16)).padding(.horizontal, 16).frame(minHeight: 40).background(
                Oa.blue, in: RoundedRectangle(cornerRadius: 8)
              ).foregroundStyle(.white).disabled(!a.yes("canRegister") && !a.yes("canTakeLeave"))
            }
          }
          Text(activityDates(a)).font(.system(size: 17, weight: .bold)).foregroundStyle(Oa.text)
          arrivalDetails(a)
          ScrollView(.horizontal, showsIndicators: false) {
            Button {
              router.push(.roster, a.s("activityId"))
            } label: {
              Text(activityStats(a)).font(.footnote).foregroundStyle(Oa.sub)
                .fixedSize(horizontal: true, vertical: false)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .accessibilityHint("查看报名名单")
          }
          Divider()
          Button {
            router.push(.activityAlbum, a.s("activityId"), a.s("title"))
          } label: {
            HStack {
              Text(
                (a["photoCount"].int.map { "\($0) 张照片" } ?? "照片数量待确认") + " · \(a["videoCount"].int ?? 0) 个视频 · "
                  + (a["photoUploaderCount"].int.map { "\($0) 人上传" } ?? "上传人数待确认")
              ).font(.system(size: 14)).foregroundStyle(Oa.sub)
              Spacer()
              Image(systemName: "chevron.right")
            }.frame(minHeight: 44).contentShape(Rectangle())
          }
        }.padding(16)
      }.background(.white, in: RoundedRectangle(cornerRadius: 14)).clipShape(
        RoundedRectangle(cornerRadius: 14)
      ).buttonStyle(.plain)
    }
    @ViewBuilder private func arrivalDetails(_ a: JSON) -> some View {
      let time = a.s("arrivalAt")
      let address = a.s("arrivalAddress").trimmingCharacters(in: .whitespacesAndNewlines)
      if !time.isEmpty || !address.isEmpty {
        VStack(alignment: .leading, spacing: 2) {
          if !time.isEmpty { Text("报到时间  " + String(displayTime(time).prefix(16))) }
          if !address.isEmpty {
            Button { navigationAddress = address } label: {
              HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text("报到地址  " + address).multilineTextAlignment(.leading)
                Image(systemName: "location.fill").foregroundStyle(Oa.blue)
              }
              .frame(minHeight: 44, alignment: .topLeading).contentShape(Rectangle())
            }.accessibilityLabel("导航到报到地址 \(address)")
          }
        }
        .font(.system(size: 14)).foregroundStyle(Oa.sub)
      }
    }
    private func activityStats(_ a: JSON) -> AttributedString {
      func count(_ label: String, _ value: JSON) -> String {
        label + (value.int.map(String.init) ?? "待确认")
      }
      let people = a["registrationTotals"], rooms = a["roomTotals"]
      var result = AttributedString(count("大人", people["adultCount"]) + " " + count("小孩", people["childCount"]) + " ")
      var leave = AttributedString(count("请假", a["leaveCount"]))
      leave.foregroundColor = .red
      leave.inlinePresentationIntent = .stronglyEmphasized
      result.append(leave)
      result.append(AttributedString(" " + [
        count("大床", rooms["kingCount"]), count("独立标间", rooms["twinCount"]),
        count("拼房标间", rooms["sharedCount"]),
      ].joined(separator: " ")))
      return result
    }
    private func load(_ more: Bool) async {
      guard !busy else { return }
      busy = true
      defer { busy = false }
      do {
        let r = try await model.read(
          "/activities", query: ParityContract.activityQuery(before: more ? cursor : nil))
        let fresh = try r["items"].requiredRows(idKey: "activityId")
        if more {
          var ids = Set(rows.map { $0.s("activityId") })
          rows += fresh.filter { ids.insert($0.s("activityId")).inserted }
        } else {
          rows = fresh
        }
        cursor = r["nextCursor"].text
        error = ""
        loaded = true
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
  }
  private struct ActivityRoomChoice {
    var memberId: String? = nil
    var memberName = ""
    var isGuest = false
    var guestName = ""
    var slot: Int? = nil
    var locked = false
    var payload: [String: JSON] {
      isGuest
        ? ["guestName": .string(guestName.trimmingCharacters(in: .whitespacesAndNewlines))]
        : ["partnerMemberId": .string(memberId ?? "")]
    }
    var valid: Bool {
      isGuest ? !guestName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty : memberId != nil
    }
    init() {}
    init(_ row: JSON) {
      memberId = row["partnerMemberId"].text
      memberName = row.s("partnerName")
      isGuest = row["guestName"].text != nil
      guestName = row.s("guestName")
      slot = row["slot"].int
      locked = row.s("status") == "locked"
    }
  }
  struct ParityActivityDetailPage: View {
    @EnvironmentObject var model: AppModel
    @EnvironmentObject var router: ParityRouter
    let route: PageRoute
    @State private var data: JSON = .null
    @State private var rows: [JSON] = []
    @State private var cursor: String?
    @State private var error = ""
    @State private var busy = false
    @State private var mine = false
    @State private var day = ""
    @State private var dateFilter = false
    @State private var openingUploader = false
    @State private var adults = 1
    @State private var children = 0
    @State private var kingRooms = 0
    @State private var twinRooms = 0
    @State private var sharedRooms: [ActivityRoomChoice] = []
    @State private var confirmLeave = false
    @State private var confirm = false
    @State private var rosterExpanded = false
    @State private var identity = RequestIdentity()
    private var path: String { "/activities/" + route.id }
    private var album: Bool { route.kind == .activityAlbum }
    private var signup: Bool { route.kind == .registration }
    private var roster: Bool { route.kind == .roster }
    private var pageTitle: String {
      album
        ? data.s("title", route.title.isEmpty ? "活动相册" : route.title)
        : signup ? "活动报名" : roster ? "报名名单" : "活动介绍"
    }
    var body: some View {
      Group {
        if route.kind == .activityPhoto {
          ParityPhotoPage(activity: route.id, photo: route.json)
        } else {
          OaPage(
            title: pageTitle, background: signup || roster ? Color(hex: 0xFAF7F0) : Oa.page,
            actions: {
              if album {
                HStack {
                  if data.yes("canManage") && !data.yes("cancelled") { Button("编辑") { edit() } }
                  Button("介绍") { router.push(.activityInfo, route.id) }
                }
              }
            }
          ) {
            VStack(spacing: 0) {
              ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                  OaError(error: error) { Task { await load() } }
                  if data == .null && error.isEmpty { ProgressView() }
                  if album {
                    albumBody
                  } else if signup || roster {
                    registrationBody
                  } else {
                    infoBody
                  }
                }.padding(album ? 12 : (signup ? 16 : 18))
              }.refreshable { await load() }
              if album {
                Text("原文件保存 · 可查看和下载").font(.system(size: 13)).foregroundStyle(Oa.sub)
                OaButton(
                  data.yes("cancelled") ? "活动已取消" : "上传照片或视频", solid: true,
                  enabled: data != .null && !data.yes("cancelled")
                ) { router.push(.activityUpload, route.id, "", data.fingerprint) }.padding(16)
              }
            }
          }.task { await load() }.task(id: String(mine) + day) {
            if album && data != .null { await photos(false) }
          }
          .alert(signup ? "取消报名" : "取消活动", isPresented: $confirm) {
            Button(signup ? "保留报名" : "返回", role: .cancel) {}
            Button("确认取消", role: .destructive) {
              Task { if signup { await register(cancel: true) } else { await cancelActivity() } }
            }
          } message: {
            Text(signup ? "取消本人及同行人员的报名和房型，并解除已锁定的拼房？" : "取消后所有成员不能继续报名，原报名记录保留。")
          }
          .alert("确认请假", isPresented: $confirmLeave) {
            Button("返回", role: .cancel) {}
            Button("确认请假", role: .destructive) {
              Task { await writeRegistration("POST", suffix: "/leave") }
            }
          } message: {
            Text(data.yes("registered")
              ? "确认后将取消本人及同行人员的报名和房型，并解除已锁定的拼房。请假只计本人 1 人。"
              : "本次活动将记为本人请假。")
          }
        }
      }
    }
    private var albumBody: some View {
      VStack(alignment: .leading, spacing: 10) {
        Text(activityDates(data) + " · " + (data["photoCount"].int.map { "\($0) 张照片 · \(data["videoCount"].int ?? 0) 个视频" } ?? "数量待确认"))
          .font(.system(size: 14)).foregroundStyle(Oa.sub)
        HStack {
          Button("全部") { mine = false }.padding(10).background(
            !mine ? Oa.blue : Oa.soft, in: Capsule()
          ).foregroundStyle(!mine ? .white : Oa.blue)
          Button("我上传的") { mine = true }.padding(10).background(
            mine ? Oa.blue : Oa.soft, in: Capsule()
          ).foregroundStyle(mine ? .white : Oa.blue)
          Spacer()
          Button(day.isEmpty ? "按日期" : day + " ×") {
            if day.isEmpty {
              day = router.catalog.s("today")
              dateFilter = true
            } else {
              day = ""
              dateFilter = false
            }
          }.font(.system(size: 13))
        }.font(.system(size: 14))
        if dateFilter { OaDateField(label: "选择日期", value: $day) }
        if busy && rows.isEmpty { ProgressView() }
        if !busy && rows.isEmpty && error.isEmpty {
          Text(mine ? "你还没有上传照片或视频" : "暂无照片或视频").font(.system(size: 15)).padding(.vertical, 30)
        }
        ForEach(
          Dictionary(grouping: rows, by: { $0.s("photoDate") }).keys.sorted(by: >), id: \.self
        ) { date in
          Text(date).font(.system(size: 18, weight: .semibold)).padding(.top, 8)
          LazyVGrid(
            columns: Array(repeating: GridItem(.flexible(), spacing: 5), count: 3), spacing: 5
          ) {
            ForEach(rows.filter { $0.s("photoDate") == date }, id: \.identity) { p in
              ZStack(alignment: .bottomLeading) {
                Button {
                  router.push(.activityPhoto, route.id, "活动照片", p.adding(["_albumItems":.array(rows),"_albumCursor":cursor.map(JSON.string) ?? .null,"_albumMine":.string(mine ? "1" : "0"),"_albumDate":.string(day)]).fingerprint)
                } label: {
                  AlbumThumbnail(asset:p,activity:route.id).aspectRatio(1,contentMode:.fit)
                }.buttonStyle(.plain).accessibilityLabel("查看活动文件："+p.s("photoId"))
                Button { Task { await openUploader(p) } } label: {
                  Text(p.s("uploaderName")+"上传").font(.system(size:13)).foregroundStyle(.white)
                    .padding(.horizontal,4).frame(maxWidth:.infinity,minHeight:44,alignment:.leading).background(.black.opacity(0.5))
                }.buttonStyle(.plain).disabled(openingUploader || p.s("uploaderId").isEmpty)
                  .accessibilityLabel("只看"+p.s("uploaderName")+"上传的内容")
                  .accessibilityIdentifier("albumUploader-"+p.s("photoId"))
              }.clipShape(RoundedRectangle(cornerRadius:5))
            }
          }
        }
        if cursor != nil {
          OaButton(busy ? "正在读取" : "加载更多", enabled: !busy) { Task { await photos(true) } }
        }
      }
    }
    private func openUploader(_ selected:JSON) async {
      guard !openingUploader else { return }
      openingUploader=true;defer{openingUploader=false}
      let navigation=router.path
      do {
        let uploader=try safeID(selected.s("uploaderId"))
        var photos:[JSON]=[],next:String?=nil
        repeat {
          var query=["includeVideo":"1","uploaderId":uploader]
          if let next { query["before"]=next }
          let result=try await model.read(path+"/photos",query:query)
          let page=try result["items"].requiredRows(idKey:"photoId")
          guard page.allSatisfy({$0.s("uploaderId")==uploader}) else {throw ClientError.invalidResponse}
          var ids=Set(photos.map{$0.s("photoId")});photos+=page.filter{ids.insert($0.s("photoId")).inserted}
          let cursor=result["nextCursor"].text
          guard cursor==nil || cursor != next else {throw ClientError.invalidResponse}
          next=cursor
        } while next != nil && !photos.contains(where:{$0.s("photoId")==selected.s("photoId")})
        guard !Task.isCancelled,router.path==navigation else{return}
        guard let current=photos.first(where:{$0.s("photoId")==selected.s("photoId")}) ?? photos.first else{throw ClientError.notReady("该队员暂无可查看的活动照片")}
        router.push(.activityPhoto,route.id,"活动照片",current.adding(["_albumItems":.array(photos),"_albumCursor":next.map(JSON.string) ?? .null,"_albumUploaderId":.string(uploader)]).fingerprint)
      } catch is CancellationError {} catch {self.error=error.localizedDescription}
    }
    private var registrationBody: some View {
      VStack(alignment: .leading, spacing: roster ? 16 : 10) {
        if data != .null {
          if roster {
            VStack(alignment: .leading, spacing: 6) {
              Text(data.s("title")).font(.system(size: 24, weight: .semibold, design: .serif))
                .foregroundStyle(rosterGreen)
              Text(activityDates(data)).font(.system(size: 16, weight: .bold))
              Text(data.s("location", "地点待发起人补充"))
            }
            rosterTotals
            rosterMembers
            rosterLeaves
          } else {
            VStack(alignment: .leading, spacing: 6) {
              Text(data.s("title")).font(.system(size: 24, weight: .semibold, design: .serif))
                .foregroundStyle(Color(hex: 0x215448))
              Text(activityDates(data)).font(.system(size: 16, weight: .bold))
            }
            leaveControls
            if !data.yes("onLeave") {
              signupGroup {
                HStack(spacing: 10) {
                  Text("姓名").font(.system(size: 14)).foregroundStyle(Oa.sub)
                  Text(model.member?.name ?? "").font(.system(size: 16, weight: .semibold))
                  Spacer(minLength: 0)
                  Text("使用当前登录姓名").font(.system(size: 13)).foregroundStyle(Oa.sub)
                }.padding(.horizontal, 12).frame(minHeight: 44)
              }
              VStack(alignment: .leading, spacing: 6) {
                signupSectionTitle("人数")
                signupGroup {
                  FamilyCount(label: "大人", value: adultBinding, minimum: max(1, minimumShared), enabled: signupEditable)
                  Divider().padding(.horizontal, 12)
                  FamilyCount(label: "小孩", value: $children, minimum: 0, enabled: signupEditable)
                }
                Text("大人数包含本人及同行成人；小孩单独填写。").font(.system(size: 13)).foregroundStyle(Oa.sub)
              }
              if hasLodging { roomFields }
              OaButton(
                busy ? "正在提交" : "提交", solid: true, ink: Color(hex: 0x215448),
                enabled: signupEditable && (1...99).contains(adults) && (0...99).contains(children)
                  && (0...99).contains(kingRooms) && (0...99).contains(twinRooms)
                  && sharedRooms.count <= adults && sharedRooms.allSatisfy(\.valid)
              ) { Task { await register(cancel: false) } }
              if !data.yes("canRegister") {
                Text("活动已取消、报名截止或名额已满").font(.system(size: 14)).foregroundStyle(Oa.sub)
              }
              if data.yes("registered") {
                Button("取消我的报名") { confirm = true }.frame(maxWidth: .infinity, minHeight: 44)
                  .disabled(busy || !data.yes("canRegister"))
              }
            }
            guestRoomReview
          }
        }
      }
    }
    private var signupEditable: Bool { !busy && data.yes("canRegister") }
    private var hasLodging: Bool { data["roomCandidates"].rows != nil }
    private var minimumShared: Int { sharedRooms.lastIndex(where: \.locked).map { $0 + 1 } ?? 0 }
    private var adultBinding: Binding<Int> {
      Binding(get: { adults }, set: {
        adults = $0
        if adults >= minimumShared && adults < sharedRooms.count { resizeShared(adults) }
      })
    }
    private var sharedBinding: Binding<Int> {
      Binding(get: { sharedRooms.count }, set: { resizeShared($0) })
    }
    private func resizeShared(_ value: Int) {
      let n = min(max(minimumShared, value), max(minimumShared, min(99, adults)))
      if n < sharedRooms.count { sharedRooms = Array(sharedRooms.prefix(n)) }
      else if n > sharedRooms.count {
        sharedRooms += Array(repeating: ActivityRoomChoice(), count: n - sharedRooms.count)
      }
    }
    private var leaveControls: some View {
      HStack(spacing: 8) {
        VStack(alignment: .leading, spacing: 3) {
          Text("报名截止 " + displayTime(data.s("signupDeadline"))).font(.system(size: 13)).foregroundStyle(Oa.sub)
          if data.yes("onLeave") {
            Text("已请假").font(.system(size: 14, weight: .bold)).foregroundStyle(.red)
          }
        }
        Spacer(minLength: 0)
        if data["canTakeLeave"].flag != nil {
          if data.yes("onLeave") {
            Button("撤销请假") { Task { await writeRegistration("DELETE", suffix: "/leave") } }
              .frame(minHeight: 44).disabled(busy || !data.yes("canTakeLeave"))
          } else {
            Button { confirmLeave = true } label: {
              Text("请假").font(.system(size: 14, weight: .bold)).foregroundStyle(.red)
                .padding(.horizontal, 14).frame(minHeight: 44)
                .overlay { Capsule().strokeBorder(Oa.line) }
            }.disabled(busy || !data.yes("canTakeLeave"))
          }
        }
      }
    }
    private func signupSectionTitle(_ title: String) -> some View {
      Text(title).font(.system(size: 17, weight: .semibold)).foregroundStyle(Color(hex: 0x215448))
    }
    private func signupGroup<Content: View>(@ViewBuilder content: () -> Content) -> some View {
      let shape = RoundedRectangle(cornerRadius: 10)
      return VStack(spacing: 0, content: content).frame(maxWidth: .infinity)
        .background(.white, in: shape).overlay { shape.strokeBorder(Oa.line) }
    }
    private var roomFields: some View {
      VStack(alignment: .leading, spacing: 6) {
        signupSectionTitle("房型")
        signupGroup {
          FamilyCount(label: "大床", value: $kingRooms, minimum: 0, enabled: signupEditable, unit: "间")
          Divider().padding(.horizontal, 12)
          FamilyCount(label: "独立标间", value: $twinRooms, minimum: 0, enabled: signupEditable, unit: "间")
          Divider().padding(.horizontal, 12)
          FamilyCount(label: "拼房标间", value: sharedBinding, minimum: minimumShared, enabled: signupEditable, unit: "间", maximum: min(99, adults))
        }
        ForEach(sharedRooms.indices, id: \.self) { i in roomField(i) }
        if !sharedRooms.isEmpty {
          Text("双方互选后锁定，两人合计 1 间；「其他」由活动组织者核对。")
            .font(.system(size: 13)).foregroundStyle(Oa.sub)
        }
      }
    }
    private func roomField(_ i: Int) -> some View {
      let room = sharedRooms[i]
      let used = Set(sharedRooms.indices.filter { $0 != i }.compactMap { sharedRooms[$0].memberId })
      let label = room.isGuest ? "其他" : room.memberId == nil ? "从自在队通讯录中选择" : room.memberName
      return VStack(alignment: .leading, spacing: 6) {
        Text(sharedRooms.count == 1 ? "拼房人姓名" : "第 \(i + 1) 间 · 拼房人姓名").fontWeight(.semibold)
        Menu {
          ForEach(data["roomCandidates"].rows ?? [], id: \.identity) { person in
            let name = person.s("studentNo").isEmpty ? person.s("name") : person.s("name") + " · " + person.s("studentNo")
            Button(name + (person.yes("requestedMe") ? " · 已选你" : "")) {
              guard sharedRooms.indices.contains(i) else { return }
              sharedRooms[i] = ActivityRoomChoice(.body(["partnerMemberId": person.s("memberId"), "partnerName": person.s("name")]))
            }.disabled(used.contains(person.s("memberId")))
          }
          Button("其他") {
            guard sharedRooms.indices.contains(i) else { return }
            sharedRooms[i] = ActivityRoomChoice(.body(["guestName": ""]))
          }
        } label: {
          HStack { Text(label); Spacer(); Image(systemName: "chevron.down") }
            .padding(.horizontal, 12).frame(minHeight: 44).background(.white, in: RoundedRectangle(cornerRadius: 8))
        }.menuOrder(.fixed).disabled(!signupEditable || room.locked)
          .accessibilityLabel("第 \(i + 1) 间拼房人：\(label)")
        if room.isGuest {
          OaField(label: "手动录入姓名", text: Binding(
            get: { sharedRooms.indices.contains(i) ? sharedRooms[i].guestName : "" },
            set: { if sharedRooms.indices.contains(i) { sharedRooms[i].guestName = String($0.prefix(40)) } }
          )).disabled(!signupEditable || room.locked)
        }
        if room.locked, let slot = room.slot {
          HStack {
            Text(room.isGuest ? "组织者已核对 · 1 间" : "双方已锁定 · 共 1 间").foregroundStyle(Oa.blue)
            Spacer()
            Button("解除锁房") {
              Task { await writeRegistration("POST", suffix: "/release", body: .object(room.payload).adding(["slot": ParityContract.integer(slot)])) }
            }.disabled(!signupEditable).frame(minHeight: 44)
          }
        } else if room.slot != nil {
          Text(room.isGuest ? "待组织者核对，暂不计入房间数" : "待对方互选，暂不计入房间数")
            .font(.system(size: 13)).foregroundStyle(Oa.sub)
        }
      }
    }
    @ViewBuilder private var guestRoomReview: some View {
      if data.yes("canManage"), !data.yes("cancelled"),
        let pending = data["guestRoomRequests"].rows, !pending.isEmpty
      {
        Divider()
        Text("待核对的拼房人").font(.system(size: 18, weight: .semibold))
        ForEach(pending, id: \.fingerprint) { row in
          HStack {
            Text(row.s("memberName") + " · " + row.s("guestName"))
            Spacer()
            Button("核对并计入") {
              Task {
                await writeRegistration("POST", suffix: "/verify", body: .object([
                  "memberId": row["memberId"], "slot": row["slot"], "guestName": row["guestName"],
                ]))
              }
            }.disabled(busy).frame(minHeight: 44)
          }
        }
      }
    }
    private var attendees: some View {
      VStack(alignment: .leading, spacing: 12) {
        if data["attendees"].rows?.isEmpty == true { Text("暂无队友报名") }
        ForEach(data["attendees"].rows ?? [], id: \.identity) { m in
          OaCard {
            Text(m.s("name")).font(.system(size: 18, weight: .semibold))
            Text(
              "大人 " + (m["adultCount"].int.map(String.init) ?? "待确认") + " 人    小孩 "
                + (m["childCount"].int.map(String.init) ?? "待确认") + " 人")
          }
        }
      }
    }
    private let rosterGreen = Color(hex: 0x215448)
    private let rosterRed = Color(hex: 0xAD3037)
    private let rosterRoomTypes = [("大床", "kingCount"), ("独立标间", "twinCount"), ("拼房标间", "sharedCount")]

    private func rosterCount(_ number: JSON, unit: String) -> String {
      number.int.map { "\($0) \(unit)" } ?? "待同步"
    }

    private func rosterPeople(_ member: JSON) -> String {
      "大人 " + rosterCount(member["adultCount"], unit: "人") + " · 小孩 "
        + rosterCount(member["childCount"], unit: "人")
    }

    private func roomSelection(_ member: JSON) -> String {
      let lodging = member["lodging"]
      guard lodging != .null else { return "房型待同步" }
      let pending = lodging["pendingSharedCount"].int ?? 0
      let rooms = rosterRoomTypes.compactMap { label, key -> String? in
        guard let count = lodging[key].int, count > 0 else { return nil }
        let suffix = key == "sharedCount" && pending > 0 ? "（\(pending) 间待确认）" : ""
        return "\(label) \(count) 间" + suffix
      }
      return rooms.isEmpty ? "未选房型" : rooms.joined(separator: " · ")
    }

    private var rosterTotals: some View {
      let people = data["registrationTotals"]
      let rooms = data["roomTotals"]
      return OaCard(color: Color(hex: 0xEAF0E5)) {
        Text("报名与房型合计").font(.system(size: 19, weight: .bold)).foregroundStyle(rosterGreen)
        Text(rosterCount(people["memberCount"], unit: "人") + "已报名 · " + rosterPeople(people))
          .font(.system(size: 14))
        Text("出行共 " + rosterCount(people["totalCount"], unit: "人"))
          .font(.system(size: 20, weight: .bold)).foregroundStyle(rosterGreen)
        Divider()
        HStack {
          ForEach(rosterRoomTypes, id: \.1) { label, key in
            VStack(spacing: 3) {
              Text(label).font(.system(size: 14))
              Text(rosterCount(rooms[key], unit: "间"))
                .font(.system(size: 18, weight: .bold)).foregroundStyle(rosterGreen)
            }.frame(maxWidth: .infinity)
          }
        }
      }
    }

    private var rosterMembers: some View {
      let members = data["attendees"].rows ?? []
      let visible = rosterExpanded ? members : Array(members.prefix(3))
      return VStack(alignment: .leading, spacing: 8) {
        Text("已报名名单").font(.system(size: 19, weight: .bold))
        signupGroup {
          if members.isEmpty {
            Text("暂无队友报名").font(.system(size: 14)).foregroundStyle(Oa.sub).padding(12)
          }
          ForEach(Array(visible.enumerated()), id: \.element.identity) { index, member in
            if index > 0 { Divider().padding(.horizontal, 12) }
            VStack(alignment: .leading, spacing: 3) {
              Text(member.s("name")).font(.system(size: 16, weight: .bold))
              Text(rosterPeople(member)).font(.system(size: 14)).foregroundStyle(Oa.sub)
              Text(roomSelection(member)).font(.system(size: 14, weight: .semibold)).foregroundStyle(rosterGreen)
            }.frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 12).padding(.vertical, 8)
          }
          if members.count > 3 {
            Divider().padding(.horizontal, 12)
            Button {
              rosterExpanded.toggle()
            } label: {
              HStack {
                Text(rosterExpanded ? "收起报名名单" : "其余 \(members.count - 3) 位报名成员")
                Spacer()
                Image(systemName: rosterExpanded ? "chevron.up" : "chevron.down")
              }.font(.system(size: 14)).padding(.horizontal, 12).frame(minHeight: 44)
            }
          }
        }
      }
    }

    private var rosterLeaves: some View {
      let members = data["leaveMembers"].rows
      return VStack(alignment: .leading, spacing: 8) {
        HStack {
          Text("请假名单").font(.system(size: 19, weight: .bold))
          Spacer()
          if let count = data["leaveCount"].int {
            Text("\(count) 人").font(.system(size: 16, weight: .bold)).foregroundStyle(rosterRed)
          }
        }
        signupGroup {
          if members?.isEmpty != false {
            Text(members == nil ? "请假名单待同步" : "暂无请假成员")
              .font(.system(size: 14)).foregroundStyle(Oa.sub).padding(12)
          }
          ForEach(Array((members ?? []).enumerated()), id: \.element.identity) { index, member in
            if index > 0 { Divider().padding(.horizontal, 12) }
            HStack {
              Text(member.s("name")).font(.system(size: 16, weight: .bold))
              Spacer()
              Text("已请假").font(.system(size: 13, weight: .semibold)).foregroundStyle(rosterRed)
                .padding(.horizontal, 8).padding(.vertical, 3).background(Color(hex: 0xFBE5E5), in: Capsule())
            }.padding(.horizontal, 12).frame(minHeight: 44)
          }
        }
      }
    }
    private var infoBody: some View {
      VStack(alignment: .leading, spacing: 16) {
        OaCard(title: data.s("title")) {
          Text(activityStatus(data)).foregroundStyle(Oa.blue)
          Text(activityDates(data))
          Text("地点 / 线上方式：" + data.s("location"))
          Text(data.s("description").isEmpty ? "暂无补充说明" : data.s("description"))
          Text("更新时间 " + displayTime(data.s("updatedAt"))).font(.system(size: 13)).foregroundStyle(
            Oa.sub)
        }
        OaCard(title: "活动报名") {
          Text((data["registrationCount"].int.map { "\($0) 人已报名" } ?? "报名人数待确认")).font(
            .system(size: 24))
          Text(data["capacity"].int.map { "队友名额上限 \($0) 人" } ?? "不限人数")
          Text("报名截止 " + displayTime(data.s("signupDeadline")))
          Text(data.yes("onLeave") ? "你已请假" : data.yes("registered") ? "你已报名" : "你尚未报名").foregroundStyle(Oa.blue)
          OaButton(
            data.yes("onLeave") ? "查看请假" : data.yes("registered") ? "修改报名" : "报名",
            solid: true, enabled: data.yes("canRegister") || data.yes("canTakeLeave")
          ) { router.push(.registration, route.id) }
          Button("查看报名名单与人数合计") { router.push(.roster, route.id) }.frame(minHeight: 44)
          Text("截止和剩余名额以服务器校验为准 · 北京时间").font(.system(size: 13)).foregroundStyle(Oa.sub)
        }
        if data.yes("canManage") && !data.yes("cancelled") {
          OaCard(title: "活动管理") {
            OaButton("编辑活动") { edit() }
            Button("取消活动", role: .destructive) { confirm = true }.frame(minHeight: 44).disabled(
              busy)
          }
        }
        Text("报名队友").font(.system(size: 20))
        attendees
      }
    }
    private func edit() { router.push(.activityEditor, route.id, "", data.fingerprint) }
    private func load() async {
      do {
        _ = try safeID(route.id)
        data = try await model.read(path)
        error = ""
        if signup { fillRegistration() }
        if album { await photos(false) }
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
    private func photos(_ more: Bool) async {
      let snapshot = String(mine) + day
      busy = true
      defer { busy = false }
      if !more {
        rows = []
        cursor = nil
      }
      do {
        var query = ["includeVideo": "1", "mine": mine ? "1" : "0"]
        if !day.isEmpty { query["date"] = day }
        if more, let cursor { query["before"] = cursor }
        let r = try await model.read(path + "/photos", query: query)
        guard !Task.isCancelled, snapshot == String(mine) + day else { return }
        let fresh = try r["items"].requiredRows(idKey: "photoId")
        if more {
          var ids = Set(rows.map { $0.s("photoId") })
          rows += fresh.filter { ids.insert($0.s("photoId")).inserted }
        } else {
          rows = fresh
        }
        cursor = r["nextCursor"].text
        error = ""
      } catch is CancellationError {} catch { self.error = error.localizedDescription }
    }
    private func register(cancel: Bool) async {
      guard signupEditable else { return }
      var body: [String: JSON] = [:]
      if !cancel {
        body["adultCount"] = ParityContract.integer(adults)
        body["childCount"] = ParityContract.integer(children)
        if hasLodging {
          body["lodging"] = .object([
            "kingCount": ParityContract.integer(kingRooms), "twinCount": ParityContract.integer(twinRooms),
            "sharedRooms": .array(sharedRooms.map { .object($0.payload) }),
          ])
        }
      }
      await writeRegistration(cancel ? "DELETE" : "POST", body: .object(body), close: true)
    }
    private func fillRegistration() {
      adults = data["myRegistration"]["adultCount"].int ?? 1
      children = data["myRegistration"]["childCount"].int ?? 0
      let lodging = data["myLodging"]
      kingRooms = lodging["kingCount"].int ?? 0
      twinRooms = lodging["twinCount"].int ?? 0
      sharedRooms = (lodging["sharedRooms"].rows ?? []).map(ActivityRoomChoice.init)
    }
    private func writeRegistration(_ method: String, suffix: String = "", body: JSON = .object([:]), close: Bool = false) async {
      guard !busy else { return }
      busy = true
      defer { busy = false }
      do {
        let key = identity.key(for: path + suffix + method + body.fingerprint)
        let result = try await model.read(
          path + "/registration" + suffix, method: method,
          body: body.adding(["clientRequestId": .string(key)]))
        identity = RequestIdentity()
        confirm = false
        if close { router.back() }
        else {
          if case .object(let fields) = result { data = data.adding(fields) }
          fillRegistration()
          await load()
        }
      } catch { self.error = error.localizedDescription }
    }
    private func cancelActivity() async {
      guard !busy, data.yes("canManage"), let r = data["revision"].int else { return }
      busy = true
      defer { busy = false }
      do {
        let body = JSON.object(["revision": ParityContract.integer(r), "cancelled": .bool(true)])
        _ = try await model.read(
          path, method: "PATCH",
          body: body.adding(["clientRequestId": .string(identity.key(for: path + body.fingerprint))]
          ))
        confirm = false
        await load()
      } catch { self.error = error.localizedDescription }
    }
  }
  struct FamilyCount: View {
    let label: String
    @Binding var value: Int
    let minimum: Int
    var enabled = true
    var unit = "人"
    var maximum = 99
    var body: some View {
      let quantity = unit == "人" ? "人数" : "间数"
      let canDecrease = enabled && value > minimum
      let canIncrease = enabled && value < maximum
      let green = Color(hex: 0x215448)
      HStack(spacing: 0) {
        Text(label).font(.system(size: 16))
        Spacer(minLength: 4)
        Button { value = max(minimum, value - 1) } label: {
          Text("−").font(.system(size: 22)).foregroundStyle(canDecrease ? green : Oa.sub.opacity(0.55))
            .frame(width: 48, height: 48).contentShape(Rectangle())
        }.disabled(!canDecrease).accessibilityLabel("减少" + label + quantity)
        HStack(spacing: 2) {
          TextField(label + quantity, value: $value, format: .number).keyboardType(.numberPad)
            .multilineTextAlignment(.center).frame(minHeight: 44).disabled(!enabled)
          Text(unit).font(.system(size: 13)).foregroundStyle(Oa.sub)
        }.padding(.horizontal, 6).frame(width: 62)
          .background {
            RoundedRectangle(cornerRadius: 8).strokeBorder(Oa.line).frame(height: 30)
          }
        Button { value = min(maximum, value + 1) } label: {
          Text("+").font(.system(size: 22)).foregroundStyle(canIncrease ? green : Oa.sub.opacity(0.55))
            .frame(width: 48, height: 48).contentShape(Rectangle())
        }.disabled(!canIncrease).accessibilityLabel("增加" + label + quantity)
      }.padding(.leading, 12).padding(.trailing, 4)
    }
  }
#endif
