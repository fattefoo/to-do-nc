package de.todonc.data.security

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CredentialStoreTest {
    @Test
    fun credentialsJsonRoundTripsThroughInMemoryStore() {
        val expected = AccountCredentials("https://cloud.example.test", "user", "app-password", "Person")
        val encoded = Json.encodeToString(expected)
        org.junit.Assert.assertFalse(encoded.contains("accountId"))
        assertEquals(expected, Json.decodeFromString<AccountCredentials>(encoded))
        val store = InMemoryCredentialStore()
        store.save(expected)
        assertEquals(expected, store.load())
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun accountIdIsStableAcrossNormalizedServerAndLoginValues() {
        val first = AccountCredentials("HTTPS://Cloud.Example.test:443/", " Alice ", "secret")
        val normalized = AccountCredentials("https://cloud.example.test", "alice", "different secret")
        assertEquals(first.accountId, normalized.accountId)
        assertEquals(16, first.accountId.length)
        assertNotEquals(first.accountId, AccountCredentials("https://other.example.test", "alice", "secret").accountId)
        assertNotEquals(first.accountId, AccountCredentials("https://cloud.example.test", "bob", "secret").accountId)
    }

    @Test
    fun inMemoryStoreAddsActivatesSwitchesAndRemovesAccountsWithoutChangingLegacyOwner() {
        val store = InMemoryCredentialStore()
        val first = AccountCredentials("https://cloud.example.test", "alice", "secret-a")
        val second = AccountCredentials("https://cloud.example.test", "bob", "secret-b")

        store.save(first)
        assertEquals(first, store.load())
        assertEquals(first.accountId, store.legacyAccountId())
        store.save(second)
        assertEquals(second, store.load())
        assertEquals(2, store.loadAll().size)
        store.setActive(first.accountId)
        assertEquals(first, store.load())
        store.remove(first.accountId)
        assertEquals(second, store.load())
        assertEquals(first.accountId, store.legacyAccountId())
        store.remove(second.accountId)
        assertNull(store.load())
        assertEquals(first.accountId, store.legacyAccountId())
    }

    @Test
    fun savingSameAccountUpdatesCredentialsInsteadOfDuplicating() {
        val store = InMemoryCredentialStore()
        val original = AccountCredentials("https://cloud.example.test", "alice", "old")
        val updated = original.copy(appPassword = "new", displayName = "Alice")
        store.save(original)
        store.save(updated)
        assertEquals(listOf(StoredAccount(original.accountId, updated)), store.loadAll())
        assertEquals(updated, store.load())
    }

    @Test
    fun localProfileIsStableAndCoexistsWithNextcloudAccounts() {
        val store = InMemoryCredentialStore()
        val local = AccountCredentials.Local
        store.save(local)
        store.save(AccountCredentials.Local)
        assertEquals(AccountCredentials.LOCAL_ACCOUNT_ID, local.accountId)
        assertEquals(1, store.loadAll().size)
        assertEquals(local, store.load())
        assertEquals(null, store.legacyAccountId())

        val server = AccountCredentials("https://cloud.example.test", "alice", "secret")
        store.save(server)
        assertEquals(2, store.loadAll().size)
        assertEquals(setOf(local.accountId, server.accountId), store.loadAll().map { it.id }.toSet())
        store.setActive(local.accountId)
        assertEquals(local, store.load())
        store.remove(local.accountId)
        assertEquals(server, store.load())
    }
}
