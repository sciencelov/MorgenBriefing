package com.example.morgenbriefing.data.email

import com.example.morgenbriefing.data.security.SecretCipher
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import org.json.JSONObject
import java.io.File

class ImapAccountStore(
    file: File,
    private val cipher: SecretCipher
) {
    private val store = AtomicJsonStore(
        file = file,
        backupCorruptFile = false,
        fromJson = { o ->
            ImapConfig(
                host = o.optString("host", ""),
                port = o.optInt("port", 993),
                username = o.optString("username", ""),
                password = cipher.decrypt(o.optString("encryptedPassword", "")),
                folder = o.optString("folder", "INBOX").ifBlank { "INBOX" },
                useTls = o.optBoolean("useTls", true),
                maxMessages = o.optInt("maxMessages", 20)
            )
        },
        toJson = { cfg ->
            JSONObject()
                .put("host", cfg.host)
                .put("port", cfg.port)
                .put("username", cfg.username)
                .put("encryptedPassword", cipher.encrypt(cfg.password))
                .put("folder", cfg.folder)
                .put("useTls", cfg.useTls)
                .put("maxMessages", cfg.maxMessages)
        }
    )

    fun load(): ImapConfig? = store.loadObject()?.takeIf { it.host.isNotBlank() && it.username.isNotBlank() }

    suspend fun save(config: ImapConfig?) = store.saveObject(config)
}
