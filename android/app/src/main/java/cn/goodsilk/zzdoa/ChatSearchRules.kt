package cn.goodsilk.zzdoa

/** Positive finger drag reveals the search bar; negative drag hides it. */
fun chatSearchVisibleAfterDrag(current:Boolean,delta:Float,threshold:Float):Boolean = when {
 delta>=threshold -> true
 delta<=-threshold -> false
 else -> current
}
fun chatKeywordRanges(value:String,query:String):List<IntRange>{
 if(query.isBlank())return emptyList()
 val out=mutableListOf<IntRange>();var start=0
 while(start<value.length){val index=value.indexOf(query,start,ignoreCase=true);if(index<0)break;out.add(index until index+query.length);start=index+query.length}
 return out
}
