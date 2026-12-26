package com.oficina.patinetetool.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Guarda os perfis criados na oficina no armazenamento interno do celular. */
class CustomProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("custom_profiles", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val KEY = "profiles_json"

    fun loadAll(): List<CustomProfileData> {
        val json = prefs.getString(KEY, null) ?: return emptyList()
        val type = object : TypeToken<List<CustomProfileData>>() {}.type
        return try {
            (gson.fromJson<List<CustomProfileData>>(json, type) ?: emptyList()).filter { profile ->
                profile.name.isNotBlank() &&
                    runCatching {
                        java.util.UUID.fromString(profile.serviceUuid)
                        java.util.UUID.fromString(profile.writeCharUuid)
                        java.util.UUID.fromString(profile.notifyCharUuid)
                    }.isSuccess && profile.maxSpeedKmh in 1..100 &&
                    (!profile.protocolVerified || runCatching {
                        ProtocolTemplateEngine.render(profile.speedTemplateHex, 25L)
                        ProtocolTemplateEngine.render(profile.currentTemplateHex, 100L)
                        parseHex(profile.lockOnHex)
                        parseHex(profile.lockOffHex)
                        parseHex(profile.statusHex)
                    }.isSuccess)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(profile: CustomProfileData) {
        require(profile.name.isNotBlank()) { "Informe o nome do perfil." }
        require(profile.maxSpeedKmh in 1..100) { "Velocidade máxima deve estar entre 1 e 100 km/h." }
        java.util.UUID.fromString(profile.serviceUuid)
        java.util.UUID.fromString(profile.writeCharUuid)
        java.util.UUID.fromString(profile.notifyCharUuid)
        if (profile.protocolVerified) {
            ProtocolTemplateEngine.render(profile.speedTemplateHex, 25L)
            ProtocolTemplateEngine.render(profile.currentTemplateHex, 100L)
            parseHex(profile.lockOnHex)
            parseHex(profile.lockOffHex)
            parseHex(profile.statusHex)
        }
        val current = loadAll().filter { it.name != profile.name }
        val updated = current + profile
        prefs.edit().putString(KEY, gson.toJson(updated)).apply()
    }

    fun delete(name: String) {
        val updated = loadAll().filter { it.name != name }
        prefs.edit().putString(KEY, gson.toJson(updated)).apply()
    }
}
