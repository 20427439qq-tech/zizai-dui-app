package cn.goodsilk.zzdoa

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SessionStore(context:Context):CookieJar {
 private val prefs=context.getSharedPreferences("private_session",Context.MODE_PRIVATE)
 private val origin="https://zzd.goodsilk.cn".toHttpUrl()
 private val cookies=mutableListOf<Cookie>()
 init { runCatching { prefs.getString("sealed",null)?.let { sealed ->
  val parts=sealed.split('.');require(parts.size==2)
  val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)))
  val values=JSONArray(String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),Charsets.UTF_8))
  for(i in 0 until values.length()) Cookie.parse(origin,values.getString(i))?.let { if(persistent()||it.expiresAt>System.currentTimeMillis())cookies.add(it) }
 } }.onFailure { prefs.edit().remove("sealed").apply();cookies.clear() } }
 private fun key():SecretKey {
  val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
  (store.getKey("zzd-session-v1",null) as? SecretKey)?.let{return it}
  return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{init(KeyGenParameterSpec.Builder("zzd-session-v1",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())}.generateKey()
 }
 @Synchronized override fun saveFromResponse(url:HttpUrl,cookies:List<Cookie>) {
  if(url.host!=origin.host||!url.isHttps)return
  for(c in cookies.filter{it.name=="zzd_session"&&it.secure&&it.httpOnly&&it.domain==origin.host}) {
   this.cookies.removeAll{it.name==c.name};if(c.expiresAt>System.currentTimeMillis())this.cookies.add(c)
  }; persist()
 }
 @Synchronized override fun loadForRequest(url:HttpUrl):List<Cookie> = if(url.host==origin.host&&url.isHttps)cookies.filter{(persistent()||it.expiresAt>System.currentTimeMillis())&&it.matches(url)} else emptyList()
 private fun persist() {
  if(cookies.isEmpty()){prefs.edit().remove("sealed").commit();return}
  val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key())
  val data=JSONArray(cookies.map{it.toString()}).toString().toByteArray()
  val sealed=Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+"."+Base64.encodeToString(cipher.doFinal(data),Base64.NO_WRAP)
  check(prefs.edit().putString("sealed",sealed).commit()){ "无法保存安全登录状态" }
 }
 fun persistent()=prefs.getBoolean("until_logout",false)
 @Synchronized fun hasSession()=cookies.isNotEmpty()
 @Synchronized fun rememberUntilLogout(){check(prefs.edit().putBoolean("until_logout",true).commit())}
 @Synchronized fun clear(){cookies.clear();prefs.edit().clear().commit()}
}
