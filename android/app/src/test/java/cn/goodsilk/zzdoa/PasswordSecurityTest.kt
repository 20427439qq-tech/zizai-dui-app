package cn.goodsilk.zzdoa

import org.junit.Assert.*
import org.junit.Test

class PasswordSecurityTest {
 @Test fun restrictedSessionOnlyAllowsRecoveryRoutes(){
  listOf("/auth/me","/auth/logout","/auth/remember","/auth/change-password").forEach{assertTrue(it,PasswordSecurity.allowedWhileRestricted(it))}
  listOf("/catalog","/social/directory","/admin/password-policy","/auth/login","/auth/change-password/extra","/auth/me/../catalog").forEach{assertFalse(it,PasswordSecurity.allowedWhileRestricted(it))}
 }
 @Test fun requiredChangeValidatesBothPasswordEntriesAndLengthBoundaries(){
  assertNotNull(PasswordSecurity.validation("2026","2026"))
  assertNotNull(PasswordSecurity.validation("12345","12345"))
  assertNull(PasswordSecurity.validation("123456","123456"))
  assertNull(PasswordSecurity.validation("a".repeat(128),"a".repeat(128)))
  assertNotNull(PasswordSecurity.validation("a".repeat(129),"a".repeat(129)))
  assertNotNull(PasswordSecurity.validation("a-long-password","a-different-password"))
 }
 @Test fun superadminDoesNotImplicitlyGrantPasswordManagement(){
  val ordinary=Member("m","001","合成队友",false)
  val superadmin=ordinary.copy(isSuperadmin=true)
  assertFalse(ordinary.canManagePasswords)
  assertFalse(superadmin.canManagePasswords)
  assertFalse(ordinary.passwordChangeRequired)
  assertTrue(ordinary.copy(canManagePasswords=true).canManagePasswords)
 }
}
