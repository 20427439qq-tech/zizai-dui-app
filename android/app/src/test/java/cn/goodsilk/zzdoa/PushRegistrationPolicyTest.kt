package cn.goodsilk.zzdoa
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
class PushRegistrationPolicyTest {
 @Test fun initialCallbackTokenActuallyRegistersWithoutExistingBinding()=runBlocking{var received="";assertTrue(completePushRegistration({"callback"},{error("cached token must be reused")},{true},{received=it}));assertEquals("callback",received)}
 @Test fun blankTokenAndOptOutDuringRequestNeverRegister()=runBlocking{var calls=0;assertFalse(completePushRegistration({""},{""},{true},{calls++}));var enabled=true;assertFalse(completePushRegistration({""},{enabled=false;"late-token"},{enabled},{calls++}));assertEquals(0,calls)}
 @Test fun firstCallbackMustRegisterInsteadOfStopping(){assertTrue(pushSyncNeedsRegistration(true,true,""));assertFalse(pushSyncNeedsRegistration(false,true,""));assertFalse(pushSyncNeedsRegistration(true,false,""));assertFalse(pushSyncNeedsRegistration(true,true,"bound"))}
 @Test fun cachedTokenDoesNotDependOnAnotherHmsCall()=runBlocking{assertEquals("cached",pushRegistrationToken({"cached"}){error("Must not call HMS")})}
 @Test fun callbackMaySupplyTokenWhileRequestReturnsEmpty()=runBlocking{var cached="";assertEquals("callback",pushRegistrationToken({cached}){cached="callback";""})}
 @Test fun emptyTokenIsNotSuccessAndRetryIsBounded()=runBlocking{assertEquals("",pushRegistrationToken({""}){""});assertTrue(retryPushRegistration(0));assertTrue(retryPushRegistration(5));assertFalse(retryPushRegistration(6))}
 @Test fun statusIncludesSafeErrorCodeWithoutRawSecret(){assertTrue(pushRegistrationFailure("取得推送令牌","907135000").contains("907135000"));assertFalse(pushRegistrationFailure("登记","https://secret").contains("secret"))}
}
