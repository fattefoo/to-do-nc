package de.todonc.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreCredentialStore(context: Context) : CredentialStore {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    override fun save(credentials: AccountCredentials) {
        val current = readVault() ?: migrateLegacyCredentials() ?: AccountVault(emptyList())
        val id = credentials.accountId
        val existing = current.accounts.any { it.id == id }
        val updated = current.copy(
            accounts = if (existing) current.accounts.map { if (it.id == id) StoredAccount(id, credentials) else it }
            else current.accounts + StoredAccount(id, credentials),
            activeId = id,
            legacyId = current.legacyId ?: id.takeUnless { credentials.isLocal },
        )
        writeVault(updated)
    }

    override fun load(): AccountCredentials? {
        val vault = readVault() ?: migrateLegacyCredentials() ?: return null
        return vault.accounts.firstOrNull { it.id == vault.activeId }?.credentials
    }

    override fun loadAll(): List<StoredAccount> =
        (readVault() ?: migrateLegacyCredentials())?.accounts.orEmpty()

    override fun activeAccountId(): String? =
        (readVault() ?: migrateLegacyCredentials())?.activeId

    override fun legacyAccountId(): String? =
        (readVault() ?: migrateLegacyCredentials())?.legacyId

    override fun setActive(id: String) {
        val current = readVault() ?: migrateLegacyCredentials() ?: return
        if (current.accounts.none { it.id == id } || current.activeId == id) return
        writeVault(current.copy(activeId = id))
    }

    override fun remove(id: String) {
        val current = readVault() ?: migrateLegacyCredentials() ?: return
        val remaining = current.accounts.filterNot { it.id == id }
        if (remaining.size == current.accounts.size) return
        writeVault(
            current.copy(
                accounts = remaining,
                activeId = if (current.activeId == id) remaining.firstOrNull()?.id else current.activeId,
            ),
        )
    }

    override fun clear() {
        preferences.edit().remove(VAULT_KEY).remove(CREDENTIALS_KEY).commit()
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    private fun readVault(): AccountVault? {
        val stored = preferences.getString(VAULT_KEY, null) ?: return null
        return try {
            val decoded = decrypt(stored)
            Json.decodeFromString<AccountVault>(decoded)
        } catch (_: Exception) {
            preferences.edit().remove(VAULT_KEY).commit()
            null
        }
    }

    /** Reads and upgrades the original single-credential entry exactly once. */
    private fun migrateLegacyCredentials(): AccountVault? {
        val stored = preferences.getString(CREDENTIALS_KEY, null) ?: return null
        return try {
            val credentials = Json.decodeFromString<AccountCredentials>(decrypt(stored))
            val id = credentials.accountId
            AccountVault(listOf(StoredAccount(id, credentials)), activeId = id, legacyId = id).also {
                writeVault(it)
                preferences.edit().remove(CREDENTIALS_KEY).commit()
            }
        } catch (_: Exception) {
            preferences.edit().remove(CREDENTIALS_KEY).commit()
            null
        }
    }

    private fun writeVault(vault: AccountVault) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(Json.encodeToString(vault).toByteArray(Charsets.UTF_8))
        val value = Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        check(preferences.edit().putString(VAULT_KEY, value).commit()) { "Unable to save encrypted credentials" }
    }

    private fun decrypt(stored: String): String {
        val combined = Base64.decode(stored, Base64.NO_WRAP)
        require(combined.size > IV_LENGTH) { "Invalid encrypted credential data" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(GCM_TAG_BITS, combined.copyOfRange(0, IV_LENGTH)))
        return cipher.doFinal(combined.copyOfRange(IV_LENGTH, combined.size)).toString(Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        getKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun getKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "to-do-nc-credentials"
        const val PREFERENCES = "encrypted_credentials"
        const val CREDENTIALS_KEY = "credentials"
        const val VAULT_KEY = "account_vault"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val GCM_TAG_BITS = 128
    }
}
