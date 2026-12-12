package cn.goodsilk.zzdoa
import org.junit.Assert.*
import org.junit.Test
class ChatComposerEditTest {
 @Test fun insertsAtCursorAndReplacesSelection(){assertEquals(ComposerEdit("甲😊乙",3),replaceComposerSelection("甲乙",1,1,"😊"));assertEquals(ComposerEdit("甲🎉丙",3),replaceComposerSelection("甲乙丙",1,2,"🎉"));assertNull(replaceComposerSelection("甲".repeat(4000),4000,4000,"😊"))}
 @Test fun deletesWholeEmojiClusters(){for(emoji in listOf("😊","👍🏽","🇨🇳","❤️","👨‍👩‍👧‍👦","e\u0301","1️⃣")){assertEquals(ComposerEdit("甲乙",1),eraseComposerSelection("甲${emoji}乙",1+emoji.length,1+emoji.length))}}
 @Test fun deletionHonorsSelectionAndStart(){assertEquals(ComposerEdit("甲丙",1),eraseComposerSelection("甲😊乙丙",1,4));assertEquals(ComposerEdit("甲",0),eraseComposerSelection("甲",0,0));assertEquals(ComposerEdit("🇨🇳",4),eraseComposerSelection("🇨🇳🇺🇸",8,8))}
}
