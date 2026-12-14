package ru.digitalpunk.lumi.about

import io.github.rstrlnkv.changelog.readChangelog
import java.time.LocalDate

/** The original, flat Lumi API. The history screen reads the same document with its groups intact. */
data class Release(val version: String, val date: LocalDate?, val items: List<String>)

fun parseChangelog(text: String): List<Release> =
    readChangelog(text).map { Release(it.version, it.date, it.items) }
