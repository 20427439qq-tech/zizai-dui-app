package cn.goodsilk.zzdoa

import java.time.LocalDate
object Demo {
 val member=Member("demo-member-1","DEMO-1","演示成员甲",true)
 fun catalog()=Catalog(listOf(member,Member("demo-member-2","DEMO-2","演示成员乙",true)),Rules.types,Rules.today())
 fun records():List<Assignment> = (0..27).map { i ->val type=Rules.types.keys.elementAt(i%7);val m=catalog().members[i%2];val date=Rules.today().minusDays((i/2).toLong());val name=when(type){"video_diary"->"视频日记.mp4";"chant_audio"->"每日诵读.m4a";"written_assignment","company_philosophy"->"学习思考与企业哲学迭代.docx";else->"每日练习照片.jpg"};val mime=when{type=="video_diary"->"video/mp4";type=="chant_audio"->"audio/mp4";name.endsWith("docx")->"application/vnd.openxmlformats-officedocument.wordprocessingml.document";else->"image/jpeg"};Assignment("demo-assignment-$i",m.id,m.name,m.studentNo,date.toString(),type,"${Rules.types[type]} · 合成示例",date.atTime(20,0).atZone(Rules.zone).toInstant().toString(),"test",true,1,listOf(Asset("demo-file-$i",name,mime,102400L*(i+1),"","document","archived",null))) }
 fun query(f:ArchiveFilter):ArchivePage {val rows=records().filter{it.date>=f.start&&it.date<=f.end&&(f.memberId.isEmpty()||it.memberId==f.memberId)&&(f.type.isEmpty()||it.type==f.type)&&(f.query.isBlank()||it.title.contains(f.query,ignoreCase=true)||it.assets.any{a->a.name.contains(f.query,ignoreCase=true)})};return ArchivePage(rows.drop((f.page-1)*f.pageSize).take(f.pageSize),rows.size,f.page,f.pageSize,f.start,f.end,java.time.Instant.now().toString())}
}
