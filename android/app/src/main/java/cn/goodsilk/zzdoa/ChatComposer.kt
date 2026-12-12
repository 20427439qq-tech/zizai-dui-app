package cn.goodsilk.zzdoa

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

private enum class ComposerPanel { None,Emoji,Attachments }
internal enum class ComposerTool { Voice,Keyboard,Smile,Plus,Image,Video,Audio,File,Backspace,Copy }

@Composable internal fun ComposerIcon(tool:ComposerTool,modifier:Modifier=Modifier,color:Color=Color(0xFF333638)) {
 Canvas(modifier){val w=size.width;val h=size.height;val s=Stroke(width=2.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round,join=androidx.compose.ui.graphics.StrokeJoin.Round)
  fun line(x1:Float,y1:Float,x2:Float,y2:Float)=drawLine(color,Offset(w*x1,h*y1),Offset(w*x2,h*y2),s.width,cap=androidx.compose.ui.graphics.StrokeCap.Round)
  when(tool){
   ComposerTool.Plus->{drawCircle(color,w*.43f,style=s);line(.25f,.5f,.75f,.5f);line(.5f,.25f,.5f,.75f)}
   ComposerTool.Smile->{drawCircle(color,w*.43f,style=s);drawCircle(color,w*.045f,Offset(w*.35f,h*.37f));drawCircle(color,w*.045f,Offset(w*.65f,h*.37f));drawArc(color,0f,180f,false,Offset(w*.27f,h*.4f),Size(w*.46f,h*.31f),style=s)}
   ComposerTool.Voice->{drawCircle(color,w*.43f,style=s);drawCircle(color,w*.055f,Offset(w*.3f,h*.5f));drawArc(color,-55f,110f,false,Offset(w*.22f,h*.29f),Size(w*.35f,h*.42f),style=s);drawArc(color,-55f,110f,false,Offset(w*.15f,h*.14f),Size(w*.66f,h*.72f),style=s)}
   ComposerTool.Keyboard->{drawRoundRect(color,Offset(w*.06f,h*.2f),Size(w*.88f,h*.6f),androidx.compose.ui.geometry.CornerRadius(w*.06f),style=s);for(y in listOf(.36f,.52f))for(x in listOf(.23f,.41f,.59f,.77f))drawCircle(color,w*.025f,Offset(w*x,h*y));line(.3f,.68f,.7f,.68f)}
   ComposerTool.Image->{drawRoundRect(color,Offset(w*.1f,h*.15f),Size(w*.8f,h*.7f),androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),style=s);drawCircle(color,w*.06f,Offset(w*.67f,h*.35f));line(.12f,.72f,.38f,.44f);line(.38f,.44f,.69f,.82f)}
   ComposerTool.Video->{drawRoundRect(color,Offset(w*.06f,h*.22f),Size(w*.58f,h*.56f),androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),style=s);val p=Path().apply{moveTo(w*.64f,h*.4f);lineTo(w*.92f,h*.25f);lineTo(w*.92f,h*.75f);lineTo(w*.64f,h*.6f);close()};drawPath(p,color,style=s)}
   ComposerTool.Audio->{line(.5f,.15f,.5f,.76f);line(.5f,.15f,.79f,.24f);drawOval(color,Offset(w*.21f,h*.65f),Size(w*.29f,h*.2f))}
   ComposerTool.File->{drawRoundRect(color,Offset(w*.2f,h*.05f),Size(w*.6f,h*.9f),androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),style=s);line(.33f,.45f,.66f,.45f);line(.33f,.62f,.66f,.62f)}
   ComposerTool.Copy->{drawRoundRect(color,Offset(w*.28f,h*.24f),Size(w*.57f,h*.69f),androidx.compose.ui.geometry.CornerRadius(w*.03f),style=s);val p=Path().apply{moveTo(w*.67f,h*.08f);lineTo(w*.1f,h*.08f);lineTo(w*.1f,h*.7f)};drawPath(p,color,style=s)}
   ComposerTool.Backspace->{val p=Path().apply{moveTo(w*.06f,h*.5f);lineTo(w*.32f,h*.2f);lineTo(w*.94f,h*.2f);lineTo(w*.94f,h*.8f);lineTo(w*.32f,h*.8f);close()};drawPath(p,color,style=s);line(.48f,.37f,.72f,.63f);line(.72f,.37f,.48f,.63f)}
  }
 }
}

