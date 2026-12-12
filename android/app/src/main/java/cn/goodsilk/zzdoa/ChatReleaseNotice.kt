package cn.goodsilk.zzdoa
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable fun ChatReleaseNotice(row:JSONObject){
 val notice=row.optJSONObject("releaseNotice")
 if(!row.optBoolean("senderIsBot")||notice==null||notice.optString("platform") !in listOf("android","ios")||notice.optJSONArray("releaseNotes")==null)return
 var open by remember(notice.toString()){mutableStateOf(false)}
 TextButton({open=true}){Text("查看升级说明",fontSize=15.sp)}
 if(open)FullPage("升级说明",{open=false}){
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
   Text("${if(notice.optString("platform")=="ios")"iOS"else "APK"} v${notice.optString("versionName")}",fontSize=22.sp)
   Text(Rules.displayTime(notice.optString("publishedAt")),fontSize=14.sp,color=OaPalette.TextSub)
   val notes=notice.getJSONArray("releaseNotes");for(i in 0 until notes.length())Text("• ${notes.getString(i)}",fontSize=16.sp)
   HorizontalDivider()
   Text(if(notice.optString("platform")=="ios")"iPhone请通过Mac覆盖安装更新，保留原账号和资料。"else "安卓请到“我的 → 关于与更新 → 检查更新”升级。",fontSize=15.sp)
  }
 }
}
