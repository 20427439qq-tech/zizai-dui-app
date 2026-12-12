import java.util.Properties
import groovy.json.JsonSlurper
import groovy.json.JsonOutput

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
val releaseHistoryFile=rootProject.file("../releases/android.json")
val releases=(JsonSlurper().parse(releaseHistoryFile) as Map<*,*>)["history"] as List<Map<String,Any>>
val currentRelease=releases.first()
val huaweiPrivateConfig=providers.gradleProperty("zzdHuaweiConfig").orNull?.let { JsonSlurper().parse(file(it)) as Map<*,*> }
val huaweiClient=huaweiPrivateConfig?.get("client") as? Map<*,*> ?: emptyMap<Any,Any>()
if(huaweiPrivateConfig!=null)require(huaweiClient["package_name"]=="cn.goodsilk.zzdoa"){"Huawei config belongs to another package"}
val huaweiAppId=providers.gradleProperty("zzdHuaweiAppId").orNull?:huaweiClient["app_id"]?.toString().orEmpty()
val huaweiProjectId=providers.gradleProperty("zzdHuaweiProjectId").orNull?:huaweiClient["project_id"]?.toString().orEmpty()
require(huaweiAppId.isEmpty()||huaweiAppId.matches(Regex("[0-9]{5,30}"))){"Invalid Huawei App ID"}
require(huaweiProjectId.isEmpty()||huaweiProjectId.matches(Regex("[0-9]{5,30}"))){"Invalid Huawei Project ID"}
if(huaweiPrivateConfig!=null)require(huaweiAppId==huaweiClient["app_id"]?.toString()&&huaweiProjectId==huaweiClient["project_id"]?.toString()){"Huawei private config and public build parameters do not match"}
val huaweiAssets=layout.buildDirectory.dir("generated/huaweiPublicConfig")
val generateHuaweiPublicConfig=tasks.register("generateHuaweiPublicConfig") {
 inputs.property("appId",huaweiAppId);inputs.property("projectId",huaweiProjectId);outputs.dir(huaweiAssets)
 doLast {
  val dir=huaweiAssets.get().asFile;dir.deleteRecursively();dir.mkdirs()
  if(huaweiAppId.isNotBlank()&&huaweiProjectId.isNotBlank()) {
   // Push SDK needs these public identifiers. Never package AGC OAuth secrets or API keys.
   val client=mapOf("app_id" to huaweiAppId,"project_id" to huaweiProjectId,"package_name" to "cn.goodsilk.zzdoa")
   dir.resolve("agconnect-services.json").writeText(JsonOutput.toJson(mapOf("configuration_version" to "2.0","client" to client,"app_info" to mapOf("app_id" to huaweiAppId,"package_name" to "cn.goodsilk.zzdoa"))))
  }
 }
}
val releaseAssets=tasks.register<Copy>("generateReleaseHistory") { from(releaseHistoryFile);into(layout.buildDirectory.dir("generated/releaseHistory"));rename { "release-history.json" } }
tasks.named("preBuild") { dependsOn(releaseAssets,generateHuaweiPublicConfig) }
android {
 namespace="cn.goodsilk.zzdoa"
 compileSdk=35
 useLibrary("android.test.runner",false)
 useLibrary("android.test.base",false)
 defaultConfig { applicationId="cn.goodsilk.zzdoa"; minSdk=26; targetSdk=35; versionCode=providers.gradleProperty("zzdVersionCode").orNull?.toInt()?:(currentRelease["versionCode"] as Number).toInt(); versionName=providers.gradleProperty("zzdVersionName").orNull?:currentRelease["versionName"].toString(); testInstrumentationRunner="android.test.InstrumentationTestRunner" }
 sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/releaseHistory"))
 sourceSets.getByName("main").assets.srcDir(huaweiAssets)
 buildFeatures { compose=true; buildConfig=true }
 defaultConfig { buildConfigField("String","HUAWEI_APP_ID","\"$huaweiAppId\"");manifestPlaceholders["huaweiAppId"]=huaweiAppId }
 val privateSigning=providers.gradleProperty("zzdSigningProperties").orNull?.let { path -> Properties().apply { file(path).reader(Charsets.UTF_8).use { load(it) } } }
 signingConfigs { if(privateSigning!=null)create("release"){storeFile=file(privateSigning.getProperty("storeFile"));storePassword=privateSigning.getProperty("storePassword");keyAlias=privateSigning.getProperty("keyAlias");keyPassword=privateSigning.getProperty("keyPassword")} }
 buildTypes { debug { if(privateSigning!=null)signingConfig=signingConfigs.getByName("release") }; release { isMinifyEnabled=false;if(privateSigning!=null)signingConfig=signingConfigs.getByName("release") } }
 compileOptions { sourceCompatibility=JavaVersion.VERSION_17; targetCompatibility=JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget="17" }
}
dependencies {
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation("androidx.compose.foundation:foundation")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-core")
 implementation("androidx.compose.ui:ui")
 implementation("androidx.core:core-ktx:1.15.0")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("com.huawei.hms:push:6.13.0.301")
 implementation("com.huawei.hms:health:6.11.0.300")
 // Health Kit's authorization activity extends FragmentActivity, omitted by its POM.
 implementation("androidx.fragment:fragment:1.8.9")
 implementation("androidx.work:work-runtime-ktx:2.10.0")
 implementation("androidx.browser:browser:1.8.0")
 implementation("androidx.media3:media3-transformer:1.5.1")
 implementation("androidx.media3:media3-effect:1.5.1")
 testImplementation("junit:junit:4.13.2")
 testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
