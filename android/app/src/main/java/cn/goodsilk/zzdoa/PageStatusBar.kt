package cn.goodsilk.zzdoa

import android.os.Build
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

@Composable fun LightPageStatusBar(color:Color){
 val window=LocalContext.current.hostActivity()?.window
 SideEffect{window?.apply{
  statusBarColor=android.graphics.Color.TRANSPARENT
  if(Build.VERSION.SDK_INT>=29)isStatusBarContrastEnforced=false
  WindowCompat.getInsetsController(this,decorView).apply{show(WindowInsetsCompat.Type.statusBars());isAppearanceLightStatusBars=true}
 }}
}
fun Modifier.pageStatusBarBackdrop(color:Color):Modifier = composed {
 val top=WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
 this.drawWithContent{drawContent();if(top>0)drawRect(color,size=Size(size.width,top))}
}
