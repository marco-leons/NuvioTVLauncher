package com.nuvio.tv.core.cast

import java.io.ByteArrayInputStream
import java.io.StringWriter
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Element
import org.w3c.dom.Node

/** Points the addresses inside HLS and DASH playlists at the relay, so a Cast device asks the phone for every part. */
internal object CastPlaylists {
    private val uriAttribute = Regex("""URI="([^"]*)"""")

    /** [address] as seen from the page at [base]; [address] itself when the two don't combine. */
    fun resolve(base: String, address: String): String =
        if (address.startsWith("http://", true) || address.startsWith("https://", true)) address
        else runCatching { URI(base).resolve(address).toString() }.getOrDefault(address)

    /** [playlist], served from [base], with every address in it changed by [relayed]. */
    fun hls(playlist: String, base: String, relayed: (String) -> String): String =
        playlist.lineSequence().joinToString("\n") { line ->
            val text = line.trim()
            when {
                text.isEmpty() -> line
                text.startsWith("#EXT") -> uriAttribute.replace(line) { match ->
                    val address = match.groupValues[1]
                    // A key kept in the playlist itself (data:) and a DRM's own scheme (skd:) are no addresses to fetch.
                    if (address.isEmpty() || Regex("^(?!https?:)[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE).containsMatchIn(address)) match.value
                    else "URI=\"" + relayed(resolve(base, address)) + "\""
                }
                text.startsWith("#") -> line
                else -> relayed(resolve(base, text))
            }
        }

    /**
     * [manifest], served from [base], with its addresses changed: whole files by [relayed], and those with a number or
     * time still to be filled in by [relayedFolder], which gives an address the rest of the path can follow.
     */
    fun dash(manifest: ByteArray, base: String, relayed: (String) -> String, relayedFolder: (String) -> String): ByteArray {
        val factory = DocumentBuilderFactory.newInstance()
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(manifest))

        fun attribute(element: Element, name: String, from: String) {
            val value = element.getAttribute(name).takeIf { it.isNotEmpty() } ?: return
            val whole = resolve(from, value.replace("$", MARK)).replace(MARK, "$")
            val fill = whole.indexOf('$')
            element.setAttribute(name, if (fill < 0) relayed(whole) else {
                val cut = whole.lastIndexOf('/', fill) + 1
                relayedFolder(whole.substring(0, cut)) + whole.substring(cut)
            })
        }

        fun walk(element: Element, from: String) {
            val children = (0 until element.childNodes.length).map { element.childNodes.item(it) }.filterIsInstance<Element>()
            val own = children.firstOrNull { it.nodeName == "BaseURL" }
            val here = own?.let { resolve(from, it.textContent.trim()) } ?: from
            // Only the innermost BaseURL is a file; the ones above are folders, and are already part of it.
            children.filter { it.nodeName == "BaseURL" }.forEachIndexed { at, node ->
                if (at == 0 && element.nodeName == "Representation" && !here.endsWith("/")) node.textContent = relayed(here)
                else element.removeChild(node as Node)
            }
            when (element.nodeName) {
                "SegmentTemplate" -> { attribute(element, "media", from); attribute(element, "initialization", from) }
                "SegmentURL" -> attribute(element, "media", from)
                "Initialization" -> attribute(element, "sourceURL", from)
            }
            children.filter { it.nodeName != "BaseURL" }.forEach { walk(it, here) }
        }
        walk(doc.documentElement, base)
        val out = StringWriter()
        TransformerFactory.newInstance().newTransformer().transform(DOMSource(doc), StreamResult(out))
        return out.toString().toByteArray(Charsets.UTF_8)
    }

    /** Stands in for the $ of a template while its address is resolved. */
    private const val MARK = "__nuvio__"
}
