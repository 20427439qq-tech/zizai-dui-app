package cn.goodsilk.zzdoa

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.em
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64

internal data class CapturedGlyphRun(val kind:String,val text:String="",val png:ByteArray=byteArrayOf(),
 val sha256:String="",val width:Int=0,val height:Int=0)

/** Source glyph pixels carry no invented emoji label and are not original media. */
internal fun capturedGlyphRuns(value:String,body:JSONObject?):List<CapturedGlyphRun>?=runCatching {
 require(body!=null)
 val array=body.getJSONArray("runs")
 capturedGlyphRuns(value,mapOf("version" to body.getInt("version"),"kind" to body.getString("kind"),
  "runs" to (0 until array.length()).map{i->val r=array.getJSONObject(i)
   if(r.getString("kind")=="text")mapOf("kind" to "text","text" to r.getString("text"))else
    mapOf("kind" to r.getString("kind"),"width" to r.getInt("width"),"height" to r.getInt("height"),
     "pngBase64" to r.getString("pngBase64"),"sha256" to r.getString("sha256"))}))
}.getOrNull()

/** Pure validator; Android JSON adaptation is exercised by native rendering tests. */
internal fun capturedGlyphRuns(value:String,body:Map<String,Any>?):List<CapturedGlyphRun>?=runCatching {
 require(body!=null&&body["version"]==1&&body["kind"]=="captured_inline_emoji")
 val array=body["runs"] as List<*>;require(array.size in 1..128)
 var total=0;var glyphs=0
 val runs=array.map{item->
  val row=item as Map<*,*>
  if(row["kind"]=="text"){
   val text=row["text"] as String;require(text.isNotEmpty()&&!text.contains('\ufffc'));CapturedGlyphRun("text",text)
  }else{
   require(row["kind"]=="glyph")
   val width=row["width"] as Int;val height=row["height"] as Int;require(width in 1..128&&height in 1..128)
   val encoded=row["pngBase64"] as String;require(encoded.length<=43692)
   val bytes=Base64.getDecoder().decode(encoded);total+=bytes.size
   require(bytes.size in 33..32768&&total<=262144&&Base64.getEncoder().encodeToString(bytes)==encoded)
   require(bytes.take(8).toByteArray().contentEquals(byteArrayOf(-119,80,78,71,13,10,26,10)))
   require(String(bytes,12,4,Charsets.US_ASCII)=="IHDR"&&ByteBuffer.wrap(bytes,16,8).let{it.int==width&&it.int==height})
   val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
   require(hash==row["sha256"]);glyphs++;CapturedGlyphRun("glyph",png=bytes,sha256=hash,width=width,height=height)
  }
 }
 require(glyphs>0&&runs.joinToString(""){if(it.kind=="text")it.text else "\ufffc"}==value)
 runs
}.getOrNull()

@Composable
internal fun capturedGlyphContent(runs:List<CapturedGlyphRun>?):Map<String,InlineTextContent>{
 return remember(runs){runs.orEmpty().mapIndexedNotNull{i,r->if(r.kind!="glyph")null else{
  val bitmap=BitmapFactory.decodeByteArray(r.png,0,r.png.size)
  val side=maxOf(r.width,r.height)
  "native-glyph-$i" to InlineTextContent(Placeholder((1.1f*r.width/side).em,(1.1f*r.height/side).em,PlaceholderVerticalAlign.TextCenter)){
   if(bitmap!=null)Image(bitmap.asImageBitmap(),"微信原生表情",Modifier,contentScale=ContentScale.Fit)
  }
 }}.toMap()}
}
