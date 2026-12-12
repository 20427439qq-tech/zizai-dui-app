package cn.goodsilk.zzdoa
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
object OaPalette {
 val Primary=Color(0xFF1F4E8C);val PrimarySoft=Color(0xFFE8EEF7);val PageBg=Color(0xFFF6F7FA);val CardBg=Color.White;val TextMain=Color(0xFF1C2333);val TextSub=Color(0xFF626C80);val Line=Color(0xFFE3E7EE)
}
@Composable fun ZzdTheme(content: @Composable () -> Unit) {
 MaterialTheme(colorScheme=lightColorScheme(primary=OaPalette.Primary,onPrimary=Color.White,primaryContainer=OaPalette.PrimarySoft,background=OaPalette.PageBg,surface=Color.White,onSurface=OaPalette.TextMain,onBackground=OaPalette.TextMain,secondary=OaPalette.Primary),typography=Typography(bodyLarge=TextStyle(fontSize=16.sp,lineHeight=25.sp),bodyMedium=TextStyle(fontSize=14.sp,lineHeight=22.sp),bodySmall=TextStyle(fontSize=13.sp,lineHeight=20.sp),labelLarge=TextStyle(fontSize=14.sp,fontWeight=FontWeight.Medium),labelMedium=TextStyle(fontSize=13.sp),titleLarge=TextStyle(fontSize=22.sp,fontWeight=FontWeight.SemiBold),titleMedium=TextStyle(fontSize=17.sp,fontWeight=FontWeight.SemiBold)),content=content)
}
