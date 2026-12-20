package com.couchframe.tv

object MovieNames {
    data class Guess(val title: String, val year: String?)
    fun guess(filename: String): Guess {
        val clean = filename.replace(Regex("(?i)\\.(mkv|mp4|avi|mov|webm|m4v|ts|m3u8|mpd)$"), "")
            .replace(Regex("[._]+"), " ").trim()
        val year = Regex("\\b(19\\d{2}|20\\d{2})\\b").findAll(clean).firstOrNull { it.range.first > 0 }
        val prefix = year?.let { clean.substring(0, it.range.first) } ?: clean
        val title = prefix.split(Regex("(?i)\\b(?:2160p|1080p|720p|480p|4k|web[- ]?dl|webrip|bluray|brrip|x26[45]|hevc|hdr|dual)\\b"), limit = 2).first().trim(' ', '-', '[', '(')
        return Guess(title.ifBlank { clean }, year?.value)
    }
}
