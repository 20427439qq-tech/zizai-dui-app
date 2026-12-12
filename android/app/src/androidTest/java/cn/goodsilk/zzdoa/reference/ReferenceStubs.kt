package cn.goodsilk.fangdaoa
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
object OaPalette {val Primary=Color(0xFF1F4E8C);val PrimarySoft=Color(0xFFE8EEF7);val TextMain=Color(0xFF1C2333);val TextSub=Color(0xFF7A8194);val AvatarColors=listOf(Color(0xFF1F4E8C),Color(0xFF2E6E4E),Color(0xFF8C5A1F),Color(0xFF6E2E5A),Color(0xFF1F5E8C),Color(0xFF5A3A8C))}
object ChatColors{val Person=Color(0xFF343A40)}
fun chatReceipt(count:Int?,group:Boolean):String?=count?.let{if(it<=0)"○"else if(group)it.toString()else "✓"}
@Composable fun VirtualIdentityBadge(modifier:Modifier=Modifier){}
