package cn.goodsilk.zzdoa

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

@Composable fun ActivityListHeader(demo:Boolean,onSearch:()->Unit,onAction:()->Unit){
 Row(Modifier.fillMaxWidth().height(56.dp).background(Color(0xFFEDEDED)).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
  IconButton(onSearch,Modifier.size(48.dp)){Icon(Icons.Default.Search,contentDescription="搜索活动",tint=OaPalette.Primary,modifier=Modifier.size(26.dp))}
  Text("活动",Modifier.weight(1f),textAlign=TextAlign.Center,fontSize=22.sp,fontWeight=FontWeight.SemiBold)
  TextButton(onAction){Text(if(demo)"刷新"else "发布活动",fontSize=18.sp)}
 }
}
@Composable fun ActivityListSearch(value:String,onValue:(String)->Unit,onClose:()->Unit,active:Boolean=true){
 val focus=remember{FocusRequester()};val keyboard=LocalSoftwareKeyboardController.current;val manager=LocalFocusManager.current
 fun close(){keyboard?.hide();manager.clearFocus();onClose()}
 BackHandler(enabled=active){close()}
 LaunchedEffect(Unit){focus.requestFocus();keyboard?.show()}
 Row(Modifier.fillMaxWidth().padding(start=16.dp,end=8.dp,top=10.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically){
  OutlinedTextField(value,onValue,Modifier.weight(1f).focusRequester(focus),placeholder={Text("搜索活动")},singleLine=true,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={keyboard?.hide()}),trailingIcon={if(value.isNotEmpty())IconButton({onValue("")}){Icon(Icons.Default.Close,contentDescription="清空搜索")}})
  TextButton({close()}){Text("取消")}
 }
}
