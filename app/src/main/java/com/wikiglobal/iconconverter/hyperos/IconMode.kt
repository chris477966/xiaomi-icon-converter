package com.wikiglobal.iconconverter.hyperos

/** Only the observed stock -> custom transition can be owned by the converter. */
enum class IconMode { STOCK, CUSTOM, MISSING, OTHER, UNREADABLE, UNSUPPORTED;
    companion object {
        fun parse(result: RootOperation): IconMode = when {
            !result.success -> UNREADABLE
            result.message == "unsupported" -> UNSUPPORTED
            result.message == "null" -> MISSING
            result.message == "0" -> STOCK
            result.message == "1" -> CUSTOM
            else -> OTHER
        }
    }
}

internal object K90IconMode {
    // Keep the allowlist narrow until other builds have passed the same A/B/A test.
    private val guard = """
        [ "$(getprop ro.product.device)" = annibale ] &&
        [ "$(getprop ro.mi.os.version.name)" = OS4.0 ] &&
        [ "$(am get-current-user)" = 0 ] &&
        [ "$(dumpsys package com.miui.home | grep versionName= | sed -n '1p' | cut -d= -f2)" = RELEASE-8.01.02.9259-261013-11161138-R ] &&
        cmd package resolve-activity --brief --user current -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1 | grep -q '^com.miui.home/' ||
        { echo unsupported; exit 0; }
    """.trimIndent()
    val read = "$guard\nsettings get global is_default_icon"

    fun change(custom: Boolean, sha: String, identity: String? = null): String {
        require(sha.matches(Regex("[0-9a-f]{64}")))
        val identityCheck = identity?.let {
            require(it.matches(Regex("[0-9]+:[0-9]+")))
            """[ "$(stat -c %d:%i /data/system/theme/icons)" = "$it" ] || exit 1"""
        } ?: "exit 1"
        val target = if (custom) 1 else 0
        return """
            $guard
            sha256sum /data/system/theme/icons | grep -q '^$sha ' || exit 1
            [ "$(settings get global is_default_icon)" = ${1 - target} ] || exit 1
            $identityCheck
            settings put global is_default_icon $target || exit 1
            settings get global is_default_icon
        """.trimIndent()
    }
}
