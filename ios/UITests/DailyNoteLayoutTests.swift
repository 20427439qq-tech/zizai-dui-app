import XCTest

final class SundaySharingLayoutTests: XCTestCase {
  private func openSharing(_ extra: [String] = []) -> XCUIApplication {
    continueAfterFailure = false
    let app = XCUIApplication()
    app.launchArguments = ["--synthetic-ui", "--sunday-sharing-ui"] + extra
    app.launch()
    XCTAssertTrue(app.buttons["tab-2"].waitForExistence(timeout: 15))
    app.buttons["tab-2"].tap()
    let photo = app.staticTexts["合照"]
    for _ in 0..<8 {
      if photo.isHittable { break }
      app.swipeUp()
    }
    XCTAssertTrue(photo.isHittable)
    return app
  }

  func testCommitteePhotoPickerAndAlignedActions() {
    let app = openSharing()
    let video = app.buttons["上传视频"]
    let document = app.buttons["上传文档"]
    let photo = app.buttons["上传合照"]
    let attendance = app.buttons["登记出勤"]
    XCTAssertTrue(video.isHittable && document.isHittable && photo.isHittable && attendance.isHittable)
    XCTAssertEqual(video.frame.maxX, photo.frame.maxX, accuracy: 1)
    XCTAssertEqual(document.frame.maxX, photo.frame.maxX, accuracy: 1)
    XCTAssertLessThan(video.frame.maxY, document.frame.minY)
    XCTAssertLessThan(document.frame.maxY, photo.frame.minY)
    XCTAssertLessThan(photo.frame.maxY, attendance.frame.minY)
    let proof = XCTAttachment(screenshot: app.screenshot())
    proof.name = "sunday-sharing-actions"
    proof.lifetime = .keepAlways
    add(proof)
    photo.tap()
    let library = app.descendants(matching: .any).matching(NSPredicate(
      format: "label IN %@", ["Photos", "All Photos", "Library", "Collections", "照片", "所有照片", "图库", "精选集"]
    )).firstMatch
    XCTAssertTrue(library.waitForExistence(timeout: 30))
  }

  func testTeamMemberSeesPhotoWithoutCommitteeActions() {
    let app = openSharing(["--sunday-member-view"])
    XCTAssertTrue(app.staticTexts["分享视频"].exists)
    XCTAssertTrue(app.staticTexts["分享文档"].exists)
    XCTAssertFalse(app.buttons["上传合照"].exists)
    XCTAssertFalse(app.buttons["登记出勤"].exists)
  }

  func testTeamMemberCanSeeReplayAndDownloadAnOriginal() {
    let app = openSharing(["--sunday-member-view", "--sunday-shared-files"])
    XCTAssertEqual(app.buttons["sunday-open-video"].label, "看回放")
    XCTAssertTrue(app.buttons["sunday-download-video"].exists)
    XCTAssertFalse(app.buttons["更换合照"].exists)
    let download = app.buttons["sunday-download-photo"]
    if !download.isHittable { app.swipeUp() }
    XCTAssertTrue(download.isHittable && download.isEnabled)
    download.tap()
    let save = app.buttons.matching(NSPredicate(format: "label IN %@", ["保存", "存储", "Save", "Move"])).firstMatch
    XCTAssertTrue(save.waitForExistence(timeout: 15), "已校验的附件应直接进入系统文件保存器")
  }
}

