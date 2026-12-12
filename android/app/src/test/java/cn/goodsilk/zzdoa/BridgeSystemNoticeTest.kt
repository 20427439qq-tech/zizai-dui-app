package cn.goodsilk.zzdoa

import org.junit.Assert.*
import org.junit.Test

class BridgeSystemNoticeTest {
 @Test fun sourceRecallUsesCurrentMemberNameWithoutChangingTheSourceText(){
  val original="\"微信昵称\" 撤回了一条消息"
  assertEquals("\"正式姓名\" 撤回了一条消息",bridgeSystemNotice("system",original,"微信昵称","正式姓名"))
  assertEquals("\"微信昵称\" 撤回了一条消息",original)
 }
 @Test fun ordinaryTextUnknownSystemAndMismatchedIdentityAreNotRecallNotices(){
  val raw="\"微信昵称\" 撤回了一条消息"
  assertNull(bridgeSystemNotice("text",raw,"微信昵称","正式姓名"))
  assertNull(bridgeSystemNotice(null,raw,"微信昵称","正式姓名"))
  assertNull(bridgeSystemNotice("system",raw,"另一个人","正式姓名"))
  assertNull(bridgeSystemNotice("system","请撤回之前的消息","微信昵称","正式姓名"))
  assertNull(bridgeSystemNotice("system",raw,"微信昵称",""))
 }
}
