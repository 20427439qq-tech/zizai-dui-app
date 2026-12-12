package cn.goodsilk.zzdoa

import java.time.OffsetDateTime
import org.json.JSONObject

// Source timeline position preserves screenshot order when labels are approximate.
fun mergeBridgeChatRows(older:List<JSONObject>,fresh:List<JSONObject>,key:(JSONObject)->String,sequence:(JSONObject)->Int):List<JSONObject> {
    val imported=(older+fresh).any{it.optJSONObject("sourceOrigin")?.optString("kind")=="wechat"}
    val time:((JSONObject)->Long)?=if(imported)({row->try{OffsetDateTime.parse(row.optJSONObject("sourceOrigin")?.optString("sourceTimelineAt")?.takeIf{it.isNotBlank()}?:row.optString("createdAt")).toInstant().toEpochMilli()}catch(_:Exception){0L}})else null
    return mergeChatRows(older,fresh,key,sequence,time,{row->row.optJSONObject("sourceOrigin")?.optInt("sourceOrder",sequence(row))?:sequence(row)})
}

internal fun reconcileChatRefresh(current:List<JSONObject>,response:JSONObject,historyMode:Boolean):List<JSONObject> {
    val recalled=response.optJSONArray("recalledMessages")
    val previous=current.associateBy{it.getString("messageId")}
    val next=if(historyMode)applyChatRecalls(current,recalled) else {
        val hidden=response.optJSONArray("hiddenMessageIds")
        val hiddenIds=(0 until (hidden?.length()?:0)).mapTo(HashSet()){hidden!!.getString(it)}
        val changes=jsonRows(response.getJSONArray("items")).filter{row->
            val id=row.getString("messageId")
            id !in hiddenIds && previous[id]?.toString()!=row.toString()
        }
        val retained=if(hiddenIds.none(previous::containsKey))current else current.filter{it.getString("messageId") !in hiddenIds}
        val merged=if(changes.isEmpty())retained else mergeBridgeChatRows(retained,changes,{it.getString("messageId")},{it.getInt("seq")})
        applyChatRecalls(merged,recalled)
    }
    // A polling response recreates JSON objects even when the messages have not changed.
    // Retain equal rows so Compose can skip their layout work.
    if(next===current)return current
    val reused=next.map{row->previous[row.getString("messageId")]?.takeIf{it===row||it.toString()==row.toString()}?:row}
    return if(current.size==reused.size&&current.indices.all{current[it]===reused[it]})current else reused
}

// Member identity comes from the OA response. Native source nicknames remain provenance only.
fun bridgeChatStamp(row:JSONObject):ChatTimelineStamp {
 val origin=row.optJSONObject("sourceOrigin")?.takeIf{it.optString("kind")=="wechat"}
 val at=origin?.optString("sourceSentAt")?.takeIf{it.isNotBlank()}?:row.optString("createdAt")
 val segment=origin?.takeIf{it.optString("timePrecision")=="segment"&&it.optBoolean("sourceTimeLabelVerified")}?.optString("sourceTimeGroupKey").orEmpty()
 val group=origin?.let{it.optString("conversationId")+"/"+it.optString("sourceGroupName")}.orEmpty()
 return ChatTimelineStamp(at,group,segment)
}

// Resolve human avatar data by current OA identity; AI internal numbers are never avatar text.
fun chatMemberAvatarNumber(message:JSONObject,members:List<JSONObject>,selfId:String,selfNumber:String):String? {
 if(message.optBoolean("senderIsBot"))return null
 val id=message.optString("senderId")
 return if(id==selfId)selfNumber else members.firstOrNull{it.optString("memberId")==id}?.optString("studentNo")
}
