package cn.goodsilk.zzdoa

object PasswordSecurity {
 fun allowedWhileRestricted(path:String)=path.substringBefore('?') in setOf("/auth/me","/auth/logout","/auth/remember","/auth/change-password")
 fun validation(password:String,confirmation:String):String?=when {
  password.length !in 6..128->"新密码需为6至128位"
  password=="2026"->"新密码不能使用初始密码2026"
  password!=confirmation->"两次输入的密码不一致"
  else->null
 }
}

data class PasswordPolicy(val requirePasswordChange:Boolean,val revision:Int) {
 companion object {fun from(o:org.json.JSONObject)=PasswordPolicy(o.getBoolean("requirePasswordChange"),o.getInt("revision"))}
}
