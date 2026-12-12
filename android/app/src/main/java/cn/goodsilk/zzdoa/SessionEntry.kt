package cn.goodsilk.zzdoa

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel

/** Keep the current tab when Android recreates the activity, and open the group on a fresh start. */
class SessionEntryModel(private val savedState: SavedStateHandle) : ViewModel() {
    fun enter(identity: String): Boolean {
        if (savedState.get<String>("enteredSession") == identity) return false
        savedState["enteredSession"] = identity
        return true
    }

    fun reset() {
        savedState.remove<String>("enteredSession")
    }
}
