package cn.goodsilk.zzdoa

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject

internal fun coverAsset(p:JSONObject)=Asset(p.getString("coverId"),p.getString("originalName"),p.getString("contentType"),p.getLong("byteSize"),p.getString("sha256"),"activity_cover",p.getString("status"),null)
@Composable fun ActivityCoverImage(api:ArchiveApi,cover:JSONObject,modifier:Modifier=Modifier){
 var bitmap by remember(cover.getString("coverId")){mutableStateOf<Bitmap?>(null)}
 var error by remember(cover.getString("coverId")){mutableStateOf(false)};var retry by remember{mutableIntStateOf(0)}
 LaunchedEffect(cover.getString("coverId"),retry){error=false;try{val f=api.download(coverAsset(cover),{_,_->},false,preview=true,cover=true);bitmap=withContext(Dispatchers.IO){BitmapFactory.decodeFile(f.path)}?:throw java.io.IOException("封面无法显示")}catch(e:CancellationException){throw e}catch(_:Exception){error=true}}
 Box(modifier.fillMaxWidth().aspectRatio(16f/9f).background(OaPalette.PageBg),contentAlignment=Alignment.Center){
  val ready=bitmap
  if(ready!=null)Image(ready.asImageBitmap(),"活动封面",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
  else if(error)TextButton({retry++}){Text("重新加载封面")}
  else CircularProgressIndicator(Modifier.size(24.dp),strokeWidth=2.dp)
 }
}
