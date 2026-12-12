package cn.goodsilk.zzdoa

internal fun homeworkUploadOptions(type:String):List<String> = when(type){
 "work_plan","scripture_copy"->listOf("拍照","照片上传")
 "steps"->listOf("照片上传")
 "chant_audio"->listOf("音频上传")
 "video_diary"->listOf("视频上传")
 "written_assignment","company_philosophy"->listOf("文档上传")
 else->emptyList()
}
