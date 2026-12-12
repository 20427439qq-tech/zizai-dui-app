package cn.goodsilk.zzdoa

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val SignupGreen=Color(0xFF215448)
private val SignupPaper=Color(0xFFFAF7F0)
private val SignupRed=Color(0xFFAD3037)
private val RosterTint=Color(0xFFEAF0E5)
private val RosterRoomTypes=listOf("大床" to "kingCount", "独立标间" to "twinCount", "拼房标间" to "sharedCount")
private const val OtherRoommate = "__other__"
private data class RoomChoice(
 val choice:String="", val guestName:String="", val partnerName:String="",
 val slot:Int=-1, val locked:Boolean=false,
){
 fun payload()=if(choice==OtherRoommate) JSONObject().put("guestName",guestName.trim())
 else JSONObject().put("partnerMemberId",choice)
 val valid:Boolean get()=choice.isNotBlank()&&(choice!=OtherRoommate||guestName.trim().isNotEmpty())
}
@Composable private fun FamilyCount(label:String,value:String,onValue:(String)->Unit,min:Int,enabled:Boolean,unit:String="人",max:Int=99){
 val quantity=if(unit=="人")"人数" else "间数"
 val count=value.toIntOrNull()?:min
 val shape=RoundedCornerShape(8.dp)
 Row(Modifier.fillMaxWidth().padding(start=12.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
  Text(label,Modifier.weight(1f),fontSize=16.sp)
  TextButton({onValue((count-1).coerceAtLeast(min).toString())},enabled=enabled&&count>min,
   contentPadding=PaddingValues(0.dp),modifier=Modifier.size(48.dp).semantics{contentDescription="减少$label$quantity"}){Text("−",fontSize=22.sp)}
  BasicTextField(value,{onValue(it.filter(Char::isDigit).take(2))},
   Modifier.width(62.dp).heightIn(min=44.dp).semantics{contentDescription="$label$quantity"},
   enabled=enabled,singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),
   textStyle=LocalTextStyle.current.copy(fontSize=16.sp,textAlign=TextAlign.Center,color=MaterialTheme.colorScheme.onSurface),
   decorationBox={ field ->
    Box(contentAlignment=Alignment.Center){
     Row(Modifier.border(1.dp,MaterialTheme.colorScheme.outlineVariant,shape).padding(horizontal=6.dp,vertical=5.dp),
      verticalAlignment=Alignment.CenterVertically){
      Box(Modifier.weight(1f)){field()}
      Text(unit,fontSize=13.sp,color=OaPalette.TextSub)
     }
    }
   })
  TextButton({onValue((count+1).coerceAtMost(max).toString())},enabled=enabled&&count<max,
   contentPadding=PaddingValues(0.dp),modifier=Modifier.size(48.dp).semantics{contentDescription="增加$label$quantity"}){Text("+",fontSize=22.sp)}
 }
}
@Composable private fun SignupGroup(content:@Composable ColumnScope.()->Unit){
 val shape=RoundedCornerShape(10.dp)
 Column(Modifier.fillMaxWidth().background(Color.White,shape)
  .border(1.dp,MaterialTheme.colorScheme.outlineVariant,shape),content=content)
}
@Composable fun ActivityRegistration(api:ArchiveApi,me:Member,id:String,listOnly:Boolean=false,onClose:()->Unit,onSaved:()->Unit={}){
 var data by remember(id){mutableStateOf<JSONObject?>(null)}
 var error by remember(id){mutableStateOf("")}
 var loading by remember(id){mutableStateOf(true)}
 var retry by remember(id){mutableIntStateOf(0)}
 var busy by remember(id){mutableStateOf(false)}
 var adults by rememberSaveable(id){mutableStateOf("1")}
 var children by rememberSaveable(id){mutableStateOf("0")}
 var king by rememberSaveable(id){mutableStateOf("0")}
 var twin by rememberSaveable(id){mutableStateOf("0")}
 var shared by rememberSaveable(id){mutableStateOf("0")}
 var rooms by remember(id){mutableStateOf(emptyList<RoomChoice>())}
 var confirm by remember(id){mutableStateOf("")}
 var rosterExpanded by rememberSaveable(id){mutableStateOf(false)}
 var lastRequest by rememberSaveable(id){mutableStateOf("")}
 var requestId by rememberSaveable(id){mutableStateOf("")}
 val scope=rememberCoroutineScope()
 fun fill(a:JSONObject){
  val mine=a.optJSONObject("myRegistration")
  adults=(mine?.optInt("adultCount")?:1).toString()
  children=(mine?.optInt("childCount")?:0).toString()
  val lodging=a.optJSONObject("myLodging")
  king=(lodging?.optInt("kingCount")?:0).toString()
  twin=(lodging?.optInt("twinCount")?:0).toString()
  rooms=jsonRows(lodging?.optJSONArray("sharedRooms")).map { room ->
   val guest=room.optString("guestName","").takeUnless{room.isNull("guestName")}.orEmpty()
   RoomChoice(if(guest.isNotEmpty())OtherRoommate else room.getString("partnerMemberId"),guest,
    room.optString("partnerName","").takeUnless{room.isNull("partnerName")}.orEmpty(),
    room.getInt("slot"),room.optString("status")=="locked")
  }
  shared=rooms.size.toString()
 }
 LaunchedEffect(id,retry){
  loading=true;error=""
  try{val a=api.call("/activities/$id");data=a;if(!listOnly)fill(a)}
  catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}
  finally{loading=false}
 }
 fun send(method:String, suffix:String="", payload:JSONObject=JSONObject(), close:Boolean=false){
  if(busy||loading)return
  busy=true;error=""
  val signature="$method/$suffix/$payload"
  if(lastRequest!=signature){lastRequest=signature;requestId=UUID.randomUUID().toString()}
  payload.put("clientRequestId",requestId)
  scope.launch{
   try{
    val result=api.call("/activities/$id/registration$suffix",method,payload)
    lastRequest="";requestId="";onSaved()
    if(close)onClose()else{
     val previous=data
     if(previous!=null)for(key in result.keys())previous.put(key,result.get(key))
     if(!listOnly)fill(result)
     loading=true;retry++
    }
   }catch(e:CancellationException){throw e}catch(e:Exception){error=friendly(e)}
   finally{busy=false;confirm=""}
  }
 }
 fun submit(){
  val lodging=JSONObject().put("kingCount",king.toInt()).put("twinCount",twin.toInt())
   .put("sharedRooms",JSONArray().apply{rooms.forEach{put(it.payload())}})
  val payload=JSONObject().put("adultCount",adults.toInt()).put("childCount",children.toInt())
  if(data?.has("roomCandidates")==true)payload.put("lodging",lodging)
  send("POST",payload=payload,close=true)
 }
 val minShared=rooms.indexOfLast{it.locked}+1
 fun resizeShared(raw:String,adultLimit:Int){
  val count=(raw.toIntOrNull()?:0).coerceIn(minShared,maxOf(minShared,adultLimit))
  rooms=List(count){rooms.getOrNull(it)?:RoomChoice()}
  shared=if(raw.isEmpty()&&count==0)"" else count.toString()
 }
 if(confirm.isNotEmpty()){
  val takingLeave=confirm=="leave"
  AlertDialog(onDismissRequest={if(!busy)confirm=""},title={Text(if(takingLeave)"确认请假"else "取消报名")},
   text={Text(if(takingLeave&&data?.optBoolean("registered")==true)"确认后将取消本人及同行人员的报名和房型，并解除已锁定的拼房。请假只计本人 1 人。"
    else if(takingLeave)"本次活动将记为本人请假。"else "取消本人及同行人员的报名和房型，并解除已锁定的拼房？")},
   confirmButton={TextButton({if(takingLeave)send("POST","/leave")else send("DELETE",close=true)},enabled=!busy){Text(if(takingLeave)"确认请假"else "确认取消",color=SignupRed,fontWeight=FontWeight.Bold)}},
   dismissButton={TextButton({confirm=""},enabled=!busy){Text(if(takingLeave)"返回"else "保留报名")}})
 }
 FullPage(if(listOnly)"报名名单"else "活动报名",onClose={if(!busy)onClose()}){
  MaterialTheme(colorScheme=MaterialTheme.colorScheme.copy(primary=SignupGreen)){
   LazyColumn(Modifier.fillMaxSize().background(SignupPaper).imePadding(),contentPadding=PaddingValues(if(listOnly)18.dp else 16.dp),verticalArrangement=Arrangement.spacedBy(if(listOnly)16.dp else 10.dp)){
    if(loading)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
    if(error.isNotBlank())item{ErrorLine(error);if(data==null)TextButton({retry++}){Text("重新读取")}}
    data?.let{a->
     item{Column(verticalArrangement=Arrangement.spacedBy(if(listOnly)12.dp else 6.dp)){
      Text(a.getString("title"),fontSize=if(listOnly)26.sp else 24.sp,fontWeight=FontWeight.SemiBold,fontFamily=FontFamily.Serif,color=SignupGreen)
      Text(activityDateRange(a.getString("startDate"),a.getString("endDate")),fontSize=16.sp,
       fontWeight=if(listOnly)FontWeight.Normal else FontWeight.Bold)
      if(listOnly){
       Text(a.optString("location").ifBlank{"地点待发起人补充"},fontSize=16.sp)
      }
     }}
     if(listOnly){
      item{RosterSummary(a)}
      item{RosterMembers(a,rosterExpanded){rosterExpanded=!rosterExpanded}}
      item{RosterLeaves(a)}
     }else{
      val editable=!busy&&!loading&&a.optBoolean("canRegister")
      val leaveEditable=!busy&&!loading&&a.optBoolean("canTakeLeave")
      val onLeave=a.optBoolean("onLeave")
      item{Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
       Column(Modifier.weight(1f)){
        Text("报名截止 ${Rules.displayTime(a.getString("signupDeadline"))}",fontSize=13.sp,color=OaPalette.TextSub)
        if(onLeave)Text("已请假",color=SignupRed,fontWeight=FontWeight.Bold)
       }
       if(a.has("canTakeLeave")){
        if(onLeave)OutlinedButton({send("DELETE","/leave")},enabled=leaveEditable){Text("撤销请假")}
        else OutlinedButton({confirm="leave"},enabled=leaveEditable){Text("请假",color=SignupRed,fontWeight=FontWeight.Bold)}
       }
      }}
      if(!onLeave){
      item{SignupGroup{
       Row(Modifier.fillMaxWidth().heightIn(min=44.dp).padding(horizontal=12.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Text("姓名",fontSize=14.sp,color=OaPalette.TextSub)
        Text(me.name,Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.SemiBold)
        Text("使用当前登录姓名",fontSize=13.sp,color=OaPalette.TextSub)
       }
      }}
      item{Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
       Text("人数",fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=SignupGreen)
       SignupGroup{
        FamilyCount("大人",adults,{adults=it;val n=it.toIntOrNull();if(n!=null&&n>=minShared&&n<rooms.size)resizeShared(n.toString(),n)},maxOf(1,minShared),editable)
        HorizontalDivider(Modifier.padding(horizontal=12.dp))
        FamilyCount("小孩",children,{children=it},0,editable)
       }
       Text("大人数包含本人及同行成人；小孩单独填写。",fontSize=13.sp,color=OaPalette.TextSub)
      }}
      val adultLimit=(adults.toIntOrNull()?:0).coerceIn(0,99)
      if(a.has("roomCandidates")){
      item{Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
       Text("房型",fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=SignupGreen)
       SignupGroup{
        FamilyCount("大床",king,{king=it},0,editable,"间")
        HorizontalDivider(Modifier.padding(horizontal=12.dp))
        FamilyCount("独立标间",twin,{twin=it},0,editable,"间")
        HorizontalDivider(Modifier.padding(horizontal=12.dp))
        FamilyCount("拼房标间",shared,{resizeShared(it,adultLimit)},minShared,editable,"间",adultLimit)
       }
      }}
      val candidates=jsonRows(a.optJSONArray("roomCandidates"))
      itemsIndexed(rooms){index,room->
       RoommateField(index,rooms.size,room,candidates,rooms.filterIndexed{i,_->i!=index}.map{it.choice}.toSet(),editable,
        onChange={updated->rooms=rooms.toMutableList().apply{set(index,updated)}},
        onRelease={send("POST","/release",room.payload().put("slot",room.slot))})
      }
      if(rooms.isNotEmpty())item{Text("双方互选后锁定，两人合计 1 间；「其他」由活动组织者核对。",fontSize=13.sp,color=OaPalette.TextSub)}
      }
      item{
       val valid=adultLimit in 1..99&&adultLimit>=rooms.size&&(children.toIntOrNull()?:-1) in 0..99&&
        (king.toIntOrNull()?:-1) in 0..99&&(twin.toIntOrNull()?:-1) in 0..99&&shared.toIntOrNull()==rooms.size&&rooms.all{it.valid}
       Button({submit()},enabled=editable&&valid,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(8.dp)){Text(if(busy)"正在提交"else "提交",fontSize=17.sp)}
       if(!a.optBoolean("canRegister"))Text("活动已取消、报名截止或名额已满",fontSize=14.sp,color=OaPalette.TextSub)
       if(a.optBoolean("registered"))TextButton({confirm="cancel"},enabled=editable,modifier=Modifier.fillMaxWidth()){Text("取消我的报名")}
      }
      }
      if(a.optBoolean("canManage")&&!a.optBoolean("cancelled")){
       val pending=jsonRows(a.optJSONArray("guestRoomRequests"))
       if(pending.isNotEmpty())item{HorizontalDivider();Text("待核对的拼房人",Modifier.padding(top=10.dp),fontSize=18.sp,fontWeight=FontWeight.SemiBold)}
       items(pending){row->
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
         Text("${row.getString("memberName")} · ${row.getString("guestName")}",Modifier.weight(1f))
         TextButton({send("POST","/verify",JSONObject().put("memberId",row.getString("memberId")).put("slot",row.getInt("slot")).put("guestName",row.getString("guestName")))},enabled=!busy&&!loading){Text("核对并计入")}
        }
       }
      }
     }
    }
   }
  }
 }
}

