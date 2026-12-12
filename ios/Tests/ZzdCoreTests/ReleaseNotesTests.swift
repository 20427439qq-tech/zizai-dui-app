import XCTest
@testable import ZzdCore

final class ReleaseNotesTests: XCTestCase {
    private func data(_ package: String, _ codes: [Int]) throws -> Data {
        try JSONSerialization.data(withJSONObject:["packageName":package,"history":codes.map {
            ["versionCode":$0,"versionName":"0.1.\($0)","date":"2026-10-20","notes":["original note \($0)"]]
        }])
    }
    func testInheritsAPKHistoryAndCountsFirstRecordAsBaseline() throws {
        let android = try data("cn.goodsilk.zzdoa",[53,3])
        let ios = try data("cn.goodsilk.zzdoa.ios",[2,1])
        let catalog = try ReleaseNotesCatalog(android:android,ios:ios,installedVersion:"0.1.2",installedBuild:2)
        XCTAssertEqual(catalog.updateCount,3)
        XCTAssertEqual(catalog.android.map(\.versionName),["0.1.53","0.1.3"])
        XCTAssertEqual(catalog.android[1].notes,["original note 3"])
        XCTAssertEqual(catalog.ios[0].date,"2026-10-20")
    }
    func testFutureIOSRecordsAreNotShownByOlderInstalledBuild() throws {
        let catalog = try ReleaseNotesCatalog(android:data("cn.goodsilk.zzdoa",[3]),
            ios:data("cn.goodsilk.zzdoa.ios",[3,2,1]),installedVersion:"0.1.2",installedBuild:2)
        XCTAssertEqual(catalog.ios.map(\.versionCode),[2,1])
        XCTAssertEqual(catalog.updateCount,2)
    }
    func testMissingCurrentNoteAndDuplicateBuildAreRejected() throws {
        let android = try data("cn.goodsilk.zzdoa",[3])
        XCTAssertThrowsError(try ReleaseNotesCatalog(android:android,ios:data("cn.goodsilk.zzdoa.ios",[1]),installedVersion:"0.1.2",installedBuild:2))
        XCTAssertThrowsError(try ReleaseNotesCatalog(android:android,ios:data("cn.goodsilk.zzdoa.ios",[2,2]),installedVersion:"0.1.2",installedBuild:2))
    }
}
