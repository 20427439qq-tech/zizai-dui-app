package cn.goodsilk.zzdoa

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun MentionPickerSheet(api:ArchiveApi,groupId:String,demo:Boolean,onLoaded:(JSONObject)->Unit,onDismiss:()->Unit,onChoose:(List<MentionPerson>)->String?){
 var people by remember(groupId){mutableStateOf<List<MentionPerson>>(emptyList())}
 var loaded by remember(groupId){mutableStateOf(false)};var error by remember(groupId){mutableStateOf("")};var retry by remember(groupId){mutableIntStateOf(0)}
 var query by remember(groupId){mutableStateOf("")};var multi by remember(groupId){mutableStateOf(false)};var selected by remember(groupId){mutableStateOf(listOf<String>())};var selectionError by remember(groupId){mutableStateOf("")}
 val list=rememberLazyListState();val scope=rememberCoroutineScope()
 LaunchedEffect(groupId,retry){
  loaded=false;error=""
  try{
   if(demo)people=demoContacts().map{MentionPerson(it.getString("memberId"),it.getString("name"),it.optString("studentNo"))}
   else{
    val group=api.call("/social/groups/$groupId")
    people=jsonRows(group.getJSONArray("members")).filter{it.optBoolean("active")||it.optInt("active")==1}.map{MentionPerson(it.getString("memberId"),it.getString("name"),it.optString("studentNo"),it.optBoolean("isBot"))}.distinctBy{it.id}
    onLoaded(group)
   }
   selected=selected.filter{id->people.any{it.id==id}};loaded=true
  }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}
 }
 val groups=remember(people,query){mentionGroups(people,query)}
 val positions=remember(groups){var at=0;groups.mapValues{(_,rows)->val position=at;at+=1+rows.size;position}}
 LaunchedEffect(query){list.scrollToItem(0)}
 fun choose(rows:List<MentionPerson>){onChoose(rows)?.let{selectionError=it}}
 ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),shape=RoundedCornerShape(topStart=22.dp,topEnd=22.dp),containerColor=Color.White,scrimColor=Color.Black.copy(alpha=.50f),dragHandle=null,contentWindowInsets={WindowInsets(0)}){
  Column(Modifier.fillMaxWidth().height(LocalConfiguration.current.screenHeightDp.dp*.80f).navigationBarsPadding()){
   Box(Modifier.fillMaxWidth().height(72.dp).padding(horizontal=14.dp)){
    IconButton(onDismiss,Modifier.align(Alignment.CenterStart).size(40.dp).background(Color(0xFFF8F8F8),CircleShape)){Icon(Icons.Default.KeyboardArrowDown,"关闭人员选择",tint=Color(0xFF242424))}
    Text("选择提醒的人",Modifier.align(Alignment.Center),fontSize=19.sp,fontWeight=FontWeight.Bold,color=Color(0xFF151515))
    TextButton({if(multi)choose(selected.mapNotNull{id->people.find{it.id==id}})else multi=true},enabled=loaded&&(!multi||selected.isNotEmpty()),modifier=Modifier.align(Alignment.CenterEnd)){Text(if(multi)"完成(${selected.size})"else "多选",fontSize=16.sp,color=if(!loaded||(multi&&selected.isEmpty()))Color(0xFFAAAAAA)else if(multi)Color(0xFF07A45A)else Color(0xFF202020))}
   }
   TextField(query,{query=it.take(80)},Modifier.fillMaxWidth().padding(horizontal=12.dp).height(48.dp).semantics{contentDescription="搜索群成员"},placeholder={Text("搜索",fontSize=16.sp,color=Color(0xFFAAAAAA))},leadingIcon={Icon(Icons.Default.Search,null,tint=Color(0xFF9A9A9A))},singleLine=true,textStyle=LocalTextStyle.current.copy(fontSize=16.sp),shape=RoundedCornerShape(5.dp),colors=TextFieldDefaults.colors(focusedContainerColor=Color(0xFFF0F0F0),unfocusedContainerColor=Color(0xFFF0F0F0),focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
   Spacer(Modifier.height(16.dp))
   if(demo)Text("演示名单 · 不发送真实消息",Modifier.padding(horizontal=16.dp),fontSize=13.sp,color=OaPalette.TextSub)
   if(selectionError.isNotBlank())Text(selectionError,Modifier.padding(horizontal=16.dp),fontSize=14.sp,color=MaterialTheme.colorScheme.error)
   if(loaded && (query.isBlank() || "所有人".contains(query.trim().removePrefix("@")))){
    Row(
     Modifier.fillMaxWidth().heightIn(min=52.dp)
      .clickable(role=Role.Button){choose(listOf(MentionPerson("group-everyone","所有人")))}
      .semantics(mergeDescendants=true){contentDescription="选择提醒所有人"}
      .padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically,
     horizontalArrangement=Arrangement.spacedBy(16.dp)
    ){
     Box(Modifier.clearAndSetSemantics{}){Avatar("所有人",42)}
     Text("所有人",fontSize=18.sp,color=Color(0xFF181818))
    }
    HorizontalDivider(color=Color(0xFFECECEC))
   }
   when{
    error.isNotBlank()->Column(Modifier.padding(20.dp)){ErrorLine("成员读取失败：$error");TextButton({retry++}){Text("重新读取")}}
    !loaded->Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center){CircularProgressIndicator()}
    groups.isEmpty()->Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.TopCenter){Text(if(query.isBlank())"暂无可选择的群成员"else "未找到匹配的成员",Modifier.padding(24.dp),fontSize=16.sp,color=OaPalette.TextSub)}
    else->Box(Modifier.fillMaxWidth().weight(1f)){
     LazyColumn(state=list,modifier=Modifier.fillMaxSize().padding(end=28.dp)){
      groups.forEach{(letter,rows)->
       item("letter-$letter"){Text(letter,Modifier.fillMaxWidth().height(34.dp).padding(start=22.dp,top=5.dp),fontSize=14.sp,color=Color(0xFF888888));HorizontalDivider(color=Color(0xFFF0F0F0))}
       items(rows,key={it.id}){person->
        val checked=person.id in selected
        val action={selectionError="";if(multi)selected=if(checked)selected-person.id else selected+person.id else choose(listOf(person))}
        Row(Modifier.fillMaxWidth().heightIn(min=70.dp).then(if(multi)Modifier.toggleable(checked,role=Role.Checkbox,onValueChange={action()})else Modifier.clickable(role=Role.Button,onClick=action)).semantics(mergeDescendants=true){contentDescription="选择提醒${person.name}"}.padding(horizontal=18.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
         if(multi)Checkbox(checked,null,colors=CheckboxDefaults.colors(checkedColor=Color(0xFF07C160)),modifier=Modifier.size(24.dp))
         Box(Modifier.clearAndSetSemantics{}){Avatar(person.name,42)}
         Text(person.name,Modifier.weight(1f),fontSize=18.sp,color=Color(0xFF181818))
         if(person.isBot)Text("AI",fontSize=13.sp,color=Color(0xFF858585))
        }
        HorizontalDivider(Modifier.padding(start=18.dp),color=Color(0xFFECECEC))
       }
      }
     }
     Column(Modifier.align(Alignment.CenterEnd).width(28.dp).verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally){
      groups.keys.forEach{letter->Box(Modifier.size(width=28.dp,height=21.dp).clickable{scope.launch{list.scrollToItem(positions.getValue(letter))}}.semantics{contentDescription="定位到$letter"},contentAlignment=Alignment.Center){Text(letter,fontSize=13.sp,color=Color(0xFF606060))}}
     }
    }
   }
  }
 }
}
