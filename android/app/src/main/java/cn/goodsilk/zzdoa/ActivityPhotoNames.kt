package cn.goodsilk.zzdoa

private val activityPhotoTypes=mapOf("jpg" to "image/jpeg","jpeg" to "image/jpeg","png" to "image/png","webp" to "image/webp","heic" to "image/heic","heif" to "image/heic","mp4" to "video/mp4","mov" to "video/quicktime")
internal fun activityPhotoName(displayName:String?,providerType:String?):Pair<String,String>{
 val name=displayName.orEmpty().substringAfterLast('/').substringAfterLast('\\').replace(Regex("[\\p{Cntrl}]"),"_").take(200).ifBlank{"活动照片"}
 val ext=name.substringAfterLast('.',"").lowercase()
 val mime=activityPhotoTypes[ext]?:providerType?.takeIf{ext.isBlank()&&it in activityPhotoTypes.values}?:throw IllegalArgumentException("请选择 JPG、PNG、WEBP、HEIC 照片或 MP4、MOV 视频")
 return name to mime
}
