#if DEBUG && os(iOS)
import SwiftUI
import ZzdCore
// Read-only rendering fixture. No model restore or network transport is used.
struct AssistantMarkdownFixture: View {
  private let document = try! JSONDecoder().decode(JSON.self, from: Data(#"""
{
  "format": "markdown",
  "source": "## 乐捐**已到账**\n\n**金额：****1,000.00元**\n\n**当前余额：****12,800.00元**\n\n**状态：****已收款**\n\n- **工作计划****：**10月20日\n\n- **一万步****：**10月20日\n\n> @合成队友 感谢你的支持，让同行更有温度。",
  "blocks": [
    {
      "kind": "heading",
      "level": 2,
      "runs": [
        {
          "text": "乐捐"
        },
        {
          "text": "已到账",
          "bold": true
        }
      ]
    },
    {
      "kind": "paragraph",
      "runs": [
        {
          "text": "金额：",
          "bold": true
        },
        {
          "text": "1,000.00元",
          "bold": true
        }
      ]
    },
    {
      "kind": "paragraph",
      "runs": [
        {
          "text": "当前余额：",
          "bold": true
        },
        {
          "text": "12,800.00元",
          "bold": true
        }
      ]
    },
    {
      "kind": "paragraph",
      "runs": [
        {
          "text": "状态：",
          "bold": true
        },
        {
          "text": "已收款",
          "bold": true
        }
      ]
    },
    {
      "kind": "list",
      "marker": "•",
      "runs": [
        {
          "text": "工作计划",
          "bold": true
        },
        {
          "text": "：",
          "bold": true
        },
        {
          "text": "10月20日"
        }
      ]
    },
    {
      "kind": "list",
      "marker": "•",
      "runs": [
        {
          "text": "一万步",
          "bold": true
        },
        {
          "text": "：",
          "bold": true
        },
        {
          "text": "10月20日"
        }
      ]
    },
    {
      "kind": "quote",
      "runs": [
        {
          "text": "@合成队友",
          "memberId": "synthetic-peer",
          "name": "合成队友"
        },
        {
          "text": " 感谢你的支持，让同行更有温度。"
        }
      ]
    }
  ]
}
"""#.utf8))
  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 16) {
        Text("合成排版验收 · 不连接正式服务器").font(.system(size: 13)).foregroundStyle(Oa.sub)
        Text("自在账房 · AI").font(.system(size: 14))
        AssistantMarkdownText(document: document, member: "synthetic-peer").padding(14).background(.white, in: RoundedRectangle(cornerRadius: 12))
      }.padding(16)
    }.background(Oa.page)
  }
}
#endif
