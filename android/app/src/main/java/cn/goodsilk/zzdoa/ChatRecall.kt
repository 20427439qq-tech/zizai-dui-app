package cn.goodsilk.zzdoa
import org.json.JSONObject
import org.json.JSONArray
internal fun applyChatRecalls(rows:List<JSONObject>,updates:JSONArray?):List<JSONObject>{
 val recalled=jsonRows(updates).associate{it.optString("messageId") to it.optString("recalledAt")}
 if(recalled.isEmpty())return rows
 return rows.map { original->
  val id=original.optString("messageId");val reply=original.optJSONObject("reply")
  if(id !in recalled && reply?.optString("messageId") !in recalled)return@map original
  val m=JSONObject(original.toString())
  if(id in recalled){m.put("recalledAt",recalled[id]).put("canRecall",false).put("text",m.optString("senderName")+"撤回了一条消息")
   for(k in listOf("attachments","mentions","sources"))m.put(k,JSONArray())
   for(k in listOf("reply","forward","markdown","assignmentSubmission","financeExpense","homeworkLeave","travelRequest","releaseNotice","readCount"))m.put(k,JSONObject.NULL)
  }else if(reply!=null){m.put("reply",JSONObject(reply.toString()).put("text","原消息已撤回").put("attachmentNames",JSONArray()))}
  m
 }
}

internal suspend fun recallAwareDraft(api:ArchiveApi,store:DraftStore,memberId:String,date:String,type:String):UploadDraft?{
 val saved=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.forTask(memberId,date,type)}?:return null
 saved.archivedSubmissionId?.let{sid->try{
  val current=api.call("/assignments/$sid")
  if(current.optJSONObject("verification")?.optString("status")=="failed"){
   kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.discard(saved)};return null
  }
 }catch(e:ApiFailure){if(e.status==404){kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.discard(saved)};return null}else throw e}}
 if(saved.archivedSubmissionId==null && saved.files.isNotEmpty())try{
  val query=okhttp3.HttpUrl.Builder().scheme("https").host("zzd.goodsilk.cn").addQueryParameter("clientSubmissionId",saved.id).build().encodedQuery
  if(api.call("/mobile/submissions?$query").optBoolean("withdrawn")){
   kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){store.discard(saved)}
   return null
  }
 }catch(e:ApiFailure){if(e.status!=404)throw e}
 return saved
}
