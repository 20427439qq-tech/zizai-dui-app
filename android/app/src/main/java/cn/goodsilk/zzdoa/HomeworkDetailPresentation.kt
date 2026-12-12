package cn.goodsilk.zzdoa
data class TranscriptSegment(val startMillis:Long,val endMillis:Long,val text:String){val seekable get()=startMillis>=0&&endMillis>startMillis}
object HomeworkDetailPresentation {
 fun processing(asset:Asset,originals:List<Asset>,items:List<ProcessingItem>):ProcessingItem? {
  items.firstOrNull{it.sourceAttachmentId==asset.id}?.let{return it}
  if(originals.count{it.name==asset.name}!=1)return null
  return items.filter{it.sourceAttachmentId.isNullOrBlank()&&it.sourceName==asset.name}.singleOrNull()
 }
}
