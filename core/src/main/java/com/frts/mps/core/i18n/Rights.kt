package com.frts.mps.core.i18n

/** The four roles the distributor offers, in its own order. */
val RIGHTS_ROLES = listOf("music", "lyrics", "music_lyrics", "actor")

/*
 * One reader for a rights role, wherever it was stored: our code, the
 * distributor's code, or the words a person chose. An unknown value is never
 * guessed at; it comes back exactly as it was stored.
 */
private val ROLE_WORDS: List<Pair<String, List<String>>> = listOf(
    "composer" to listOf("music", "composer", "موسيقى", "ألحان", "الحان", "لحن", "تأليف", "تاليف"),
    "lyricist" to listOf("lyrics", "lyricist", "كلمات", "كلمة"),
    "composer_lyricist" to listOf(
        "music_lyrics", "composer_lyricist",
        "موسيقى وكلمات", "ألحان وكلمات", "الحان وكلمات", "تأليف ولحن", "تأليف و لحن"
    ),
    "performer" to listOf("actor", "performer", "ممثل", "مؤدي"),
    "mastering" to listOf("mastering", "ماسترينج")
)

fun rightsRoleNorm(raw: String?): String? {
    val s = (raw ?: "").trim().lowercase()
    if (s.isEmpty()) return null
    for ((canon, words) in ROLE_WORDS) {
        if (words.any { it.trim().lowercase() == s }) return canon
    }
    return null
}

fun rightsRoleLabel(key: String, arabic: Boolean): String = when (rightsRoleNorm(key)) {
    "composer" -> Str.roleMusic.of(arabic)
    "lyricist" -> Str.roleLyrics.of(arabic)
    "composer_lyricist" -> Str.roleMusicLyrics.of(arabic)
    "performer" -> Str.roleActor.of(arabic)
    "mastering" -> Str.roleMastering.of(arabic)
    else -> key
}

/** The single credit the distributor asks for, read off the rights holders so
 *  the two never disagree and a role never travels without its name. */
fun creditRoleOf(writers: List<Pair<String, String>>): String {
    val roles = writers.filter { it.second.isNotBlank() }.mapNotNull { rightsRoleNorm(it.first) }
    if (roles.contains("composer_lyricist")) return "composer_lyricist"
    if (roles.contains("composer") && roles.contains("lyricist")) return "composer_lyricist"
    if (roles.contains("lyricist")) return "lyricist"
    if (roles.contains("composer")) return "composer"
    if (roles.contains("mastering")) return "mastering"
    if (roles.contains("performer")) return "performer"
    return ""
}

fun creditNameOf(writers: List<Pair<String, String>>): String =
    writers.map { it.second.trim() }.filter { it.isNotEmpty() }.joinToString(" · ")
