package com.example.androidmaiden.platform

import androidx.compose.runtime.*
import java.util.*
import javax.xml.parsers.*
import org.w3c.dom.*

private val desktopStrings: Map<String, String> by lazy {
    val factory = DocumentBuilderFactory.newInstance()
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    val strings = DesktopStringResources::class.java.getResourceAsStream("/strings.xml")
    strings?.use { input ->
        val elements = factory.newDocumentBuilder().parse(input).getElementsByTagName("string")
        buildMap {
            for (index in 0 until elements.length) {
                val element = elements.item(index) as Element
                put(element.getAttribute("name"), element.textContent.replace("\\n", "\n").replace("\\'", "'"))
            }
        }
    }.orEmpty()
}

private object DesktopStringResources

/** Reads a label from the default app string resources packaged for desktop. */
@Composable
actual fun stringResource(id: String): String = desktopStrings[id] ?: id

/** Formats a desktop label with the same positional arguments used by Android resources. */
@Composable
actual fun stringResource(id: String, vararg formatArgs: Any): String =
    desktopStrings[id]?.let { String.format(Locale.ROOT, it, *formatArgs) } ?: id
