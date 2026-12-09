package com.superwheel.app.data.update

data class ParsedVersion(
    val major: String,
    val minor: String,
    val patch: String,
    val preRelease: List<String> = emptyList()
) : Comparable<ParsedVersion> {

    override fun compareTo(other: ParsedVersion): Int {
        compareDigits(major, other.major).let { if (it != 0) return it }
        compareDigits(minor, other.minor).let { if (it != 0) return it }
        compareDigits(patch, other.patch).let { if (it != 0) return it }

        val aPre = preRelease
        val bPre = other.preRelease
        if (aPre.isEmpty() && bPre.isEmpty()) return 0
        if (aPre.isEmpty()) return 1
        if (bPre.isEmpty()) return -1

        val minSize = minOf(aPre.size, bPre.size)
        for (i in 0 until minSize) {
            val aId = aPre[i]
            val bId = bPre[i]
            if (aId == bId) continue
            val aNumeric = aId.all(::isDigit)
            val bNumeric = bId.all(::isDigit)
            val order = when {
                aNumeric && bNumeric -> compareDigits(aId.trimLeadingZeros(), bId.trimLeadingZeros())
                aNumeric -> -1
                bNumeric -> 1
                else -> aId.compareTo(bId)
            }
            if (order != 0) return order
        }
        return aPre.size.compareTo(bPre.size)
    }
}

private fun isDigit(char: Char) = char in '0'..'9'
private fun String.trimLeadingZeros() = trimStart('0').ifEmpty { "0" }
private fun compareDigits(a: String, b: String) =
    if (a.length == b.length) a.compareTo(b) else a.length.compareTo(b.length)

object VersionComparator {
    fun parse(raw: String): ParsedVersion? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val noPrefix = if (trimmed.startsWith('v', ignoreCase = true)) trimmed.substring(1) else trimmed
        val noBuild = noPrefix.substringBefore('+')
        if (noBuild.isEmpty()) return null

        val dashIndex = noBuild.indexOf('-')
        val corePart = if (dashIndex >= 0) noBuild.substring(0, dashIndex) else noBuild
        val prePart = if (dashIndex >= 0) noBuild.substring(dashIndex + 1) else ""

        val coreSegments = corePart.split('.')
        if (coreSegments.isEmpty() || coreSegments.size > 3) return null
        val numbers = Array(3) { "0" }
        for (i in coreSegments.indices) {
            val seg = coreSegments[i]
            if (seg.isEmpty() || !seg.all(::isDigit)) return null
            numbers[i] = seg.trimLeadingZeros()
        }

        val preSegments = if (dashIndex >= 0) {
            if (prePart.isEmpty()) return null
            val parts = prePart.split('.')
            if (parts.any { it.isEmpty() }) return null
            parts
        } else {
            emptyList()
        }

        return ParsedVersion(numbers[0], numbers[1], numbers[2], preSegments)
    }

    fun compare(remoteTag: String, currentVersion: String): Int? {
        val remote = parse(remoteTag) ?: return null
        val current = parse(currentVersion) ?: return null
        return remote.compareTo(current)
    }

    fun isNewer(remoteTag: String, currentVersion: String): Boolean {
        val cmp = compare(remoteTag, currentVersion) ?: return false
        return cmp > 0
    }
}
