package de.todonc.data.caldav

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListMetadataCodecTest {
    private val id = "123e4567-e89b-12d3-a456-426614174000"

    @Test
    fun encodesCompactJsonAndRoundTripsMetadata() {
        val metadata = ListMetadata(listId = id, parentListId = "987e6543-e21b-12d3-a456-426614174000")

        val encoded = ListMetadataCodec.encode(metadata)

        assertEquals(
            "{\"app\":\"to-do-nc\",\"v\":1,\"listId\":\"$id\",\"parentListId\":\"987e6543-e21b-12d3-a456-426614174000\"}",
            encoded,
        )
        assertEquals(metadata, ListMetadataCodec.decode(encoded, "/calendars/user/list/"))
    }

    @Test
    fun validMetadataWithoutParentUsesNullParent() {
        val decoded = ListMetadataCodec.decode("""{"app":"to-do-nc","v":1,"listId":"$id"}""", "/list")

        assertEquals(id, decoded.listId)
        assertNull(decoded.parentListId)
    }

    @Test
    fun acceptsMyDayAppMetadataAndPreservesAppName() {
        val metadata = ListMetadata(app = "to-do-nc-myday", listId = id)

        assertEquals(metadata, ListMetadataCodec.decode(ListMetadataCodec.encode(metadata), "/my-day"))
    }

    @Test
    fun invalidDescriptionsUseStableHrefBasedFallback() {
        listOf(null, "", "  ", "Shopping list", "not json", "{broken", "[]",
            "{\"app\":\"other\",\"v\":1,\"listId\":\"$id\"}",
            "{\"app\":\"to-do-nc-unknown\",\"v\":1,\"listId\":\"$id\"}",
            "{\"app\":\"to-do-nc\",\"v\":2,\"listId\":\"$id\"}",
            "{\"app\":\"to-do-nc\",\"v\":1,\"listId\":\"not-a-uuid\"}",
        ).forEach { description ->
            assertFallback(description, "/calendars/user/list/")
        }
    }

    @Test
    fun fallbackIdsAreStableDistinctAndUtf8Based() {
        val href = "/calendars/üser/家/"
        val expected = UUID.nameUUIDFromBytes(href.toByteArray(Charsets.UTF_8)).toString()

        assertEquals(expected, ListMetadataCodec.decode("old text", href).listId)
        assertEquals(expected, ListMetadataCodec.decode("old text", href).listId)
        assertNotEquals(
            ListMetadataCodec.decode("old text", href).listId,
            ListMetadataCodec.decode("old text", "/calendars/üser/別/").listId,
        )
        assertNull(ListMetadataCodec.decode("old text", href).parentListId)
    }

    @Test
    fun rejectsMetadataMissingRequiredIdentityFields() {
        assertFallback("""{"v":1,"listId":"$id"}""", "/list")
        assertFallback("""{"app":"to-do-nc","listId":"$id"}""", "/list")
    }

    private fun assertFallback(description: String?, href: String) {
        val decoded = ListMetadataCodec.decode(description, href)
        assertEquals(UUID.nameUUIDFromBytes(href.toByteArray(Charsets.UTF_8)).toString(), decoded.listId)
        assertEquals("to-do-nc", decoded.app)
        assertEquals(1, decoded.v)
        assertNull(decoded.parentListId)
        assertTrue(decoded.listId.isNotBlank())
    }
}
