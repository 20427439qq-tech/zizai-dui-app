import XCTest
@testable import ZzdCore

final class ChatChromeScrollTests: XCTestCase {
  func testHideRevealAndIgnoreSmallMovement() {
    var chrome = ChatChromeScroll()
    chrome.drag(to: -8)
    XCTAssertTrue(chrome.visible)
    chrome.drag(to: -20)
    XCTAssertFalse(chrome.visible)
    chrome.endDrag()
    chrome.drag(to: 8)
    XCTAssertFalse(chrome.visible)
    chrome.drag(to: 20)
    XCTAssertTrue(chrome.visible)
  }

  func testReversalWithinOneDragAndFreshGesture() {
    var chrome = ChatChromeScroll()
    chrome.drag(to: -40)
    XCTAssertFalse(chrome.visible)
    chrome.drag(to: -25)
    XCTAssertTrue(chrome.visible)
    chrome.endDrag()
    chrome.drag(to: -13)
    XCTAssertFalse(chrome.visible)
    chrome.endDrag()
    chrome.drag(to: 2)
    XCTAssertFalse(chrome.visible)
  }
}
