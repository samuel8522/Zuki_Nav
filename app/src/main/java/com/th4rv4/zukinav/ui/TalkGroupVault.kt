package com.th4rv4.zukinav.ui

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Device-private named talkgroups; no plaintext room keys in preferences. */
class TalkGroupVault(context: Context) {
    private val prefs = context.getSharedPreferences("stormtrail_talk_groups", Context.MODE_PRIVATE)
    private val alias = "stormtrail.talkgroups.v1"
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun validate(raw:String):Boolean {
        if(raw.length>16000)return false
        val groups=JSONArray(raw);if(groups.length()>20)return false
        for(i in 0 until groups.length()){
            val g=groups.getJSONObject(i)
            if(g.getString("name").length !in 1..32 || g.getString("code").length !in 16..64 ||
               g.getString("mode") !in listOf("online","nearby") || g.optString("service","voice") !in listOf("voice","video","data"))return false
        }
        return true
    }
    @Synchronized fun save(raw:String):Boolean = try {
        if(!validate(raw))false else {
            val c=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
            val data=c.doFinal(raw.toByteArray(Charsets.UTF_8))
            prefs.edit().putString("groups",Base64.encodeToString(c.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(data,Base64.NO_WRAP)).commit()
        }
    } catch (_:Exception){false}
    @Synchronized fun load():String = try {
        val stored=prefs.getString("groups",null)
        if(stored==null)"[]" else {
            val parts=stored.split(":")
            val c=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP))) }
            val raw=String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),Charsets.UTF_8)
            if(validate(raw))raw else "null"
        }
    } catch (_:Exception){"null"}
    @Synchronized fun saveSession(raw:String):Boolean = try {
        if(raw.isEmpty()) prefs.edit().remove("directorySession").commit()
        else if(raw.length>4096) false
        else {
            val value=org.json.JSONObject(raw)
            if(value.getString("token").length !in 32..2048 || !value.getString("key").matches(Regex("[a-f0-9]{64}"))) false
            else {
                val c=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key()) }
                c.updateAAD("stormtrail-directory-session-v1".toByteArray())
                val data=c.doFinal(raw.toByteArray(Charsets.UTF_8))
                prefs.edit().putString("directorySession",Base64.encodeToString(c.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(data,Base64.NO_WRAP)).commit()
            }
        }
    } catch (_:Exception){false}
    @Synchronized fun loadSession():String = try {
        val stored=prefs.getString("directorySession",null)
        if(stored==null)"null" else {
            val parts=stored.split(":")
            val c=Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP))) }
            c.updateAAD("stormtrail-directory-session-v1".toByteArray())
            String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),Charsets.UTF_8)
        }
    } catch (_:Exception){"null"}
}
