package cn.goodsilk.zzdoa

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Floating windows can be measured taller than the fitted window on some phones.
 * Bound the content explicitly; reserve keyboard space inside that bound once. */
@Composable internal fun SafeDialog(onClose:()->Unit,content:@Composable ()->Unit) {
 val context=LocalContext.current
 val host=context.hostActivity()
 val bars=host?.window?.decorView?.let{ViewCompat.getRootWindowInsets(it)}
  ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
 val height=if(Build.VERSION.SDK_INT>=30&&host!=null)host.windowManager.currentWindowMetrics.bounds.height()else context.resources.displayMetrics.heightPixels
 val safeHeight=with(LocalDensity.current){(height-(bars?.top?:0)-(bars?.bottom?:0)).coerceAtLeast(1).toDp()}
 Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=true)) {
  val window=(LocalView.current.parent as? DialogWindowProvider)?.window
  SideEffect{window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)}
  Box(Modifier.fillMaxWidth().heightIn(max=safeHeight).imePadding()){content()}
 }
}