final class SundayShareLeaveLayoutTests: XCTestCase {
 func testLearningEntryLoadsBeforeOpeningGeneralLeave() {
  continueAfterFailure = false
  let app = XCUIApplication(); app.launchArguments = ["--synthetic-ui", "--sunday-leave-ui"]; app.launch()
  XCTAssertTrue(app.buttons["tab-2"].waitForExistence(timeout:15)); app.buttons["tab-2"].tap()
  let entry = app.buttons["周日分享请假"]
  XCTAssertTrue(entry.waitForExistence(timeout:10), "空白初始状态也必须触发周日分享数据加载")
  for _ in 0..<8 { if entry.isHittable { break }; app.swipeUp() }
  XCTAssertTrue(entry.isHittable); entry.tap()
  XCTAssertTrue(app.staticTexts["请假原因类别"].waitForExistence(timeout:5))
  let proof = XCTAttachment(screenshot:app.screenshot()); proof.name = "learning-sunday-leave-loaded"; proof.lifetime = .keepAlways; add(proof)
 }
 func openLeave(_ extra: [String] = []) -> XCUIApplication {
  continueAfterFailure = false
  let app = XCUIApplication()
  app.launchArguments = ["--synthetic-ui", "--sunday-leave-ui"] + extra
  app.launch()
  XCTAssertTrue(app.buttons["tab-2"].waitForExistence(timeout:15))
  app.buttons["tab-2"].tap()
  XCTAssertTrue(app.buttons["请假"].waitForExistence(timeout:10))
  app.buttons["请假"].tap()
  let entry = app.buttons["周日分享请假"]
  XCTAssertTrue(entry.waitForExistence(timeout:10), "周日分享必须使用专用入口，不能进入通用作业勾选项")
  entry.tap()
  XCTAssertTrue(app.staticTexts["请假日期  2026-12-06（周日）"].waitForExistence(timeout:5))
  XCTAssertTrue(app.staticTexts["请假原因类别"].exists)
  return app
 }
 func testGeneralLeaveOpensDedicatedSundayFormAndRequiresRemarks() {
  let app = openLeave()
  XCTAssertFalse(app.buttons["提交"].isEnabled)
  let field = app.textFields["请补充请假说明"]
  XCTAssertTrue(field.exists); field.tap(); field.typeText("Family arrangements")
  app.swipeUp()
  let proof = XCTAttachment(screenshot:app.screenshot()); proof.name = "sunday-dedicated-leave"; proof.lifetime = .keepAlways; add(proof)
  app.buttons["提交"].tap()
  XCTAssertTrue(app.buttons["已请假"].waitForExistence(timeout:10))
 }
 func testConsecutiveLeaveRequiresOneAmountConfirmation() {
  let app = openLeave(["--sunday-repeat-leave"])
  let field = app.textFields["请补充请假说明"]
  field.tap(); field.typeText("Family arrangements"); app.swipeUp()
  app.buttons["继续"].tap()
  XCTAssertTrue(app.buttons["确认请假并记乐捐"].waitForExistence(timeout:5))
  app.buttons["确认请假并记乐捐"].tap()
  XCTAssertTrue(app.buttons["已请假"].waitForExistence(timeout:10))
 }
 func testFamilyWeddingExemptionSkipsDonationConfirmation() {
  let app = openLeave(["--sunday-repeat-leave"])
  app.buttons.matching(NSPredicate(format:"label CONTAINS %@", "其他事由")).firstMatch.tap()
  app.buttons["直系亲属婚嫁（红事）"].tap()
  XCTAssertTrue(app.staticTexts["本次免乐捐"].waitForExistence(timeout:5))
  let field = app.textFields["请补充请假说明"]
  field.tap(); field.typeText("Family wedding"); app.swipeUp()
  XCTAssertTrue(app.buttons["提交"].isEnabled)
  XCTAssertFalse(app.buttons["继续"].exists)
  app.buttons["提交"].tap()
  XCTAssertTrue(app.buttons["已请假"].waitForExistence(timeout:10))
 }
}
final class StepsPhotoLayoutTests: XCTestCase {
 private func open(_ extra:[String]=[]) -> XCUIApplication {
  continueAfterFailure=false
  let app=XCUIApplication(); app.launchArguments=["--steps-photo-ui"]+extra; app.launch(); return app
 }
 func testFivePhotosRequireOneProof() {
  let app=open(),save=app.buttons["保存照片"]
  XCTAssertTrue(app.staticTexts["已选 5/5 张"].waitForExistence(timeout:20))
  XCTAssertFalse(save.isEnabled)
  let first=app.buttons.matching(identifier:"锻炼照片").firstMatch
  XCTAssertTrue(first.isHittable);first.tap()
  XCTAssertTrue(app.buttons["步数凭证"].exists)
  XCTAssertTrue(save.isEnabled)
 }
 func testOnePhotoBecomesProof() {
  let app=open(["--steps-photo-single"])
  XCTAssertTrue(app.staticTexts["已选 1/5 张"].waitForExistence(timeout:20))
  XCTAssertTrue(app.buttons["步数凭证"].exists)
  XCTAssertTrue(app.buttons["保存照片"].isEnabled)
 }
 func testQualifiedHistoryShowsTheSingleSupplementAction() {
  let app=open(["--steps-photo-history"])
  XCTAssertTrue(app.buttons["补充照片"].waitForExistence(timeout:20))
  XCTAssertTrue(app.staticTexts["已达标"].exists)
  XCTAssertEqual(app.buttons.matching(identifier:"步数凭证").count,1)
  XCTAssertEqual(app.buttons.matching(identifier:"锻炼照片").count,4)
  XCTAssertFalse(app.buttons["上传照片"].exists)
 }
}
final class FinanceReceiptLayoutTests: XCTestCase {
 func testContributionOpensPhotoLibrary() {
  let app=XCUIApplication()
  app.launchArguments=["--finance-receipt-ui","--finance-contribution-album"]
  app.launch()
  let choose=app.buttons["从相册选择付款截图"]
  XCTAssertTrue(choose.waitForExistence(timeout:15))
  XCTAssertFalse(app.buttons["拍照"].exists)
  choose.tap()
  let photos=app.descendants(matching:.any).matching(NSPredicate(format:"label IN %@",["Photos","All Photos","Collections","照片","所有照片","精选集"])).firstMatch
  XCTAssertTrue(photos.waitForExistence(timeout:12))
 }
 private func receipt(_ extra:[String] = []) -> XCUIApplication {
  continueAfterFailure=false
  let app=XCUIApplication();app.launchArguments=["--finance-receipt-ui"]+extra;app.launch()
  XCTAssertTrue(app.staticTexts["付款凭证"].waitForExistence(timeout:10))
  return app
 }
 func testReceiptImageIsCenteredAndOpensOriginal() {
  let app=receipt(),image=app.buttons["放大付款凭证"]
  XCTAssertTrue(image.waitForExistence(timeout:10));XCTAssertEqual(image.frame.midX,app.frame.midX,accuracy:3)
  image.tap();XCTAssertTrue(app.staticTexts["付款凭证原图"].waitForExistence(timeout:10))
  XCTAssertTrue(app.buttons["保存文件"].waitForExistence(timeout:10))
 }
 func testFailedThumbnailStillOpensOriginal() {
  let app=receipt(["--finance-preview-fails"])
  XCTAssertTrue(app.staticTexts["预览加载失败，可查看原图"].waitForExistence(timeout:10))
  app.buttons["查看原图"].tap()
  XCTAssertTrue(app.staticTexts["付款凭证原图"].waitForExistence(timeout:10))
  XCTAssertTrue(app.buttons["保存文件"].waitForExistence(timeout:10))
 }
}
final class StepsCheckinLayoutTests: XCTestCase {
 func assertMode(_ mode:String,_ label:String) {
  continueAfterFailure=false;let app=XCUIApplication();app.launchArguments=["--synthetic-ui",mode];app.launch()
  XCTAssertTrue(app.buttons["tab-2"].waitForExistence(timeout:15));app.buttons["tab-2"].tap()
  let upload=app.buttons["steps-upload-photo"];XCTAssertTrue(upload.waitForExistence(timeout:15));if !upload.isHittable {app.swipeUp()};XCTAssertTrue(upload.isHittable)
  let verdict=app.staticTexts["checkin-verdict-steps"];XCTAssertTrue(verdict.exists);XCTAssertEqual(verdict.label,label)
  let proof=XCTAttachment(screenshot:app.screenshot());proof.name=mode;proof.lifetime = .keepAlways;add(proof)
 }
 func testHealthQualifiedStillOffersScreenshot(){assertMode("--steps-health-pass","核验通过")}
 func testScreenshotQualifiedOverridesShortHealth(){assertMode("--steps-photo-pass","核验通过")}
 func testShortHealthWithoutScreenshotShowsFailure(){assertMode("--steps-below","核验未通过")}
 func testUncertainScreenshotShowsQuestion(){assertMode("--steps-pending","待人工确认")}
 func testPhotoUploadRemainsAvailableAfterAnExistingScreenshot() {
  continueAfterFailure=false;let app=XCUIApplication();app.launchArguments=["--synthetic-ui"];app.launch()
  XCTAssertTrue(app.buttons["tab-2"].waitForExistence(timeout:15));app.buttons["tab-2"].tap()
  let upload=app.buttons["steps-upload-photo"];XCTAssertTrue(upload.waitForExistence(timeout:15),"万步有核验记录后仍须保留截图上传")
  if !upload.isHittable {app.swipeUp()};XCTAssertTrue(upload.isHittable)
  let proof=XCTAttachment(screenshot:app.screenshot());proof.name="steps-photo-upload-preserved";proof.lifetime = .keepAlways;add(proof)
 }
}
final class DailyNoteLayoutTests:XCTestCase {
 var app:XCUIApplication!
 override func setUpWithError()throws{continueAfterFailure=false;app=XCUIApplication();app.launchArguments=["--daily-note-ui"];app.launch()}
 func ready(){XCTAssertTrue(app.buttons["dailyPreview"].waitForExistence(timeout:15));let p=NSPredicate(format:"enabled == true");expectation(for:p,evaluatedWith:app.buttons["dailyPreview"]);waitForExpectations(timeout:15)}
 func proof(_ name:String){let a=XCTAttachment(screenshot:app.screenshot());a.name=name;a.lifetime = .keepAlways;add(a)}
 func visible(_ button:XCUIElement,bottom:CGFloat){XCTAssertTrue(button.exists);XCTAssertTrue(button.isHittable);XCTAssertGreaterThanOrEqual(button.frame.height,40);XCTAssertLessThanOrEqual(button.frame.maxY,bottom)}
 func testEditorFooterAndKeyboard(){ready();visible(app.buttons["dailyPreview"],bottom:app.frame.maxY-20);let field=app.descendants(matching:.any).matching(identifier:"daily-what0").firstMatch;XCTAssertTrue(field.waitForExistence(timeout:10));field.tap();XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout:5));visible(app.buttons["dailyPreview"],bottom:app.keyboards.firstMatch.frame.minY);proof("small-screen-keyboard-footer")}
 func testPreviewKeepsBothActionsAndExcludesPrivateNotes(){ready();app.buttons["dailyPreview"].tap();let confirm=app.buttons["dailyConfirm"],back=app.buttons["dailyBack"];XCTAssertTrue(back.waitForExistence(timeout:5));visible(confirm,bottom:app.frame.maxY-20);visible(back,bottom:app.frame.maxY-20);XCTAssertFalse(app.staticTexts.containing(NSPredicate(format:"label CONTAINS %@","PRIVATE_ONLY_DO_NOT_PUBLISH")).firstMatch.exists);proof("small-screen-preview");back.tap();XCTAssertTrue(app.buttons["dailyPreview"].waitForExistence(timeout:5))}
 func testLongRecordCreatesPrivateSafeImagePages(){app.terminate();app.launchArguments=["--daily-note-ui","--daily-render"];app.launch();let result=app.staticTexts["dailyImageProof"];XCTAssertTrue(result.waitForExistence(timeout:20));XCTAssertTrue(result.label.hasPrefix("分页与隐私验证通过："));proof("long-record-image-proof")}
 func testCheckinHomeKeepsDailyNoteAboveUploadOrView(){app.terminate();app.launchArguments=["--synthetic-ui"];app.launch();XCTAssertTrue(app.buttons["tab-2"].waitForExistence(timeout:15));app.buttons["tab-2"].tap();let daily=app.buttons["dailyNoteEntry"],upload=app.buttons["workPlanUpload"];XCTAssertTrue(daily.waitForExistence(timeout:15));XCTAssertTrue(upload.exists);XCTAssertLessThanOrEqual(daily.frame.maxY,upload.frame.minY);XCTAssertTrue(daily.isHittable);XCTAssertTrue(upload.isHittable);proof("home-daily-note-and-view")}
}

