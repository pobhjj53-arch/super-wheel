package com.superwheel.app.data.update

data class ReleaseInfo(
    val tagName: String,
    val name: String,
    val body: String,
    val htmlUrl: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSizeBytes: Long
)

object ReleaseParser {
    fun parseLatestRelease(json: String): ReleaseInfo? {
        val root = runCatching { MiniJsonParser(json).parseValue() }.getOrNull() as? Map<*, *> ?: return null
        if (root["draft"] == true) return null

        val tagName = (root["tag_name"] as? String)?.trim().orEmpty()
        if (tagName.isEmpty()) return null

        val name = (root["name"] as? String)?.trim().orEmpty().ifEmpty { tagName }
        val body = (root["body"] as? String)?.trim().orEmpty()
        val htmlUrl = (root["html_url"] as? String)?.trim().orEmpty()

        val assets = root["assets"] as? List<*> ?: emptyList<Any?>()
        var apkUrl: String? = null
        var apkName: String? = null
        var apkSizeBytes = 0L

        for (item in assets) {
            val asset = item as? Map<*, *> ?: continue
            val assetName = (asset["name"] as? String)?.trim().orEmpty()
            val downloadUrl = (asset["browser_download_url"] as? String)?.trim().orEmpty()
            val preferred = assetName.startsWith("SuperWheel-", ignoreCase = true)
            if (assetName.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotEmpty() && (preferred || apkUrl == null)) {
                apkName = assetName
                apkUrl = downloadUrl
                apkSizeBytes = (asset["size"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
                if (preferred) break
            }
        }

        return ReleaseInfo(
            tagName = tagName,
            name = name,
            body = body,
            htmlUrl = htmlUrl,
            apkUrl = apkUrl,
            apkName = apkName,
            apkSizeBytes = apkSizeBytes
        )
    }
}

/**
 * Lightweight, zero-dependency JSON parser so release parsing runs identically on Android and JVM unit tests.
 */
private class MiniJsonParser(private val src: String) {
    private var pos = 0

    fun parseValue(): Any? {
        skipWhitespace()
        if (pos >= src.length) error("Unexpected end of JSON")
        return when (val ch = src[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> expectLiteral("true", true)
            'f' -> expectLiteral("false", false)
            'n' -> expectLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> error("Unexpected char '$ch' at $pos")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        pos++ // '{'
        val map = LinkedHashMap<String, Any?>()
        skipWhitespace()
        if (pos < src.length && src[pos] == '}') {
            pos++
            return map
        }
        while (true) {
            skipWhitespace()
            if (pos >= src.length || src[pos] != '"') error("Expected string key at $pos")
            val key = parseString()
            skipWhitespace()
            if (pos >= src.length || src[pos] != ':') error("Expected ':' at $pos")
            pos++
            map[key] = parseValue()
            skipWhitespace()
            if (pos >= src.length) error("Unterminated object")
            when (src[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> error("Expected ',' or '}' at $pos")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        pos++ // '['
        val list = ArrayList<Any?>()
        skipWhitespace()
        if (pos < src.length && src[pos] == ']') {
            pos++
            return list
        }
        while (true) {
            list.add(parseValue())
            skipWhitespace()
            if (pos >= src.length) error("Unterminated array")
            when (src[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return list
                }
                else -> error("Expected ',' or ']' at $pos")
            }
        }
    }

    private fun parseString(): String {
        pos++ // '"'
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= src.length) error("Unterminated escape")
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) error("Invalid unicode escape")
                            val code = src.substring(pos, pos + 4).toInt(16)
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> error("Unknown escape '\\$esc'")
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("Unterminated string")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (src[pos] == '-') pos++
        while (pos < src.length && src[pos] in '0'..'9') pos++
        var isFloat = false
        if (pos < src.length && src[pos] == '.') {
            isFloat = true
            pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        val raw = src.substring(start, pos)
        return if (isFloat) raw.toDouble() else raw.toLong()
    }

    private fun expectLiteral(literal: String, value: Any?): Any? {
        if (!src.startsWith(literal, pos)) error("Expected $literal at $pos")
        pos += literal.length
        return value
    }

    private fun skipWhitespace() {
        while (pos < src.length && src[pos] in charArrayOf(' ', '\t', '\r', '\n')) {
            pos++
        }
    }
}
