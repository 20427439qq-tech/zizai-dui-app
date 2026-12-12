package cn.goodsilk.zzdoa

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
internal fun ChatQuotedMessage(reply:JSONObject,api:ArchiveApi,imported:Boolean,onLocate:()->Unit){
 val image=reply.optJSONObject("referenceImage")?.let(::chatAsset)
 var failure by remember(image?.id,image?.sha256,image?.previewSha256){mutableStateOf(false)}
 val bitmap by rememberChatPreview<Bitmap>(image?.id.orEmpty(),image?.sha256.orEmpty(),api.member?.id,image?.previewAvailable==true,image?.previewSha256.orEmpty()){
  failure=false
  try{val file=api.download(image!!,{_,_->},true,true);val decoded=withContext(Dispatchers.IO){BitmapFactory.decodeFile(file.path)};if(decoded==null)failure=true;decoded}
  catch(e:CancellationException){throw e}catch(_:Exception){failure=true;null}
 }
 // attachmentNames is a string array, unlike regular JSON object row arrays.
 val names=reply.optJSONArray("attachmentNames")?.let{a->(0 until a.length()).joinToString("、"){a.optString(it)}}.orEmpty()
 val text=reply.optString("text").ifBlank{names}
 val isImage=reply.optString("targetKind")=="image"&&reply.optString("text")!="原消息已撤回"
 ChatQuotedMessageFrame(reply.optString("senderName"),text,imported,reply.optString("messageCode"),isImage,bitmap,
  if(failure)"引用图片读取失败"else if(isImage&&image==null)"引用图片待核"else if(isImage&&bitmap==null)"引用图片加载中"else "",onLocate)
}

@Composable
internal fun ChatQuotedMessageFrame(sender:String,text:String,imported:Boolean,code:String,imageExpected:Boolean,
 bitmap:Bitmap?,imageState:String,onLocate:()->Unit){
 Row(Modifier.widthIn(max=244.dp).padding(horizontal=10.dp,vertical=6.dp)
  .background(Color(0xFFEDEDED),RoundedCornerShape(4.dp)).clickable(onClick=onLocate)
  .semantics{contentDescription="定位引用消息"}.padding(8.dp),verticalAlignment=Alignment.CenterVertically){
  Column(Modifier.weight(1f)){
   Text(if(imported)"$sender："else "引用 $sender · $code",fontSize=13.sp,color=OaPalette.TextSub)
   if(text.isNotBlank())Text(text,fontSize=14.sp,maxLines=3)
   else if(!imageExpected)Text("附件消息",fontSize=14.sp,maxLines=3)
   if(imageState.isNotBlank())Text(imageState,fontSize=13.sp,color=OaPalette.TextSub)
  }
  if(imageExpected&&bitmap!=null){Spacer(Modifier.width(8.dp));Image(bitmap.asImageBitmap(),"引用原图缩略图",
   Modifier.size(48.dp).clip(RoundedCornerShape(3.dp)),contentScale=ContentScale.Fit)}
 }
}
