package com.esde.steamscraper.data.esde

import com.esde.steamscraper.data.model.SteamGameMetadata
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class GamelistXmlManager {

    data class GamelistEntry(
        val path: String,
        val tags: LinkedHashMap<String, String> = linkedMapOf()
    )

    fun readExistingGamePaths(gamelistFile: File): Set<String> {
        if (!gamelistFile.isFile) return emptySet()
        return parseGamelist(gamelistFile).games.keys
    }

    fun mergeAndWrite(
        gamelistFile: File,
        updates: Map<String, SteamGameMetadata>, // key = "./GameName.steam"
        preserveUserMetadata: Boolean = true,
        overwriteExistingFields: Boolean = true
    ) {
        if (updates.isEmpty()) return

        val parsed = if (gamelistFile.isFile) {
            parseGamelist(gamelistFile)
        } else {
            ParsedGamelist()
        }

        for ((gamelistPath, meta) in updates) {
            val existing = parsed.games[gamelistPath]
            val merged = LinkedHashMap<String, String>()

            // Start with existing fields if preserving metadata or not overwriting
            if (existing != null) {
                for ((tag, value) in existing.tags) {
                    if (tag == "path") continue
                    if (preserveUserMetadata && tag in USER_OWNED_TAGS) {
                        merged[tag] = value
                    } else if (tag !in SCRAPED_TAGS) {
                        // Preserve any unknown/custom tags
                        merged[tag] = value
                    } else if (!overwriteExistingFields && value.isNotBlank()) {
                        merged[tag] = value
                    }
                }
            }

            fun putScraped(tag: String, value: String?) {
                if (value.isNullOrBlank()) return
                if (overwriteExistingFields || !merged.containsKey(tag)) {
                    merged[tag] = value
                }
            }

            putScraped("name", meta.name)
            putScraped("desc", meta.description)
            putScraped("rating", meta.rating?.let { formatRating(it) })
            putScraped("releasedate", meta.releaseDateIso)
            putScraped("developer", meta.developer)
            putScraped("publisher", meta.publisher)
            putScraped("genre", meta.genre)
            putScraped("players", meta.players)

            // Re-order so standard ES-DE scraped tags appear neatly first, followed by preserved user tags
            val ordered = LinkedHashMap<String, String>()
            ordered["path"] = gamelistPath
            for (tag in PREFERRED_TAG_ORDER) {
                merged[tag]?.let { ordered[tag] = it }
            }
            for ((tag, value) in merged) {
                if (tag !in ordered) {
                    ordered[tag] = value
                }
            }

            parsed.games[gamelistPath] = GamelistEntry(path = gamelistPath, tags = ordered)
        }

        val xmlContent = serializeGamelist(parsed)
        writeAtomically(gamelistFile, xmlContent)
    }

    internal data class ParsedGamelist(
        val preservedTopLevelXml: MutableList<String> = mutableListOf(),
        val games: LinkedHashMap<String, GamelistEntry> = linkedMapOf()
    )

    internal fun parseGamelist(file: File): ParsedGamelist {
        val result = ParsedGamelist()
        if (!file.isFile || file.length() == 0L) return result

        val doc = runCatching {
            DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isExpandEntityReferences = false
            }.newDocumentBuilder().parse(file)
        }.getOrNull() ?: return result

        val root = doc.documentElement ?: return result
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            if (el.tagName == "game") {
                val tags = LinkedHashMap<String, String>()
                val gameChildren = el.childNodes
                for (j in 0 until gameChildren.length) {
                    val child = gameChildren.item(j)
                    if (child.nodeType != Node.ELEMENT_NODE) continue
                    val childEl = child as Element
                    tags[childEl.tagName] = childEl.textContent ?: ""
                }
                val path = tags["path"]?.trim()
                if (!path.isNullOrEmpty()) {
                    result.games[path] = GamelistEntry(path = path, tags = tags)
                }
            } else {
                result.preservedTopLevelXml.add(serializeElement(el, indentLevel = 1))
            }
        }
        return result
    }

    private fun serializeGamelist(parsed: ParsedGamelist): String = buildString {
        appendLine("""<?xml version="1.0"?>""")
        appendLine("<gameList>")
        for (extraBlock in parsed.preservedTopLevelXml) {
            appendLine(extraBlock)
        }
        for (entry in parsed.games.values) {
            appendLine("\t<game>")
            for ((tag, value) in entry.tags) {
                append("\t\t<").append(tag).append(">")
                append(escapeXml(value))
                append("</").append(tag).appendLine(">")
            }
            appendLine("\t</game>")
        }
        appendLine("</gameList>")
    }

    private fun serializeElement(el: Element, indentLevel: Int): String = buildString {
        val indent = "\t".repeat(indentLevel)
        append(indent).append("<").append(el.tagName)
        val attrs = el.attributes
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i)
            append(" ").append(attr.nodeName).append("=\"").append(escapeXml(attr.nodeValue)).append("\"")
        }

        val childElements = mutableListOf<Element>()
        val children = el.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == Node.ELEMENT_NODE) {
                childElements.add(child as Element)
            }
        }

        if (childElements.isEmpty()) {
            val text = el.textContent ?: ""
            append(">").append(escapeXml(text)).append("</").append(el.tagName).append(">")
        } else {
            appendLine(">")
            for (child in childElements) {
                appendLine(serializeElement(child, indentLevel + 1))
            }
            append(indent).append("</").append(el.tagName).append(">")
        }
    }

    private fun writeAtomically(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmpFile = File(target.parentFile, "${target.name}.tmp")
        val bakFile = File(target.parentFile, "${target.name}.bak")

        tmpFile.writeText(content, Charsets.UTF_8)

        if (target.exists()) {
            runCatching { target.copyTo(bakFile, overwrite = true) }
        }

        if (!tmpFile.renameTo(target)) {
            // Fallback for Android external storage FUSE filesystems where renameTo over existing file can fail
            if (target.exists()) {
                target.delete()
            }
            if (!tmpFile.renameTo(target)) {
                tmpFile.copyTo(target, overwrite = true)
                tmpFile.delete()
            }
        }
    }

    private fun formatRating(rating: Double): String {
        val clamped = rating.coerceIn(0.0, 1.0)
        return String.format(Locale.US, "%.2f", clamped)
    }

    private fun escapeXml(input: String): String = buildString(input.length + 16) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> {
                    // Strip illegal XML 1.0 control characters while preserving tab/newline/CR
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        append(ch)
                    }
                }
            }
        }
    }

    companion object {
        private val SCRAPED_TAGS = setOf(
            "name", "desc", "rating", "releasedate",
            "developer", "publisher", "genre", "players"
        )

        private val USER_OWNED_TAGS = setOf(
            "favorite", "hidden", "kidgame", "broken", "completed",
            "playcount", "lastplayed", "sortname", "altemulator",
            "controller", "collections"
        )

        private val PREFERRED_TAG_ORDER = listOf(
            "name", "sortname", "desc", "rating", "releasedate",
            "developer", "publisher", "genre", "players",
            "favorite", "hidden", "kidgame", "broken", "completed",
            "playcount", "lastplayed", "altemulator", "controller", "collections"
        )
    }
}
