package cn.goodsilk.zzdoa

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

internal fun isDoraemonDisplayName(name:String):Boolean = name.removeSuffix(" · AI") in setOf("哆啦A梦", "自在DOT")
@Composable internal fun DoraemonAvatarImage(modifier:Modifier=Modifier) {
    Image(painterResource(R.drawable.doraemon_approved),"哆啦A梦头像",modifier,contentScale=ContentScale.Crop)
}
