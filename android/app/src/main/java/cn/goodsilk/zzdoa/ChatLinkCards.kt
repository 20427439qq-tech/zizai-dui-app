package cn.goodsilk.zzdoa
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

@Composable fun ChatLinkCards(api:ArchiveApi,conversation:String,message:String,text:String,demo:Boolean,onOpen:(String)->Unit,onLongPress:()->Unit,onSelect:(()->Unit)?=null){
 chatLinks(text).forEach{url->key(message,url){
  var preview by remember(api.member?.id,message,url){mutableStateOf<JSONObject?>(null)};var loading by remember(message,url){mutableStateOf(true)}
  LaunchedEffect(api.member?.id,message,url){if(demo){loading=false;return@LaunchedEffect};try{val query=ArchiveApi.ORIGIN.toHttpUrl().newBuilder().addQueryParameter("url",url).build().encodedQuery;preview=api.call("/social/conversations/$conversation/messages/$message/link-preview?$query")}catch(e:CancellationException){throw e}catch(_:Exception){}finally{loading=false}}
  ChatLinkCard(url,preview,loading,{if(onSelect!=null)onSelect()else onOpen(url)},onLongPress)
 }}
}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun ChatLinkCard(url:String,preview:JSONObject?,loading:Boolean=false,onClick:()->Unit,onLongPress:()->Unit){
 val title=preview?.optString("title")?.takeIf{it.isNotBlank()}?:if(loading)"正在读取网页…"else "网页链接"
 val description=preview?.optString("description").orEmpty();val source=preview?.optString("source")?.takeIf{it.isNotBlank()}?:runCatching{url.toHttpUrl().host}.getOrDefault("网页链接")
 val bitmap=remember(preview?.optString("thumbnail")){runCatching{val encoded=preview?.optString("thumbnail").orEmpty();require(encoded.length<=65536);val bytes=Base64.decode(encoded,Base64.DEFAULT);BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap()}.getOrNull()}
 Column(Modifier.width(244.dp).background(Color.White,RoundedCornerShape(6.dp)).combinedClickable(onClick=onClick,onLongClick=onLongPress).semantics{contentDescription="打开链接：$title"}.padding(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
  Row(verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(12.dp)){
   Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){Text(title,fontSize=16.sp,lineHeight=22.sp,fontWeight=FontWeight.Medium,color=Color(0xFF1D1D1D),maxLines=2,overflow=TextOverflow.Ellipsis);if(description.isNotBlank())Text(description,fontSize=13.sp,lineHeight=18.sp,color=OaPalette.TextSub,maxLines=2,overflow=TextOverflow.Ellipsis)}
   if(bitmap!=null)Image(bitmap,null,Modifier.size(56.dp),contentScale=ContentScale.Crop)else Box(Modifier.size(56.dp).background(Color(0xFFF1F3F5)),contentAlignment=Alignment.Center){Text("↗",fontSize=28.sp,color=Color(0xFF8E99A5))}
  }
  HorizontalDivider(color=OaPalette.Line)
  Text("⌁  $source",fontSize=13.sp,color=OaPalette.TextSub,maxLines=1,overflow=TextOverflow.Ellipsis)
 }
}