final class AlbumLayoutTests:XCTestCase {
 func testArrowsThumbnailsAndFullScreen(){
  continueAfterFailure=false;let app=XCUIApplication();app.launchArguments=["--album-ui"];app.launch()
  let image=app.images["albumLargeImage"];XCTAssertTrue(image.waitForExistence(timeout:20));XCTAssertFalse(app.buttons["albumPrevious"].isEnabled)
  app.buttons["albumNext"].tap();XCTAssertTrue(app.staticTexts.containing(NSPredicate(format:"label CONTAINS %@","合成队员2上传")).firstMatch.waitForExistence(timeout:5));XCTAssertTrue(image.waitForExistence(timeout:10))
  app.buttons["albumThumb-00000000-0000-0000-0000-000000000003"].tap();XCTAssertTrue(app.staticTexts["albumCounter"].label.hasPrefix("3 / 3"));XCTAssertFalse(app.buttons["albumNext"].isEnabled);XCTAssertTrue(image.waitForExistence(timeout:10))
  let thumbnail=app.buttons["albumThumb-00000000-0000-0000-0000-000000000003"];XCTAssertTrue(thumbnail.isHittable);XCTAssertLessThan(thumbnail.frame.maxY,app.buttons["albumDownload"].frame.minY)
  let proof=XCTAttachment(screenshot:app.screenshot());proof.name="album-strip-third-photo";proof.lifetime = .keepAlways;add(proof)
  image.tap();XCTAssertTrue(app.buttons["关闭大图"].waitForExistence(timeout:5));app.buttons["albumFullPrevious"].tap();XCTAssertTrue(app.staticTexts["albumFullCounter"].label.hasPrefix("2 / 3"));app.buttons["关闭大图"].tap();XCTAssertTrue(image.waitForExistence(timeout:10));XCTAssertTrue(app.buttons["albumDownload"].isHittable);let remove=app.buttons["移除照片"];XCTAssertTrue(remove.waitForExistence(timeout:5),app.debugDescription);print("ALBUM_REMOVE",remove.frame,remove.isEnabled,remove.isHittable,app.frame);let a=XCTAttachment(screenshot:app.screenshot());a.name="own-photo-after-full-screen";a.lifetime = .keepAlways;add(a);print(app.debugDescription);remove.tap();XCTAssertTrue(app.alerts["移除照片"].waitForExistence(timeout:5));app.alerts.buttons["取消"].tap();XCTAssertLessThan(remove.frame.maxY,app.frame.maxY-15)
 }
}
final class AlbumUploaderLayoutTests:XCTestCase {
 func testAlbumUsesSinglePhotoVideoUploadEntry(){
  continueAfterFailure=false
  let app=XCUIApplication()
  app.launchArguments=["--album-ui","--album-grid"]
  app.launch()
  let entry=app.buttons["上传照片或视频"]
  XCTAssertTrue(entry.waitForExistence(timeout:15))
  XCTAssertEqual(app.buttons.matching(identifier:"上传照片或视频").count,1)
  XCTAssertFalse(app.buttons["上传照片"].exists)
  XCTAssertFalse(app.buttons["上传视频"].exists)
  entry.tap()
  XCTAssertTrue(app.buttons["选择照片或视频（0/20）"].waitForExistence(timeout:10))
 }
 func testUploaderLabelRetainsPersonalScopeAcrossPages(){continueAfterFailure=false;let app=XCUIApplication();app.launchArguments=["--album-ui","--album-grid"];app.launch();let label=app.buttons["albumUploader-00000000-0000-0000-0000-000000000001"];XCTAssertTrue(label.waitForExistence(timeout:15));label.tap();let count=app.staticTexts["albumCounter"];XCTAssertTrue(count.waitForExistence(timeout:10));XCTAssertEqual(count.label,"1 / 2 · 可继续加载");app.buttons["albumNext"].tap();XCTAssertTrue(count.label.hasPrefix("2 / 2"));app.buttons["albumNext"].tap();let three=NSPredicate(format:"label == %@","3 / 3");expectation(for:three,evaluatedWith:count);waitForExpectations(timeout:10);XCTAssertFalse(app.staticTexts.containing(NSPredicate(format:"label CONTAINS %@","合成乙上传")).firstMatch.exists);XCTAssertFalse(app.buttons["albumNext"].isEnabled);let proof=XCTAttachment(screenshot:app.screenshot());proof.name="personal-album-paginated";proof.lifetime = .keepAlways;add(proof);app.buttons["pageBack"].tap();XCTAssertTrue(label.waitForExistence(timeout:10))}
}