private fun roomSelection(member:JSONObject):String {
 val room=member.optJSONObject("lodging") ?: return "房型待同步"
 val pending=room.optInt("pendingSharedCount")
 return RosterRoomTypes.mapNotNull { (label,key) ->
  val count=room.optInt(key)
  if(count<=0)null else "$label $count 间"+if(key=="sharedCount"&&pending>0)"（$pending 间待确认）" else ""
 }.joinToString(" · ").ifEmpty{"未选房型"}
}

@Composable private fun RosterSummary(activity:JSONObject){
 val people=activity.getJSONObject("registrationTotals")
 val rooms=activity.optJSONObject("roomTotals")
 Card(colors=CardDefaults.cardColors(containerColor=RosterTint)){
  Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
   Text("报名与房型合计",fontSize=19.sp,fontWeight=FontWeight.Bold,color=SignupGreen)
   Text("${people.getInt("memberCount")} 人已报名 · 大人 ${people.getInt("adultCount")} 人 · 小孩 ${people.getInt("childCount")} 人",fontSize=14.sp)
   Text("出行共 ${people.getInt("totalCount")} 人",fontSize=20.sp,fontWeight=FontWeight.Bold,color=SignupGreen)
   HorizontalDivider()
   Row(Modifier.fillMaxWidth()){
    RosterRoomTypes.forEach { (label,key) ->
     Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
      Text(label,fontSize=14.sp)
      Text(rooms?.takeIf{it.has(key)}?.let{"${it.getInt(key)} 间"} ?: "待同步",fontSize=18.sp,fontWeight=FontWeight.Bold,color=SignupGreen)
     }
    }
   }
  }
 }
}

