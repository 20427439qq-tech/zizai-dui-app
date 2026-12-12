package cn.goodsilk.zzdoa
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
fun chatLinks(text:String):List<String>{
 val links=mutableListOf<String>()
 for(m in Regex("https?://[^\\s<>\"'\\u3000-\\u303f\\uff00-\\uffef]+",RegexOption.IGNORE_CASE).findAll(text)){
  val raw=m.value.trimEnd('.',',',';',':','!','?').trimEnd(')',']','}')
  val u=raw.toHttpUrlOrNull()?:continue
  if(u.username.isNotEmpty()||u.password.isNotEmpty()||u.port!=if(u.isHttps)443 else 80)continue
  if(u.toString() !in links)links+=u.toString()
  if(links.size==3)break
 };return links
}
fun standaloneChatLink(text:String):Boolean{val t=text.trim();return t.none{it.isWhitespace()}&&chatLinks(t).singleOrNull()==t.toHttpUrlOrNull()?.toString()&&chatLinks(t).isNotEmpty()}
