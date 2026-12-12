package cn.goodsilk.zzdoa

/** Numbered teammates first; keep the two assistants together at the end. Unknown numbers never become zero. */
fun <T> sortedChatInfoMembers(members:List<T>,isBot:(T)->Boolean,studentNo:(T)->String):List<T> =
 members.filterNot(isBot).sortedWith(compareBy<T>{studentNo(it).toIntOrNull()?:Int.MAX_VALUE}.thenBy{studentNo(it)}) + members.filter(isBot)
