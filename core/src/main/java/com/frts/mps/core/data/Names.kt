package com.frts.mps.core.data

import com.frts.mps.core.i18n.Str

/** What the stores refuse in a title or an artist name, and nothing invented. */
enum class NameIssue { Empty, TooLong, VersionTag, Instruction, Placeholder, Featured }

object Names {
    const val MAX_LEN = 100

    private val versionTag = Regex(
        """(?i)(?:^|[^a-z0-9])(?:draft|final|rough|unmastered|unmixed|mix\s*\d+|master\s*v\d+|v\d+)(?:[^a-z0-9]|\z)"""
    )
    private val instruction = Regex(
        """(?i)(?:^|[^a-z0-9])(?:do\s+not\s+(?:release|publish)|tbd|todo|hold|temp)(?:[^a-z0-9]|\z)"""
    )
    private val placeholder = Regex(
        """(?i)(?:^|[^a-z0-9])(?:test|sample|promo|demo|untitled|new\s+track)(?:[^a-z0-9]|\z)"""
    )
    private val featured = Regex("""(?i)(?:^|[^a-z0-9])(?:feat|ft|featuring)(?:[^a-z0-9]|\z)""")

    fun title(value: String): NameIssue? = check(value, allowFeatured = false)

    fun artist(value: String): NameIssue? = check(value, allowFeatured = true)

    private fun check(value: String, allowFeatured: Boolean): NameIssue? {
        val v = value.trim()
        if (v.isEmpty()) return NameIssue.Empty
        if (v.length > MAX_LEN) return NameIssue.TooLong
        if (versionTag.containsMatchIn(v)) return NameIssue.VersionTag
        if (instruction.containsMatchIn(v)) return NameIssue.Instruction
        if (placeholder.containsMatchIn(v)) return NameIssue.Placeholder
        if (!allowFeatured && featured.containsMatchIn(v)) return NameIssue.Featured
        return null
    }

    fun message(issue: NameIssue, arabic: Boolean): String = when (issue) {
        NameIssue.Empty -> Str.required.of(arabic)
        NameIssue.TooLong -> Str.nameTooLong.of(arabic)
        NameIssue.VersionTag -> Str.nameVersionTag.of(arabic)
        NameIssue.Instruction -> Str.nameInstruction.of(arabic)
        NameIssue.Placeholder -> Str.namePlaceholder.of(arabic)
        NameIssue.Featured -> Str.nameFeatured.of(arabic)
    }
}
