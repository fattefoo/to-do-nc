package de.todonc.data.security

import kotlinx.serialization.Serializable
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

@Serializable
data class AccountCredentials(
    val serverUrl: String,
    val loginName: String,
    val appPassword: String,
    val displayName: String? = null,
    val kind: AccountKind = AccountKind.NEXTCLOUD,
) {
    val isLocal: Boolean get() = kind == AccountKind.LOCAL

    /** Stable account identity; deliberately excludes credentials and display name. */
    val accountId: String
        get() {
            if (isLocal) return LOCAL_ACCOUNT_ID
            val normalized = "${normalizeServerUrl(serverUrl)}\n${loginName.trim().lowercase(Locale.ROOT)}"
            return MessageDigest.getInstance("SHA-256")
                .digest(normalized.toByteArray(Charsets.UTF_8))
                .take(8)
                .joinToString("") { byte -> "%02x".format(byte) }
        }

    companion object {
        const val LOCAL_ACCOUNT_ID = "local-profile"
        val Local: AccountCredentials
            get() = AccountCredentials("", "Lokal", "", "Lokales Profil", AccountKind.LOCAL)
    }
}

@Serializable
enum class AccountKind { NEXTCLOUD, LOCAL }

private fun normalizeServerUrl(value: String): String {
    val trimmed = value.trim().trimEnd('/')
    return runCatching {
        val uri = URI(trimmed).normalize()
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return@runCatching trimmed.lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT) ?: return@runCatching trimmed.lowercase(Locale.ROOT)
        val port = when {
            uri.port == 443 && scheme == "https" -> -1
            uri.port == 80 && scheme == "http" -> -1
            else -> uri.port
        }
        URI(scheme, uri.userInfo, host, port, uri.path?.trimEnd('/').orEmpty().ifEmpty { "/" }, null, null)
            .toASCIIString()
            .trimEnd('/')
    }.getOrDefault(trimmed.lowercase(Locale.ROOT))
}

@Serializable
data class StoredAccount(val id: String, val credentials: AccountCredentials)

@Serializable
data class AccountVault(
    val accounts: List<StoredAccount>,
    val activeId: String? = null,
    val legacyId: String? = null,
)

interface CredentialStore {
    fun save(credentials: AccountCredentials)
    fun load(): AccountCredentials?
    fun clear()

    fun loadAll(): List<StoredAccount> = load()?.let { listOf(StoredAccount(it.accountId, it)) }.orEmpty()
    fun activeAccountId(): String? = load()?.accountId
    fun legacyAccountId(): String? = activeAccountId()
    fun setActive(id: String) = Unit
    fun remove(id: String) = Unit
}

class InMemoryCredentialStore : CredentialStore {
    private var vault = AccountVault(emptyList())

    override fun save(credentials: AccountCredentials) {
        val id = credentials.accountId
        val exists = vault.accounts.any { it.id == id }
        vault = vault.copy(
            accounts = if (exists) vault.accounts.map { if (it.id == id) StoredAccount(id, credentials) else it }
            else vault.accounts + StoredAccount(id, credentials),
            activeId = id,
            legacyId = vault.legacyId ?: id.takeUnless { credentials.isLocal },
        )
    }

    override fun load(): AccountCredentials? = vault.accounts.firstOrNull { it.id == vault.activeId }?.credentials

    override fun loadAll(): List<StoredAccount> = vault.accounts.toList()

    override fun activeAccountId(): String? = vault.activeId

    override fun legacyAccountId(): String? = vault.legacyId

    override fun setActive(id: String) {
        if (vault.accounts.any { it.id == id }) vault = vault.copy(activeId = id)
    }

    override fun remove(id: String) {
        val remaining = vault.accounts.filterNot { it.id == id }
        vault = vault.copy(
            accounts = remaining,
            activeId = if (vault.activeId == id) remaining.firstOrNull()?.id else vault.activeId,
        )
    }

    override fun clear() {
        vault = AccountVault(emptyList())
    }
}
