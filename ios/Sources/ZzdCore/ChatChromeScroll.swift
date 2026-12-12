/// Tracks user drags only. Automatic tail anchoring must not hide the chat controls.
public struct ChatChromeScroll {
  public private(set) var visible = true
  private var lastTranslation = 0.0
  private var distance = 0.0
  public init() {}

  public mutating func drag(to translation: Double) {
    let delta = translation - lastTranslation
    lastTranslation = translation
    if delta * distance < 0 { distance = 0 }
    distance += delta
    if distance >= 12 { visible = true; distance = 0 }
    if distance <= -12 { visible = false; distance = 0 }
  }

  public mutating func endDrag() {
    lastTranslation = 0
    distance = 0
  }
}
