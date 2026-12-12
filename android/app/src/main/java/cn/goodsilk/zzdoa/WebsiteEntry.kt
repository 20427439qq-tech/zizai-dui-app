package cn.goodsilk.zzdoa
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject
internal fun validatedWebsiteUrl(raw:String):Uri{val u=Uri.parse(raw);require(u.scheme=="https"&&u.host=="zzd.goodsilk.cn"&&u.port==-1&&u.encodedPath=="/open-from-oa"&&u.userInfo==null&&u.query==null&&u.fragment?.startsWith("ticket=")==true){"网站认证链接无效"};return u}
@Composable fun WebsiteEntry(api:ArchiveApi,me:Member,demo:Boolean,compact:Boolean=false){
 val context=LocalContext.current;val scope=rememberCoroutineScope();var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")}
 val openWebsite:()->Unit={if(!busy)scope.launch{busy=true;error="";try{val uri=if(demo)Uri.parse(ArchiveApi.ORIGIN+"/?demo=1")else{require(api.member?.id==me.id){"登录身份已变化，请重新登录"};val r=api.call("/auth/web-handoff","POST",JSONObject());require(api.member?.id==me.id){"登录身份已变化，请重新登录"};validatedWebsiteUrl(r.getString("url"))};context.startActivity(Intent(Intent.ACTION_VIEW,uri))}catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}finally{busy=false}}}
 if(compact)TextButton(openWebsite,enabled=!busy){Text(if(busy)"认证中…"else "网页版")}else OutlinedButton(openWebsite,enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(if(busy)"正在认证…"else "打开作业网站")}
 if(error.isNotBlank())if(compact)AlertDialog(onDismissRequest={error=""},title={Text("无法打开网站")},text={Text(error)},confirmButton={TextButton({error=""}){Text("确定")}})else ErrorLine(error)
 if(!compact)Text(if(demo)"仅打开网站演示"else "使用当前OA身份直接进入网站",fontSize=13.sp,color=OaPalette.TextSub)
}