final class CheckinAutomaticRefreshTests:XCTestCase {
 func testOpenTeamListUpdatesQuestionToPassWithoutReopening() {
  continueAfterFailure=false
  let app=XCUIApplication();app.launchArguments=["--synthetic-ui","--team-auto-confirm"];app.launch()
  XCTAssertTrue(app.buttons["tab-2"].waitForExistence(timeout:15));app.buttons["tab-2"].tap()
  XCTAssertTrue(app.buttons["列表"].waitForExistence(timeout:15));app.buttons["列表"].tap()
  let pending=app.buttons.matching(NSPredicate(format:"label CONTAINS %@ AND label CONTAINS %@","合成测试成员","待确认")).firstMatch
  XCTAssertTrue(pending.waitForExistence(timeout:10))
  let passed=app.buttons.matching(NSPredicate(format:"label CONTAINS %@ AND label CONTAINS %@ AND label CONTAINS %@","合成测试成员","工作计划","合格")).firstMatch
  XCTAssertTrue(passed.waitForExistence(timeout:12),"已打开的列表必须自动反映 OCR 的最终判定")
  let proof=XCTAttachment(screenshot:app.screenshot());proof.name="team-auto-question-to-pass";proof.lifetime = .keepAlways;add(proof)
 }
}

final class HomeworkDetailLayoutTests:XCTestCase {
 func testVideoDetailDisplaysFullUploadTime() {
  let app = XCUIApplication()
  app.launchArguments = ["--video-edition-ui"]
  app.launch()
  let time = app.staticTexts["assignmentUploadTime"]
  XCTAssertTrue(time.waitForExistence(timeout: 15))
  XCTAssertEqual(time.label, "已按时提交 · 上传时间 2026-10-22 08:00:00")
  XCTAssertTrue(app.buttons["播放视频"].exists)
 }
 func testVideoDetailOpensClipWithAudioTrack() throws {
  guard let fixture = ProcessInfo.processInfo.environment["ZZD_VIDEO_TEST_FILE"] else {
   throw XCTSkip("Provide a synthetic MP4 with an audio track via ZZD_VIDEO_TEST_FILE")
  }
  let app = XCUIApplication()
  app.launchArguments = ["--video-edition-ui"]
  app.launchEnvironment["ZZD_VIDEO_TEST_FILE"] = fixture
  app.launch()
  let play = app.buttons["播放视频"]
  XCTAssertTrue(play.waitForExistence(timeout: 15))
  play.tap()
  XCTAssertTrue(app.buttons["全屏查看"].waitForExistence(timeout: 10))
  XCTAssertFalse(app.buttons["重新读取原件"].exists)
 }
 func testSamePageAndPinnedReviewSwitchTogether(){
  continueAfterFailure=false;let app=XCUIApplication();app.launchArguments=["--homework-detail-ui"];app.launch()
  XCTAssertTrue(app.staticTexts["原作业"].waitForExistence(timeout:20));XCTAssertFalse(app.segmentedControls.firstMatch.exists)
  let approve=app.buttons["确认通过"];XCTAssertTrue(approve.waitForExistence(timeout:10));XCTAssertTrue(approve.isHittable);XCTAssertTrue(app.buttons["无效"].isHittable)
  app.swipeUp();XCTAssertTrue(app.staticTexts["解析文字"].waitForExistence(timeout:5));XCTAssertTrue(approve.isHittable)
  app.buttons["退回更正"].tap();XCTAssertTrue(app.buttons["下一步"].waitForExistence(timeout:5));XCTAssertFalse(app.buttons["下一步"].isEnabled)
  app.textFields.firstMatch.tap();app.textFields.firstMatch.typeText("日期待核");XCTAssertTrue(app.buttons["下一步"].isEnabled);app.buttons["取消"].tap()
  app.swipeDown();app.swipeDown();app.buttons["第2份"].tap();app.swipeUp();XCTAssertTrue(app.staticTexts["第二份解析文字，仅属于第二份附件。"].waitForExistence(timeout:5));XCTAssertTrue(approve.isHittable)
  let proof=XCTAttachment(screenshot:app.screenshot());proof.name="detail-second-source-pinned-review";proof.lifetime = .keepAlways;add(proof)
 }
 func testFailedSourceKeepsAllPinnedReviewActions(){let app=XCUIApplication();app.launchArguments=["--homework-detail-ui","--detail-failed"];app.launch();XCTAssertTrue(app.staticTexts["✕ 核验未通过"].waitForExistence(timeout:20));let approve=app.buttons["确认通过"],reject=app.buttons["退回更正"];XCTAssertTrue(approve.isHittable);XCTAssertTrue(reject.isHittable);XCTAssertTrue(app.buttons["无效"].isHittable);app.swipeUp();XCTAssertTrue(approve.isHittable);XCTAssertTrue(reject.isHittable);approve.tap();XCTAssertTrue(app.alerts["确认这份作业合格？"].waitForExistence(timeout:5));app.alerts.buttons["取消"].tap();let proof=XCTAttachment(screenshot:app.screenshot());proof.name="failed-source-pinned-review-actions";proof.lifetime = .keepAlways;add(proof)}
 func testOrdinaryMemberCannotReview(){let app=XCUIApplication();app.launchArguments=["--homework-detail-ui","--detail-readonly"];app.launch();XCTAssertTrue(app.staticTexts["原作业"].waitForExistence(timeout:20));XCTAssertFalse(app.buttons["确认通过"].exists);XCTAssertFalse(app.buttons["退回更正"].exists);XCTAssertFalse(app.buttons["无效"].exists)}
}

