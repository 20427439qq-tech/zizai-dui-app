package cn.goodsilk.zzdoa
import java.net.URI
internal fun oaArticleTarget(raw:String):String?=try{
 val u=URI(raw)
 if(u.scheme!="https"||u.host!="zzd.goodsilk.cn"||u.port!=-1||u.rawUserInfo!=null||u.rawFragment!=null||u.rawPath!="/awards.html")null
 else if(u.rawQuery==null)"/awards.html"
 else if(Regex("id=[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}").matches(u.rawQuery))"/awards.html?"+u.rawQuery else null
}catch(_:Exception){null}
