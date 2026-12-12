package cn.goodsilk.zzdoa

internal data class CheckinVerdict(val symbol: String, val label: String, val qualified: Boolean, val failed: Boolean)
internal fun checkinVerdict(status: String?, reason: String?): CheckinVerdict = when (status) {
    "passed" -> CheckinVerdict("✓", reason?.takeIf { it.isNotBlank() } ?: "核验通过", true, false)
    "failed" -> CheckinVerdict("✕", reason?.takeIf { it.isNotBlank() } ?: "核验未通过，请重新上传", false, true)
    "processing" -> CheckinVerdict("", "正在解析并核验", false, false)
    else -> CheckinVerdict("", reason?.takeIf { it.isNotBlank() } ?: "待核验", false, false)
}
