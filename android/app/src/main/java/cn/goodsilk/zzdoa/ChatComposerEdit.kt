package cn.goodsilk.zzdoa

/** UTF-16 cursor positions match Android TextFieldValue; backspace preserves emoji clusters. */
data class ComposerEdit(val text:String,val cursor:Int)
fun replaceComposerSelection(text:String,start:Int,end:Int,replacement:String):ComposerEdit? {
 val lo=minOf(start,end).coerceIn(0,text.length);val hi=maxOf(start,end).coerceIn(lo,text.length)
 val result=text.substring(0,lo)+replacement+text.substring(hi)
 return if(result.length>4000)null else ComposerEdit(result,lo+replacement.length)
}
fun eraseComposerSelection(text:String,start:Int,end:Int):ComposerEdit {
 var lo=minOf(start,end).coerceIn(0,text.length);val hi=maxOf(start,end).coerceIn(lo,text.length)
 if(lo==hi&&lo>0){
  fun previous(i:Int)=i-Character.charCount(text.codePointBefore(i))
  fun extension(cp:Int)=Character.getType(cp) in listOf(Character.NON_SPACING_MARK.toInt(),Character.COMBINING_SPACING_MARK.toInt(),Character.ENCLOSING_MARK.toInt())||cp in 0x1F3FB..0x1F3FF||cp in 0xE0020..0xE007F
  lo=previous(lo)
  while(lo>0&&extension(text.codePointAt(lo)))lo=previous(lo)
  while(lo>0&&text.codePointBefore(lo)==0x200D){lo=previous(lo);if(lo>0)lo=previous(lo);while(lo>0&&extension(text.codePointAt(lo)))lo=previous(lo)}
  if(text.codePointAt(lo) in 0x1F1E6..0x1F1FF){var count=0;var i=lo;while(i>0&&text.codePointBefore(i) in 0x1F1E6..0x1F1FF){count++;i=previous(i)};if(count%2==1)lo=previous(lo)}
 }
 return ComposerEdit(text.removeRange(lo,hi),lo)
}