@Composable fun ChatComposer(
 value:TextFieldValue,onValueChange:(TextFieldValue)->Unit,focusRequester:FocusRequester,
 busy:Boolean,hasAttachment:Boolean,active:Boolean,suspended:Boolean,
 onPick:(String)->Unit,onRecorded:(android.net.Uri)->Unit,onSend:()->Unit,onError:(String)->Unit
) {
 val context=LocalContext.current;val keyboard=LocalSoftwareKeyboardController.current;val focus=LocalFocusManager.current;val scope=rememberCoroutineScope()
 var panel by remember{mutableStateOf(ComposerPanel.None)};var voice by rememberSaveable{mutableStateOf(false)}
 var recording by remember{mutableStateOf(false)};var recorder by remember{mutableStateOf<MediaRecorder?>(null)};var capture by remember{mutableStateOf<File?>(null)};var began by remember{mutableLongStateOf(0)}
 val currentRecorded by rememberUpdatedState(onRecorded);val currentError by rememberUpdatedState(onError)
 fun cancelRecording(){val r=recorder;recorder=null;recording=false;runCatching{r?.stop()};r?.release();capture?.delete();capture=null}
 fun finishRecording(){if(!recording)return;val r=recorder;recorder=null;recording=false;val f=capture;capture=null;val enough=android.os.SystemClock.elapsedRealtime()-began>=1000
  val ok=runCatching{r?.stop()}.isSuccess;r?.release()
  if(!ok||!enough||f==null||f.length()==0L){f?.delete();currentError("录音太短，请按住至少1秒");return}
  currentRecorded(FileProvider.getUriForFile(context,"${context.packageName}.files",f))
 }
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->currentError(if(granted)"麦克风已允许，请再次按住说话"else "请在系统设置中允许麦克风权限")}
 fun startRecording(){if(busy||!active||suspended)return
  if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){permission.launch(Manifest.permission.RECORD_AUDIO);return}
  val f=File(File(context.filesDir,"captures").apply{mkdirs()},"语音-${UUID.randomUUID()}.m4a")
  @Suppress("DEPRECATION") val r=if(Build.VERSION.SDK_INT>=31)MediaRecorder(context)else MediaRecorder()
  try{r.setAudioSource(MediaRecorder.AudioSource.MIC);r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);r.setAudioEncodingBitRate(96000);r.setAudioSamplingRate(44100);r.setOutputFile(f.absolutePath);r.prepare();r.start();recorder=r;capture=f;began=android.os.SystemClock.elapsedRealtime();recording=true}catch(e:Exception){r.release();f.delete();currentError("无法启动录音，请检查麦克风是否被占用")}
 }
 DisposableEffect(Unit){onDispose{cancelRecording()}}
 LaunchedEffect(active,suspended){if(!active||suspended){cancelRecording();panel=ComposerPanel.None}}
 LaunchedEffect(recording){if(recording){delay(60000);finishRecording()}}
 fun showKeyboard(){voice=false;panel=ComposerPanel.None;scope.launch{withFrameNanos{};focusRequester.requestFocus();keyboard?.show()}}
 fun open(p:ComposerPanel){cancelRecording();voice=false;focus.clearFocus();keyboard?.hide();panel=if(panel==p)ComposerPanel.None else p}
 BackHandler(panel!=ComposerPanel.None||recording){cancelRecording();panel=ComposerPanel.None}
 val emojis=listOf("微笑" to "😊","大笑" to "😄","庆祝" to "🎉","点赞" to "👍","合十" to "🙏","爱心" to "❤️","太阳" to "☀️","加油" to "💪","鼓掌" to "👏","鲜花" to "🌹","握手" to "🤝","思考" to "🤔","开心" to "😁","眨眼" to "😉","感动" to "🥹","赞叹" to "😍","笑哭" to "😂","汗颜" to "😅","拥抱" to "🤗","OK" to "👌","胜利" to "✌️","蛋糕" to "🎂","礼物" to "🎁","晚安" to "🌙")
 Column(Modifier.fillMaxWidth().background(Color(0xFFF5F6F8))){
  HorizontalDivider(thickness=.5.dp,color=Color(0xFFE3E4E6))
  Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=4.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(2.dp)){
   IconButton({cancelRecording();if(voice)showKeyboard()else{panel=ComposerPanel.None;focus.clearFocus();keyboard?.hide();voice=true}},Modifier.size(40.dp).semantics{contentDescription=if(voice)"键盘输入"else "语音输入"},enabled=!busy){ComposerIcon(if(voice)ComposerTool.Keyboard else ComposerTool.Voice,Modifier.size(28.dp))}
   if(voice){Box(Modifier.weight(1f).height(40.dp).background(Color.White,RoundedCornerShape(4.dp)).border(.5.dp,Color(0xFFDADCE0),RoundedCornerShape(4.dp)).pointerInput(busy,active,suspended){detectTapGestures(onPress={startRecording();try{if(tryAwaitRelease())finishRecording()else cancelRecording()}catch(e:CancellationException){cancelRecording();throw e}})},contentAlignment=Alignment.Center){Text(if(recording)"松开完成录音"else "按住说话",fontSize=16.sp)}}else{
    BasicTextField(value,{if(panel==ComposerPanel.None)onValueChange(it)},Modifier.weight(1f).heightIn(min=38.dp,max=116.dp).background(Color.White,RoundedCornerShape(3.dp)).focusRequester(focusRequester).onFocusChanged{if(it.isFocused)panel=ComposerPanel.None}.semantics{contentDescription="消息输入框"}.padding(horizontal=10.dp,vertical=7.dp),enabled=!busy,textStyle=TextStyle(fontSize=17.sp,lineHeight=24.sp,color=Color(0xFF1F2328)),maxLines=4,cursorBrush=SolidColor(OaPalette.Primary),decorationBox={inner->Box{if(value.text.isEmpty())Text("输入消息",fontSize=17.sp,lineHeight=24.sp,color=Color(0xFF9B9EA2));inner()}})
   }
   IconButton({if(panel==ComposerPanel.Emoji)showKeyboard()else open(ComposerPanel.Emoji)},Modifier.size(40.dp).semantics{contentDescription=if(panel==ComposerPanel.Emoji)"切换键盘"else "表情"},enabled=!busy){ComposerIcon(if(panel==ComposerPanel.Emoji)ComposerTool.Keyboard else ComposerTool.Smile,Modifier.size(28.dp))}
   if(value.text.isNotBlank()||hasAttachment)Button(onSend,Modifier.height(36.dp).widthIn(min=54.dp),enabled=!busy&&!recording,shape=RoundedCornerShape(4.dp),contentPadding=PaddingValues(horizontal=10.dp),colors=ButtonDefaults.buttonColors(containerColor=OaPalette.Primary)){Text(if(busy)"发送中"else "发送",fontSize=14.sp)}else IconButton({open(ComposerPanel.Attachments)},Modifier.size(40.dp).semantics{contentDescription="更多功能"},enabled=!busy){ComposerIcon(ComposerTool.Plus,Modifier.size(28.dp))}
  }
  if(recording)Text("录音中 · 最长60秒 · 离开页面自动取消",Modifier.padding(horizontal=16.dp,vertical=4.dp),fontSize=13.sp,color=OaPalette.TextSub)
  when(panel){
   ComposerPanel.None->Unit
   ComposerPanel.Emoji->Column(Modifier.fillMaxWidth().height(246.dp).padding(horizontal=8.dp)){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("常用表情",Modifier.weight(1f).padding(start=8.dp),fontSize=14.sp,color=OaPalette.TextSub);IconButton({val edit=eraseComposerSelection(value.text,value.selection.start,value.selection.end);onValueChange(TextFieldValue(edit.text,TextRange(edit.cursor)))},Modifier.semantics{contentDescription="删除前一个表情"},enabled=!busy){ComposerIcon(ComposerTool.Backspace,Modifier.size(25.dp))}}
    emojis.chunked(6).forEach{row->Row(Modifier.fillMaxWidth()){row.forEach{(label,emoji)->Box(Modifier.weight(1f).height(48.dp).semantics{contentDescription="表情：$label"}.clickable(enabled=!busy){val edit=replaceComposerSelection(value.text,value.selection.start,value.selection.end,emoji);if(edit==null)onError("单条消息最多4000字")else onValueChange(TextFieldValue(edit.text,TextRange(edit.cursor)))},contentAlignment=Alignment.Center){Text(emoji,fontSize=28.sp)}}}}
   }
   ComposerPanel.Attachments->Row(Modifier.fillMaxWidth().height(138.dp).padding(horizontal=12.dp,vertical=16.dp),horizontalArrangement=Arrangement.SpaceEvenly){
    listOf(Triple("图片","image/*",ComposerTool.Image),Triple("视频","video/*",ComposerTool.Video),Triple("音频","audio/*",ComposerTool.Audio),Triple("文件","*/*",ComposerTool.File)).forEach{(label,mime,icon)->Column(Modifier.width(70.dp).clickable(enabled=!busy){panel=ComposerPanel.None;onPick(mime)},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){Box(Modifier.size(56.dp).background(Color.White,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){ComposerIcon(icon,Modifier.size(28.dp))};Text(label,fontSize=14.sp,color=OaPalette.TextSub)}}
   }
  }
 }
}
