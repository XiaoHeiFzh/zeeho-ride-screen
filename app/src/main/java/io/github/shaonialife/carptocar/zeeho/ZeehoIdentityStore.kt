package io.github.shaonialife.carptocar.zeeho

import android.content.Context

/** Preserves the original PXC phone identity while migrating its private key to encrypted storage. */
class ZeehoIdentityStore(context: Context, private val secrets: ZeehoSecretStore) {
    private val prefs = context.applicationContext.getSharedPreferences("zeeho_identity", Context.MODE_PRIVATE)

    @Synchronized fun loadOrCreate(): PxcIdentity {
        val id = prefs.getString("id", null)
        val public = prefs.getString("public", null)
        val encrypted = secrets.get("identity_private")
        val legacy = prefs.getString("private", null)
        if (id != null && public != null && (encrypted != null || legacy != null)) {
            val privateKey = encrypted ?: legacy!!
            val identity = PxcIdentity.fromEncoded(id, privateKey, public)
            if (encrypted == null) {
                secrets.put("identity_private", privateKey)
                check(secrets.get("identity_private") == privateKey) { "PXC 身份迁移校验失败" }
                prefs.edit().remove("private").apply()
            }
            return identity
        }
        val generated = PxcIdentity.generate()
        secrets.put("identity_private", generated.privateKeyBase64())
        check(secrets.get("identity_private") == generated.privateKeyBase64()) { "PXC 身份保存失败" }
        prefs.edit().putString("id", generated.phoneId).putString("public", generated.publicKeyBase64())
            .remove("private").apply()
        return generated
    }
}
