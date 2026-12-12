package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test

class MentionModelTest {
 private val wang=MentionPerson("w","王示例","13")
 private val bot=MentionPerson("bot","自在拾光",isBot=true)
 @Test fun triggerOnlyNewAtAtCaret(){
  assertEquals(2,newlyTypedMention("你好","你好@",3));assertEquals(1,newlyTypedMention("ab","a@b",2))
  assertNull(newlyTypedMention("a@b","a@b",2));assertNull(newlyTypedMention("a@b","@b",1));assertNull(newlyTypedMention("a","abc@x",5))
 }
 @Test fun selectionInMiddleKeepsSurroundingTextAndSeparatesBotToken(){
  val edit=insertMentions("早安@谢谢",2,3,listOf(wang,bot))!!
  assertEquals("早安 @王示例 @自在拾光 谢谢",edit.text);assertEquals(edit.text.indexOf("谢谢"),edit.cursor)
 }
 @Test fun insertAtSelectionSupportsQuickAiChipAndEmoji(){
  val e=insertMentions("🙂今天",2,2,listOf(bot))!!;assertEquals("🙂 @自在拾光 今天",e.text)
  assertEquals("@王示例 ",insertMentions("旧文字",0,3,listOf(wang))!!.text)
 }
 @Test fun neverTruncateNamesOrLoseTextAtLimit(){
  assertNull(insertMentions("a".repeat(3999)+"@",3999,4000,listOf(wang)))
  assertNull(insertMentions("@",0,1,emptyList()));assertEquals("@王示例 ",insertMentions("@",0,1,listOf(wang,wang))!!.text)
 }
 @Test fun namesGroupAndSearchDynamicallyByChineseInitialAndStudentNumber(){
  assertEquals("W",mentionInitial("王示例"));assertEquals("G",mentionInitial("龚示例"));assertEquals("D",mentionInitial("杜示例"));assertEquals("Z",mentionInitial("自在拾光"));assertEquals("#",mentionInitial("🙂"))
  val people=listOf(bot,wang,MentionPerson("d","杜示例"))
  assertEquals(listOf("D","W","Z"),mentionGroups(people).keys.toList());assertEquals(listOf(wang),mentionGroups(people,"13").values.flatten());assertEquals(listOf(bot),mentionGroups(people,"拾光").values.flatten())
 }
 @Test fun serverMentionRangesValidateUtf16AndCannotHighlightForgedOrOverlappingText(){
  val value="🙂 @王示例 请看";val valid=MessageMention("w","王示例",3,6)
  assertEquals(listOf(valid),validMessageMentions(value,listOf(valid,MessageMention("bad","杜示例",3,6),MessageMention("x","王示例",-1,6),MessageMention("x","王示例",3,999))))
  assertTrue(validMessageMentions(value,listOf(MessageMention("w","王示例",2,5))).isEmpty())
 }

}
