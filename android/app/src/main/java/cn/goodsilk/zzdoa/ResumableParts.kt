package cn.goodsilk.zzdoa

data class UploadPart(val index:Int,val offset:Long,val bytes:Int)
class ResumableParts(total:Long,size:Int,missing:List<Int>){
 val parts:List<UploadPart>
 init {require(total in 1..536870912L&&size in 1..4194304&&missing.size==missing.distinct().size);val count=(total+size-1)/size;require(missing.all{it>=0&&it<count});parts=missing.map{UploadPart(it,it.toLong()*size,minOf(size.toLong(),total-it.toLong()*size).toInt())}}
}
