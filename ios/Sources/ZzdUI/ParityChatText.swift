#if os(iOS)
  import SwiftUI
  import ZzdCore

  struct AssistantMarkdownText: View {
    let document: JSON
    let member: String
    var query: String = ""
    private func rich(_ block: JSON) -> AttributedString {
      var result = AttributedString()
      let heading = block.s("kind") == "heading"
      let size: Double = heading ? ((block["level"].int ?? 3) <= 2 ? 20 : 18) : (block.s("kind") == "code" ? 14 : 16)
      for run in block["runs"].rows ?? [] {
        var piece = markedChatText(run.s("text"), query: query)
        let mentioned = !run.s("memberId").isEmpty
        piece.font = .system(size: size, weight: heading || run.yes("bold") || mentioned ? .bold : .regular, design: run.yes("code") ? .monospaced : .default)
        if run.yes("italic") { piece.inlinePresentationIntent = .emphasized }
        if mentioned {
          piece.foregroundColor = Color(hex: 0x1763AE)
          if run.s("memberId") == member { piece.backgroundColor = Color(hex: 0xFFE6AF) }
        }
        if let url = URL(string: run.s("url")), ["http", "https"].contains(url.scheme ?? "") { piece.link = url }
        result.append(piece)
      }
      // Search may span multiple styled runs (for example a bold label plus an
      // amount). Apply the final highlight against the complete visible block.
      if !query.isEmpty {
        let visible = String(result.characters)
        let ns = visible as NSString
        var rest = NSRange(location: 0, length: ns.length)
        while rest.length > 0 {
          let found = ns.range(of: query, options: .caseInsensitive, range: rest)
          if found.location == NSNotFound || found.length == 0 { break }
          if let range = Range(found, in: visible) {
            let lower = result.characters.index(result.startIndex, offsetBy: visible.distance(from: visible.startIndex, to: range.lowerBound))
            let upper = result.characters.index(result.startIndex, offsetBy: visible.distance(from: visible.startIndex, to: range.upperBound))
            result[lower..<upper].backgroundColor = Color(hex: 0xFFE6AF)
          }
          rest = NSRange(location: found.location + found.length, length: ns.length - found.location - found.length)
        }
      }
      return result
    }
    var body: some View {
      VStack(alignment: .leading, spacing: 9) {
        ForEach(Array((document["blocks"].rows ?? []).enumerated()), id: \.offset) { _, block in
          switch block.s("kind") {
          case "divider": Divider()
          case "list":
            HStack(alignment: .top, spacing: 8) {
              Text(block.s("marker", "•")).font(.system(size: 16))
              Text(rich(block)).lineSpacing(4)
            }
          case "quote":
            HStack(alignment: .top, spacing: 8) {
              RoundedRectangle(cornerRadius: 1).fill(Color(hex: 0xBCC9D9)).frame(width: 3, height: 24)
              Text(rich(block)).lineSpacing(4).foregroundStyle(Oa.sub)
            }.padding(8).background(Color(hex: 0xF3F5F8), in: RoundedRectangle(cornerRadius: 4))
          case "code":
            Text(rich(block)).lineSpacing(3).padding(8).background(Color(hex: 0xF0F1F4), in: RoundedRectangle(cornerRadius: 4))
          default: Text(rich(block)).lineSpacing(4)
          }
        }
      }.frame(maxWidth: .infinity, alignment: .leading)
    }
  }

  func markedChatText(
    _ value: String, query: String = "", mentions: [JSON] = [], member: String = ""
  ) -> AttributedString {
    let ns = value as NSString
    var matches: [NSRange] = []
    if !query.isEmpty {
      var rest = NSRange(location: 0, length: ns.length)
      while rest.length > 0 {
        let found = ns.range(of: query, options: .caseInsensitive, range: rest)
        if found.location == NSNotFound || found.length == 0 { break }
        matches.append(found)
        let end = found.location + found.length
        rest = NSRange(location: end, length: ns.length - end)
      }
    }
    let spans: [(NSRange, Bool)] = mentions.compactMap { r in
      guard let start = r["start"].int, let end = r["end"].int, start >= 0, end > start,
        end <= ns.length, !r.s("memberId").isEmpty
      else { return nil }
      let range = NSRange(location: start, length: end - start)
      guard Range(range, in: value) != nil, ns.substring(with: range) == "@" + r.s("name") else {
        return nil
      }
      return (range, r.s("memberId") == member)
    }
    var edges: Set<Int> = [0, ns.length]
    for r in matches + spans.map(\.0) {
      edges.insert(r.location)
      edges.insert(r.location + r.length)
    }
    let points = edges.sorted()
    var result = AttributedString()
    for i in 0..<max(0, points.count - 1) {
      let a = points[i]
      let b = points[i + 1]
      guard b > a else { continue }
      let range = NSRange(location: a, length: b - a)
      var piece = AttributedString(ns.substring(with: range))
      let mention = spans.first { $0.0.location <= a && $0.0.location + $0.0.length >= b }
      let highlighted = matches.contains { $0.location <= a && $0.location + $0.length >= b }
      if highlighted || mention?.1 == true { piece.backgroundColor = Color(hex: 0xFFE6AF) }
      if mention != nil { piece.foregroundColor = Color(hex: 0x1763AE) }
      if highlighted || mention != nil { piece.font = .system(size: 16, weight: .semibold) }
      result.append(piece)
    }
    return result
  }
#endif
