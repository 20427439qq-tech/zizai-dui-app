import XCTest
@testable import ZzdCore
final class ArchivePresentationTests: XCTestCase {
    func testFilenameParsingIsNeverPresentedAsAudioTranscript() {
        let row:JSON = .object(["assignmentType":.string("chant_audio"),"processing":.object(["items":.array([.object(["status":.string("done"),"engine":.string("filename-parser-v1"),"text":.string("07+念经+20261020")])])])])
        XCTAssertEqual(ArchivePresentation.preview(row), "暂无转写文字，可播放原录音")
    }
    func testRealRecognitionExcerptAndPendingState() {
        let recognized:JSON = .object(["processing":.object(["items":.array([.object(["status":.string("done"),"text":.string("工作\n  计划")])])])])
        XCTAssertEqual(ArchivePresentation.preview(recognized), "工作 计划")
        let pending:JSON = .object(["processing":.object(["items":.array([.body(["status":"running"])])])])
        XCTAssertEqual(ArchivePresentation.preview(pending), "文字识别中…")
    }
}
