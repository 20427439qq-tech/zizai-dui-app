package cn.goodsilk.zzdoa

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** The chat entry uses the same Shanghai calendar and upload dialog as the check-in tab. */
@Composable internal fun ChatHomeworkTypePicker(date:String,onDate:(String)->Unit,onType:(String)->Unit,onClose:()->Unit){
 val day=runCatching{LocalDate.parse(date)}.getOrDefault(Rules.today())
 AlertDialog(onDismissRequest=onClose,title={Text("选择作业类型")},text={
  Column(Modifier.verticalScroll(rememberScrollState())){
   DateButton("作业日期",date,onDate)
   Rules.scheduled(day).forEach{type->TextButton({onType(type)},modifier=Modifier.fillMaxWidth()){Text(Rules.types[type].orEmpty(),fontSize=16.sp)}}
  }
 },confirmButton={},dismissButton={TextButton(onClose){Text("取消")}})
}
