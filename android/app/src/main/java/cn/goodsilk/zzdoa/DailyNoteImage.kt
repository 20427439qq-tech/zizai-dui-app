package cn.goodsilk.zzdoa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.util.UUID

/** Each image is a full readable page, split at text line boundaries. Private notes are excluded. */
internal fun dailyNoteImages(context:Context,note:DailyNote,date:String,member:Member):List<File> {
 require(note.validationError()==null&&note.hasSubmissionContent())
 val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(28,57,46);textSize=30f}
 val text=note.snapshotText(date,member.name,member.studentNo)
 val layout=StaticLayout.Builder.obtain(text,0,text.length,paint,1040).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).setLineSpacing(10f,1f).build()
 val output=File(context.filesDir,"captures/daily-note-"+UUID.randomUUID()).apply{mkdirs()}
 val files=mutableListOf<File>();var first=0
 try {
  while(first<layout.lineCount) {
   val top=layout.getLineTop(first);var end=first+1
   while(end<layout.lineCount&&layout.getLineBottom(end)-top<=1320)end++
   val bottom=layout.getLineBottom(end-1)
   val bitmap=Bitmap.createBitmap(1160,1560,Bitmap.Config.ARGB_8888)
   try {
    val canvas=Canvas(bitmap);canvas.drawColor(Color.rgb(255,254,249))
    val header=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(28,57,46);textSize=25f}
    canvas.drawText("$date  ${member.name}  ·  日日新",60f,63f,header)
    canvas.save();canvas.clipRect(60,100,1100,100+bottom-top);canvas.translate(60f,100f-top);layout.draw(canvas);canvas.restore()
    canvas.drawText("工作计划 · 第 ${files.size+1} 页",60f,1510f,header)
    val number=member.studentNo.replace(Regex("[^\\p{L}\\p{N}_-]"),"_").take(30)
    val file=File(output,"$number+日日新+${date.replace("-","")}+${files.size+1}.jpg")
    file.outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.JPEG,92,it)){"无法保存日日新记录页"}}
    files.add(file)
   }finally{bitmap.recycle()}
   first=end
  }
  require(files.size<=20){"内容过长，请减少记录后提交"}
  return files
 }catch(e:Exception){output.deleteRecursively();throw e}
}
