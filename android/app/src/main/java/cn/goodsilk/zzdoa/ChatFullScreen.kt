package cn.goodsilk.zzdoa

import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** An in-activity page: floating Dialog windows retain platform fit-insets on some phones. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ImmersiveChatPage(title:String,onClose:()->Unit,actions:@Composable RowScope.()->Unit,centerTitle:Boolean=false,content:@Composable ()->Unit){
 val window=LocalContext.current.hostActivity()?.window
 LightPageStatusBar(Color(0xFFEDEDED))
 DisposableEffect(window){
  val oldMode=window?.attributes?.softInputMode
  val oldCutout=if(Build.VERSION.SDK_INT>=28)window?.attributes?.layoutInDisplayCutoutMode else null
  val decor=window?.decorView
  val originalFlags=decor?.systemUiVisibility
  val oldLight=if(window!=null&&decor!=null)WindowCompat.getInsetsController(window,decor).isAppearanceLightStatusBars else null
  val oldBehavior=if(window!=null&&decor!=null)WindowCompat.getInsetsController(window,decor).systemBarsBehavior else null
  val insets=decor?.let{ViewCompat.getRootWindowInsets(it)}
  val statusVisible=insets?.isVisible(WindowInsetsCompat.Type.statusBars())?:true
  val navVisible=insets?.isVisible(WindowInsetsCompat.Type.navigationBars())?:true
  if(window!=null&&decor!=null){
   WindowCompat.setDecorFitsSystemWindows(window,false)
   window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
   if(Build.VERSION.SDK_INT>=28)window.attributes=window.attributes.apply{layoutInDisplayCutoutMode=if(Build.VERSION.SDK_INT>=30)WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES}
   WindowCompat.getInsetsController(window,decor).apply{systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE;show(WindowInsetsCompat.Type.statusBars());isAppearanceLightStatusBars=true;show(WindowInsetsCompat.Type.navigationBars())}
  }
  onDispose{if(window!=null&&decor!=null){oldMode?.let(window::setSoftInputMode);if(Build.VERSION.SDK_INT>=28&&oldCutout!=null)window.attributes=window.attributes.apply{layoutInDisplayCutoutMode=oldCutout};WindowCompat.setDecorFitsSystemWindows(window,originalFlags==null||(originalFlags and android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)==0);originalFlags?.let{decor.systemUiVisibility=it};WindowCompat.getInsetsController(window,decor).apply{oldBehavior?.let{systemBarsBehavior=it};oldLight?.let{isAppearanceLightStatusBars=it};if(statusVisible)show(WindowInsetsCompat.Type.statusBars());if(navVisible)show(WindowInsetsCompat.Type.navigationBars())}}}
 }
 BackHandler(onBack=onClose)
 Scaffold(modifier=Modifier.fillMaxSize(),contentWindowInsets=WindowInsets(0),containerColor=OaPalette.PageBg,topBar={if(centerTitle)CenterAlignedTopAppBar(title={Text(title,fontSize=20.sp)},navigationIcon={TextButton(onClose){Text("返回")}},actions=actions,windowInsets=WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal),colors=TopAppBarDefaults.topAppBarColors(containerColor=Color(0xFFEDEDED)))else TopAppBar(title={Text(title,fontSize=20.sp)},navigationIcon={TextButton(onClose){Text("返回")}},actions=actions,windowInsets=WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal),colors=TopAppBarDefaults.topAppBarColors(containerColor=Color(0xFFEDEDED)))}){padding->Box(Modifier.fillMaxSize().padding(padding).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom))){content()}}
}
