package io.github.devapro.app.adb

import org.slf4j.LoggerFactory
import org.w3c.dom.Element as XmlElement
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Parser for Android UI hierarchy XML from uiautomator
 */
object XmlParser {
    private val logger = LoggerFactory.getLogger(XmlParser::class.java)

    /**
     * Parse UI hierarchy XML string into DOM document
     */
    fun parseUiHierarchy(xml: String): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        return builder.parse(InputSource(StringReader(xml)))
    }

    /**
     * Find element in UI hierarchy by selector
     * Returns first matching element or null if not found
     */
    fun findElement(xml: String, selector: ElementSelector): Element? {
        try {
            val doc = parseUiHierarchy(xml)
            val root = doc.documentElement

            return findElementRecursive(root, selector)
        } catch (e: Exception) {
            logger.error("Failed to parse UI hierarchy XML", e)
            throw AdbException("Failed to parse UI hierarchy: ${e.message}", e)
        }
    }

    /**
     * Recursively search for element matching selector
     */
    private fun findElementRecursive(node: XmlElement, selector: ElementSelector): Element? {
        // Check current node
        if (selector.matches(node)) {
            val element = extractElement(node)
            if (element != null) return element
        }

        // Check children
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child is XmlElement) {
                val found = findElementRecursive(child, selector)
                if (found != null) return found
            }
        }

        return null
    }

    /**
     * Extract Element from XML node
     * Returns null if bounds are missing or invalid
     */
    private fun extractElement(node: XmlElement): Element? {
        val boundsStr = node.getAttribute("bounds")
        if (boundsStr.isBlank()) return null

        val bounds = parseBounds(boundsStr) ?: return null

        return Element(
            bounds = bounds,
            text = node.getAttribute("text").takeIf { it.isNotBlank() },
            resourceId = node.getAttribute("resource-id").takeIf { it.isNotBlank() },
            contentDesc = node.getAttribute("content-desc").takeIf { it.isNotBlank() },
            className = node.getAttribute("class").takeIf { it.isNotBlank() }
        )
    }

    /**
     * Find element by app name with case-insensitive matching
     * Searches text and content-desc attributes
     */
    fun findElementCaseInsensitive(xml: String, appName: String): Element? {
        try {
            val doc = parseUiHierarchy(xml)
            val root = doc.documentElement

            return findElementCaseInsensitiveRecursive(root, appName.lowercase())
        } catch (e: Exception) {
            logger.error("Failed to parse UI hierarchy XML", e)
            throw AdbException("Failed to parse UI hierarchy: ${e.message}", e)
        }
    }

    /**
     * Recursively search for element with case-insensitive name match
     */
    private fun findElementCaseInsensitiveRecursive(node: XmlElement, appNameLower: String): Element? {
        // Check current node's text and content-desc
        val nodeText = node.getAttribute("text").lowercase()
        val nodeContentDesc = node.getAttribute("content-desc").lowercase()

        if (nodeText == appNameLower || nodeContentDesc == appNameLower) {
            val element = extractElement(node)
            if (element != null) return element
        }

        // Check children
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child is XmlElement) {
                val found = findElementCaseInsensitiveRecursive(child, appNameLower)
                if (found != null) return found
            }
        }

        return null
    }

    /**
     * Parse bounds string in format "[x1,y1][x2,y2]"
     * Returns null if format is invalid
     */
    private fun parseBounds(boundsStr: String): Bounds? {
        val pattern = """\[(\d+),(\d+)\]\[(\d+),(\d+)\]""".toRegex()
        val match = pattern.matchEntire(boundsStr) ?: return null

        val (x1, y1, x2, y2) = match.destructured
        return Bounds(x1.toInt(), y1.toInt(), x2.toInt(), y2.toInt())
    }
}