@Composable private fun RosterMembers(activity:JSONObject,expanded:Boolean,toggle:()->Unit){
 val members=jsonRows(activity.optJSONArray("attendees"))
 val visible=if(expanded)members else members.take(3)
 Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
  Text("已报名名单",fontSize=19.sp,fontWeight=FontWeight.Bold)
  SignupGroup {
   if(members.isEmpty())Text("暂无队友报名",Modifier.padding(12.dp),fontSize=14.sp,color=OaPalette.TextSub)
   visible.forEachIndexed { index,member ->
    if(index>0)HorizontalDivider(Modifier.padding(horizontal=12.dp))
    Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
     Text(member.getString("name"),fontSize=16.sp,fontWeight=FontWeight.Bold)
     Text("大人 ${member.getInt("adultCount")} 人 · 小孩 ${member.getInt("childCount")} 人",fontSize=14.sp,color=OaPalette.TextSub)
     Text(roomSelection(member),fontSize=14.sp,fontWeight=FontWeight.SemiBold,color=SignupGreen)
    }
   }
   if(members.size>3){
    HorizontalDivider(Modifier.padding(horizontal=12.dp))
    TextButton(toggle,modifier=Modifier.fillMaxWidth()){
     Text(if(expanded)"收起报名名单" else "其余 ${members.size-3} 位报名成员",Modifier.weight(1f))
     Text(if(expanded)"⌃" else "⌄")
    }
   }
  }
 }
}

