package cn.goodsilk.zzdoa

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

class CapturedGlyphTextTest {
 private val png="iVBORw0KGgoAAAANSUhEUgAAACAAAAAgCAYAAABzenr0AAAAR0lEQVR4AcXBAQEAIAyAME4Us1jStD4G25x3PyGJSUxiEpOYxCQmMYlJTGISk5jEJCYxiUlMYhKTmMQkJjGJSUxiEpOYxCS2L8ICPonwqXEAAAAASUVORK5CYII="
 private fun body():MutableMap<String,Any> {
  val digest=MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(png)).joinToString(""){"%02x".format(it)}
  return mutableMapOf("version" to 1,"kind" to "captured_inline_emoji","runs" to listOf(
   mutableMapOf<String,Any>("kind" to "text","text" to "保留原文"),
   mutableMapOf<String,Any>("kind" to "glyph","width" to 32,"height" to 32,"pngBase64" to png,"sha256" to digest),
   mutableMapOf<String,Any>("kind" to "text","text" to "后半句")))
 }
 @Suppress("UNCHECKED_CAST") private fun glyph(b:Map<String,Any>)=(b["runs"] as List<MutableMap<String,Any>>)[1]
 @Test fun preservesTextAndGlyphOrderWithoutGuessingSemanticEmojiNames(){
  val runs=capturedGlyphRuns("保留原文\ufffc后半句",body())!!
  assertEquals(listOf("text","glyph","text"),runs.map{it.kind})
  assertEquals("保留原文",runs[0].text)
  assertArrayEquals(Base64.getDecoder().decode(png),runs[1].png)
  assertEquals("后半句",runs[2].text)
 }
 @Test fun rejectsWrongOriginalTextOrGlyphHash(){
  assertNull(capturedGlyphRuns("改过的原文\ufffc后半句",body()))
  val b=body();glyph(b)["sha256"]="0".repeat(64)
  assertNull(capturedGlyphRuns("保留原文\ufffc后半句",b))
 }
 @Test fun rejectsUnboundedImagesAndUnexpectedDimensions(){
  val b=body();glyph(b)["width"]=129
  assertNull(capturedGlyphRuns("保留原文\ufffc后半句",b))
  glyph(b)["width"]=31
  assertNull(capturedGlyphRuns("保留原文\ufffc后半句",b))
 }
}
