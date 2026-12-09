package de.todonc.data.caldav

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

data class DavResponse(
    val href: String,
    val status: Int,
    val properties: Map<String, String>,
    val propertyStatuses: Map<String, Int>,
    val calendarData: String? = null,
    val resourceTypes: Set<String> = emptySet(),
    val calendarComponents: Set<String> = emptySet(),
    val privileges: Set<String> = emptySet(),
    val shares: List<ShareInfo> = emptyList(),
)

data class DavMultistatus(val responses: List<DavResponse>, val syncToken: String? = null)

/** XML request builders and a hardened, namespace-aware WebDAV multistatus parser. */
object DavXml {
    private const val DAV = "DAV:"
    private const val CALDAV = "urn:ietf:params:xml:ns:caldav"
    private const val APPLE = "http://apple.com/ns/ical/"
    private const val CALSERVER = "http://calendarserver.org/ns/"
    private const val OC = "http://owncloud.org/ns"
    private const val NC = "http://nextcloud.org/ns"

    fun principal(): String = propfind("<d:current-user-principal/>")

    fun calendarHome(): String = propfind("<c:calendar-home-set/>")

    fun calendarList(): String = propfind(
        """
        <d:displayname/><d:resourcetype/><c:supported-calendar-component-set/>
        <c:calendar-description/><i:calendar-color/><i:calendar-order/>
        <cs:getctag/><d:sync-token/><d:current-user-privilege-set/>
        <oc:owner-principal/><oc:read-only/>
        <nc:owner-displayname/><oc:invite/>
        """.trimIndent(),
    )

    fun calendarQueryVtodo(): String = """
        <c:calendar-query xmlns:d="$DAV" xmlns:c="$CALDAV">
          <d:prop><d:getetag/><c:calendar-data/></d:prop>
          <c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VTODO"/></c:comp-filter></c:filter>
        </c:calendar-query>
    """.trimIndent()

    fun principalSearch(query: String): String = """
        <d:principal-property-search xmlns:d="$DAV">
          <d:property-search><d:prop><d:displayname/></d:prop><d:match>${escape(query)}</d:match></d:property-search>
          <d:prop><d:displayname/></d:prop>
        </d:principal-property-search>
    """.trimIndent()

    fun syncCollection(token: String): String = """
        <d:sync-collection xmlns:d="$DAV">
          <d:sync-token>${escape(token)}</d:sync-token><d:sync-level>1</d:sync-level>
          <d:prop><d:getetag/><d:getcontenttype/><d:sync-token/></d:prop>
        </d:sync-collection>
    """.trimIndent()

    fun getEtag(): String = propfind("<d:getetag/>")

    fun mkcalendar(name: String, color: String?, description: String?): String {
        val optional = buildString {
            if (color != null) append("<i:calendar-color>${escape(color)}</i:calendar-color>")
            if (description != null) append("<c:calendar-description>${escape(description)}</c:calendar-description>")
        }
        return """
            <c:mkcalendar xmlns:d="$DAV" xmlns:c="$CALDAV" xmlns:i="$APPLE">
              <d:set><d:prop><d:displayname>${escape(name)}</d:displayname>$optional
                <c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set>
              </d:prop></d:set>
            </c:mkcalendar>
        """.trimIndent()
    }

    fun proppatch(name: String? = null, color: String? = null, order: Int? = null, description: String? = null): String {
        require(name != null || color != null || order != null || description != null) { "At least one property is required" }
        val properties = buildString {
            if (name != null) append("<d:displayname>${escape(name)}</d:displayname>")
            if (color != null) append("<i:calendar-color>${escape(color)}</i:calendar-color>")
            if (order != null) append("<i:calendar-order>$order</i:calendar-order>")
            if (description != null) append("<c:calendar-description>${escape(description)}</c:calendar-description>")
        }
        return """
            <d:propertyupdate xmlns:d="$DAV" xmlns:c="$CALDAV" xmlns:i="$APPLE">
              <d:set><d:prop>$properties</d:prop></d:set>
            </d:propertyupdate>
        """.trimIndent()
    }

    fun shareSet(
        principalHref: String,
        readOnly: Boolean,
        commonName: String? = null,
        summary: String? = null,
    ): String {
        val readWrite = if (readOnly) "" else "<oc:read-write/>"
        val optional = buildString {
            if (commonName != null) append("<oc:common-name>${escape(commonName)}</oc:common-name>")
            if (summary != null) append("<oc:summary>${escape(summary)}</oc:summary>")
        }
        return """
            <oc:share xmlns:d="$DAV" xmlns:oc="$OC">
              <oc:set><d:href>${escape(principalHref)}</d:href>$optional$readWrite</oc:set>
            </oc:share>
        """.trimIndent()
    }

    fun shareRemove(principalHref: String): String = """
        <oc:share xmlns:d="$DAV" xmlns:oc="$OC">
          <oc:remove><d:href>${escape(principalHref)}</d:href></oc:remove>
        </oc:share>
    """.trimIndent()

