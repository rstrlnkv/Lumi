package ru.digitalpunk.lumi.data.privatetabs

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/** What is stored of a private tab: nothing else. [sessionState] is Gecko's session JSON. */
data class PrivateStoredTab(val id: String, val url: String, val title: String, val sessionState: String?)

/** The plaintext: `int version | int count | per tab: str id, str url, str title, bool hasState, [str state]`; a str is an int length and UTF-8. */
internal object PrivateTabsCodec {
    private const val VERSION = 1
    const val MAX_TABS = 10_000
    private const val MAX_FIELD_BYTES = 2 * 1024 * 1024

    /** Three length-prefixed fields and the state flag, excluding the optional state itself. */
    fun metadataBytes(tab: PrivateStoredTab): Int? {
        var bytes = 3 * Int.SIZE_BYTES + 1
        for (text in listOf(tab.id, tab.url, tab.title)) {
            val size = text.toByteArray().size
            if (size > MAX_FIELD_BYTES) return null
            bytes += size
        }
        return bytes
    }

    const val HEADER_BYTES = 2 * Int.SIZE_BYTES

    fun encode(tabs: List<PrivateStoredTab>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).apply {
            writeInt(VERSION)
            writeInt(tabs.size)
            tabs.forEach {
                writeUtf8(it.id)
                writeUtf8(it.url)
                writeUtf8(it.title)
                writeBoolean(it.sessionState != null)
                it.sessionState?.let { s -> writeUtf8(s) }
            }
        }
        return bytes.toByteArray()
    }

    /** Null for an unknown version, a count or length out of range, a short input or trailing bytes. */
    fun decode(bytes: ByteArray): List<PrivateStoredTab>? = try {
        val input = ByteArrayInputStream(bytes)
        val data = DataInputStream(input)
        if (data.readInt() != VERSION) {
            null
        } else {
            val count = data.readInt()
            if (count !in 0..MAX_TABS) {
                null
            } else {
                val tabs = List(count) {
                    PrivateStoredTab(data.readText(input), data.readText(input), data.readText(input), if (data.readBoolean()) data.readText(input) else null)
                }
                tabs.takeIf { input.available() == 0 }
            }
        }
    } catch (_: IOException) {
        null
    }

    private fun DataOutputStream.writeUtf8(text: String) {
        val utf8 = text.toByteArray(Charsets.UTF_8)
        writeInt(utf8.size)
        write(utf8)
    }

    /** The length is checked against the limit and the bytes left before anything is allocated. */
    private fun DataInputStream.readText(input: ByteArrayInputStream): String {
        val size = readInt()
        if (size !in 0..MAX_FIELD_BYTES || size > input.available()) throw IOException()
        return ByteArray(size).also(::readFully).toString(Charsets.UTF_8)
    }
}
