import Foundation

public enum ArchivePresentation {
    public static func preview(_ assignment: JSON) -> String {
        let items = assignment["processing"]["items"].rows ?? []
        if let found = items.first(where: { $0["status"].text == "done" && $0["engine"].text != "filename-parser-v1" && $0["text"].text?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false }), let text = found["text"].text {
            return String(text.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ").prefix(120))
        }
        if items.contains(where: { ["queued", "running", "retry"].contains($0["status"].text ?? "") }) { return "文字识别中…" }
        if items.contains(where: { ["failed", "blocked"].contains($0["status"].text ?? "") }) { return "文字暂未识别成功，可查看原作业" }
        return assignment["assignmentType"].text == "chant_audio" ? "暂无转写文字，可播放原录音" : "暂无识别文字，可查看原作业"
    }
}