final class ChatMediaAndMentionsTests: XCTestCase {
 func testGroupDocumentOpensWithoutAskingToSave() {
  continueAfterFailure = false
  let app = XCUIApplication()
  app.launchArguments = ["--synthetic-ui", "--chat-document-ui"]
  app.launch()
  let document = app.buttons.containing(.staticText, identifier: "合成群聊文档.txt").firstMatch
  XCTAssertTrue(document.waitForExistence(timeout: 20))
  document.tap()
  XCTAssertTrue(app.buttons["用 App 打开"].waitForExistence(timeout: 15))
  XCTAssertFalse(app.buttons["保存文件"].exists)
  let proof = XCTAttachment(screenshot: app.screenshot())
  proof.name = "chat-document-open"
  proof.lifetime = .keepAlways
  add(proof)
 }

 func testReturningFromVideoKeepsItsMessageVisible() {
  let app = XCUIApplication()
  app.launchArguments = ["--synthetic-ui", "--chat-video-return-ui"]
  app.launch()
  let video = app.buttons["历史视频.mp4"]
  let input = app.descendants(matching: .any).matching(identifier: "chat-message-input").firstMatch
  XCTAssertTrue(input.waitForExistence(timeout: 20))
  for _ in 0..<5 where !video.isHittable { app.swipeDown() }
  XCTAssertTrue(video.isHittable)
  video.tap()
  let back = app.buttons["pageBack"]
  XCTAssertTrue(back.waitForExistence(timeout: 10))
  back.tap()
  XCTAssertTrue(video.waitForExistence(timeout: 10))
  XCTAssertTrue(video.isHittable)
 }

 func testGroupMentionPickerInsertsEveryone() {
  continueAfterFailure = false
  let app = XCUIApplication()
  app.launchArguments = ["--synthetic-ui"]
  app.launch()
  let input = app.descendants(matching: .any).matching(identifier: "chat-message-input").firstMatch
  XCTAssertTrue(input.waitForExistence(timeout: 20))
  input.tap()
  let openMentions = app.buttons["chat-open-mentions"]
  XCTAssertTrue(openMentions.waitForExistence(timeout: 10))
  openMentions.tap()
  let everyone = app.buttons["chat-mention-everyone"]
  XCTAssertTrue(everyone.waitForExistence(timeout: 10))
  everyone.tap()
  XCTAssertTrue((input.value as? String)?.hasSuffix("@所有人 ") == true)
 }
}
