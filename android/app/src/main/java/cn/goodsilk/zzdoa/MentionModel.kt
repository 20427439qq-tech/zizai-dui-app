package cn.goodsilk.zzdoa

import java.nio.charset.Charset
import java.text.Collator
import java.util.Locale

private val mentionCharset=runCatching{Charset.forName("GB2312")}.getOrNull()
private val initialBoundaries=intArrayOf(-20319,-20284,-19776,-19219,-18711,-18527,-18240,-17923,-17418,-16475,-16213,-15641,-15166,-14923,-14915,-14631,-14150,-14091,-13319,-12839,-12557,-11848,-11056)
private const val initialLetters="ABCDEFGHJKLMNOPQRSTWXYZ"

data class MentionPerson(val id:String,val name:String,val studentNo:String="",val isBot:Boolean=false)
data class MentionEdit(val text:String,val cursor:Int)

/** Only a newly inserted @ at the caret opens the chooser; moving/deleting never does. */
fun newlyTypedMention(previous:String,next:String,cursor:Int):Int? {
 if(previous==next||cursor !in 1..next.length||next[cursor-1]!='@')return null
 var prefix=0
 while(prefix<previous.length&&prefix<next.length&&previous[prefix]==next[prefix])prefix++
 var suffix=0
 while(suffix<previous.length-prefix&&suffix<next.length-prefix&&previous[previous.lastIndex-suffix]==next[next.lastIndex-suffix])suffix++
 return (cursor-1).takeIf{it>=prefix&&it<next.length-suffix}
}

/** Preserve text on both sides of the caret and keep names whole at the message limit. */
fun insertMentions(text:String,start:Int,end:Int,people:List<MentionPerson>,limit:Int=4000):MentionEdit? {
 if(start !in 0..text.length||end !in start..text.length||people.isEmpty())return null
 val names=people.distinctBy{it.id}.map{it.name.trim()}
 if(names.any{it.isEmpty()||it.contains('\n')||it.contains('\r')})return null
 val prefix=text.substring(0,start)
 val gap=if(prefix.isNotEmpty()&&!prefix.last().isWhitespace())" " else ""
 val inserted=gap+names.joinToString(" "){"@$it"}+" "
 val result=prefix+inserted+text.substring(end)
 return if(result.length>limit)null else MentionEdit(result,prefix.length+inserted.length)
}

fun mentionInitial(name:String):String {
 val first=name.trim().firstOrNull()?:return "#"
 if(first.uppercaseChar() in 'A'..'Z')return first.uppercaseChar().toString()
 val charset=mentionCharset?:return "#"
 val bytes=first.toString().toByteArray(charset)
 if(bytes.size!=2)return "#"
 val code=(bytes[0].toInt() and 255)*256+(bytes[1].toInt() and 255)-65536
 if(code !in initialBoundaries.first()..-10247)return "#"
 return initialLetters.getOrNull(initialBoundaries.indexOfLast{code>=it})?.toString()?:"#"
}

fun mentionGroups(people:List<MentionPerson>,query:String=""):Map<String,List<MentionPerson>> {
 val q=query.trim();val collator=Collator.getInstance(Locale.CHINA)
 return people.distinctBy{it.id}.map{it to mentionInitial(it.name)}.filter{(person,initial)->q.isBlank()||person.name.contains(q,true)||person.studentNo.contains(q,true)||initial.equals(q,true)}
  .sortedWith(compareBy<Pair<MentionPerson,String>>{if(it.second=="#")"~"else it.second}.thenComparator{a,b->collator.compare(a.first.name,b.first.name)})
  .groupBy({it.second},{it.first})
}

data class MessageMention(val memberId:String,val name:String,val start:Int,val end:Int)
fun validMessageMentions(text:String,spans:List<MessageMention>):List<MessageMention>{
 var end=0
 return spans.sortedBy{it.start}.filter{r->val valid=r.memberId.isNotBlank()&&r.name.isNotBlank()&&r.start>=end&&r.end>r.start&&r.end<=text.length&&r.start>=0&&text.substring(r.start,r.end)=="@"+r.name;if(valid)end=r.end;valid}
}