@Composable private fun RosterLeaves(activity:JSONObject){
 val members=activity.optJSONArray("leaveMembers")
 val count=activity.optInt("leaveCount",-1)
 Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
   Text("请假名单",fontSize=19.sp,fontWeight=FontWeight.Bold)
   if(count>=0)Text("$count 人",fontSize=16.sp,fontWeight=FontWeight.Bold,color=SignupRed)
  }
  SignupGroup {
   if(members==null||members.length()==0)Text(
    if(members==null)"请假名单待同步" else "暂无请假成员",
    Modifier.padding(12.dp),fontSize=14.sp,color=OaPalette.TextSub
   )
   jsonRows(members).forEachIndexed { index,member ->
    if(index>0)HorizontalDivider(Modifier.padding(horizontal=12.dp))
    Row(Modifier.fillMaxWidth().heightIn(min=44.dp).padding(horizontal=12.dp),
     horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
     Text(member.getString("name"),Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.Bold)
     Text("已请假",Modifier.background(Color(0xFFFBE5E5),RoundedCornerShape(20.dp)).padding(horizontal=8.dp,vertical=3.dp),
      fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=SignupRed)
    }
   }
  }
 }
}
@Composable private fun RoommateField(
 index:Int,count:Int,room:RoomChoice,candidates:List<JSONObject>,used:Set<String>,
 editable:Boolean,onChange:(RoomChoice)->Unit,onRelease:()->Unit,
){
 var expanded by remember{mutableStateOf(false)}
 val title=if(count==1)"拼房人姓名" else "第 ${index+1} 间 · 拼房人姓名"
 val display=when(room.choice){""->"从自在队通讯录中选择";OtherRoommate->"其他";else->room.partnerName}
 Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
  Text(title,fontWeight=FontWeight.SemiBold)
  Box {
   OutlinedButton({expanded=true},enabled=editable&&!room.locked,modifier=Modifier.fillMaxWidth()){
    Text(display,Modifier.weight(1f));Text("▾")
   }
   DropdownMenu(expanded,{expanded=false}){
    candidates.forEach{person->
     val id=person.getString("memberId");val name=person.getString("name");val no=person.optString("studentNo")
     val caption=(if(no.isBlank())name else "$name · $no")+(if(person.optBoolean("requestedMe"))" · 已选你"else "")
     DropdownMenuItem(text={Text(caption)},enabled=id !in used||id==room.choice,
      onClick={expanded=false;onChange(RoomChoice(choice=id,partnerName=name))})
    }
    DropdownMenuItem(text={Text("其他")},onClick={expanded=false;onChange(RoomChoice(choice=OtherRoommate))})
   }
  }
  if(room.choice==OtherRoommate)OutlinedTextField(room.guestName,{onChange(room.copy(guestName=it.take(40)))},Modifier.fillMaxWidth(),
   label={Text("手动录入姓名")},enabled=editable&&!room.locked,singleLine=true)
  if(room.locked)Row(verticalAlignment=Alignment.CenterVertically){
   Text(if(room.choice==OtherRoommate)"组织者已核对 · 1 间"else "双方已锁定 · 共 1 间",Modifier.weight(1f),color=SignupGreen)
   TextButton(onRelease,enabled=editable){Text("解除锁房")}
  }else if(room.slot>=0)Text(if(room.choice==OtherRoommate)"待组织者核对，暂不计入房间数"else "待对方互选，暂不计入房间数",fontSize=13.sp,color=OaPalette.TextSub)
 }
}