    fun parseMultistatus(xml: String): DavMultistatus {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
        }
        val root = factory.newDocumentBuilder().parse(InputSource(StringReader(xml))).documentElement
        require(root.localName == "multistatus" && root.namespaceURI == DAV) { "Expected DAV multistatus" }
        return DavMultistatus(
            responses = root.childElements().filter { it.localName == "response" && it.namespaceURI == DAV }.map(::parseResponse),
            syncToken = root.childElements().firstOrNull { it.localName == "sync-token" && it.namespaceURI == DAV }
                ?.textContent?.takeIf(String::isNotBlank),
        )
    }

    private fun parseResponse(response: Element): DavResponse {
        val href = response.childElements().firstOrNull { it.localName == "href" && it.namespaceURI == DAV }?.textContent.orEmpty()
        val responseStatus = response.childElements().firstOrNull { it.localName == "status" && it.namespaceURI == DAV }
            ?.textContent?.let(::parseStatus) ?: 207
        val properties = linkedMapOf<String, String>()
        val statuses = linkedMapOf<String, Int>()
        var calendarData: String? = null
        val resourceTypes = linkedSetOf<String>()
        val calendarComponents = linkedSetOf<String>()
        val privileges = linkedSetOf<String>()
        val shares = mutableListOf<ShareInfo>()
        for (propstat in response.childElements().filter { it.localName == "propstat" && it.namespaceURI == DAV }) {
            val status = propstat.childElements().firstOrNull { it.localName == "status" && it.namespaceURI == DAV }
                ?.textContent?.let(::parseStatus) ?: 0
            val prop = propstat.childElements().firstOrNull { it.localName == "prop" && it.namespaceURI == DAV } ?: continue
            for (property in prop.childElements()) {
                val localName = property.localName ?: property.nodeName.substringAfter(':')
                properties[localName] = property.textContent.orEmpty()
                statuses[localName] = status
                if (localName == "calendar-data") calendarData = property.textContent
                if (localName == "resourcetype") resourceTypes += property.descendantElements().mapNotNull { it.localName }
                if (localName == "supported-calendar-component-set") {
                    calendarComponents += property.descendantElements()
                        .filter { it.localName == "comp" }
                        .mapNotNull { it.getAttribute("name").takeIf(String::isNotBlank) }
                }
                if (localName == "current-user-privilege-set") {
                    privileges += property.descendantElements().mapNotNull { it.localName }
                }
                if (localName == "invite") shares += parseShares(property)
            }
        }
        return DavResponse(href, responseStatus, properties, statuses, calendarData, resourceTypes, calendarComponents, privileges, shares)
    }

    private fun parseShares(invite: Element): List<ShareInfo> = invite.descendantElements()
        .filter { it.localName == "user" && it.namespaceURI == OC }
        .mapNotNull { user ->
            val userChildren = user.childElements()
            val principalHref = userChildren.firstOrNull { it.localName == "href" && it.namespaceURI == DAV }
                ?.textContent?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val displayName = userChildren.firstOrNull { it.localName == "common-name" && it.namespaceURI == OC }
                ?.textContent?.takeIf(String::isNotBlank) ?: principalHref.trimEnd('/').substringAfterLast('/')
            val access = userChildren.firstOrNull { it.localName == "access" && it.namespaceURI == OC }
            val readOnly = access?.descendantElements()?.none { it.localName == "read-write" } ?: true
            ShareInfo(
                principalHref = principalHref,
                displayName = displayName,
                readOnly = readOnly,
                accepted = userChildren.any { it.localName == "invite-accepted" && it.namespaceURI == OC },
            )
        }

    private fun parseStatus(line: String): Int = Regex("\\s(\\d{3})(?:\\s|$)").find(line)?.groupValues?.get(1)?.toInt()
        ?: throw IllegalArgumentException("Invalid DAV status line")

    private fun propfind(properties: String): String = """
        <d:propfind xmlns:d="$DAV" xmlns:c="$CALDAV" xmlns:i="$APPLE" xmlns:cs="$CALSERVER" xmlns:oc="$OC" xmlns:nc="$NC">
          <d:prop>$properties</d:prop>
        </d:propfind>
    """.trimIndent()

    private fun escape(value: String): String = buildString(value.length) {
        value.forEach { char ->
            append(when (char) {
                '&' -> "&amp;"
                '<' -> "&lt;"
                '>' -> "&gt;"
                '\"' -> "&quot;"
                '\'' -> "&apos;"
                else -> char.toString()
            })
        }
    }

    private fun Node.childElements(): List<Element> = buildList {
        val nodes = childNodes
        for (index in 0 until nodes.length) {
            val node = nodes.item(index)
            if (node.nodeType == Node.ELEMENT_NODE) add(node as Element)
        }
    }

    private fun Element.descendantElements(): List<Element> = buildList {
        childElements().forEach { child ->
            add(child)
            addAll(child.descendantElements())
        }
    }
}
