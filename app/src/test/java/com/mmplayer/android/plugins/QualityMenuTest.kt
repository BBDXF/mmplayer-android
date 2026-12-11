package com.mmplayer.android.plugins

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.google.gson.JsonParser
import com.mmplayer.android.plugins.config.PluginUserConfig
import com.mmplayer.android.plugins.config.SecretStore
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Quality-menu smoke tests (desktop onlinepage.tsx:282-318): the pure resolve chain
 * (explicit argument > per-song override > plugin preference; "highest"/blank = plugin default)
 * and the setPreferredQuality persistence round trip through an in-memory Context. The plugin
 * script itself runs under QuickJS on device, so the invoke path is not exercised here.
 */
class QualityMenuTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakePrefs : SharedPreferences {
        val store = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = store.toMutableMap()
        override fun getString(key: String, defValue: String?): String? = store[key] as String? ?: defValue
        override fun getStringSet(key: String, defValue: MutableSet<String>?): MutableSet<String>? = store[key] as MutableSet<String>? ?: defValue
        override fun getInt(key: String, defValue: Int): Int = store[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long = store[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = store[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = store[key] as? Boolean ?: defValue
        override fun contains(key: String) = store.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit(): SharedPreferences.Editor = Editor()
        private inner class Editor : SharedPreferences.Editor {
            override fun putString(key: String, value: String?) = apply { store[key] = value }
            override fun putStringSet(key: String, value: MutableSet<String>?) = apply { store[key] = value }
            override fun putInt(key: String, value: Int) = apply { store[key] = value }
            override fun putLong(key: String, value: Long) = apply { store[key] = value }
            override fun putFloat(key: String, value: Float) = apply { store[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { store[key] = value }
            override fun remove(key: String) = apply { store.remove(key) }
            override fun clear() = apply { store.clear() }
            override fun commit() = true
            override fun apply() = Unit
        }
    }

    private class FakeContext(private val files: File) : ContextWrapper(null) {
        val prefs = mutableMapOf<String, FakePrefs>()
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs.getOrPut(name) { FakePrefs() }
        override fun getFilesDir(): File = files
    }

    private class FakeStore : SecretStore {
        val data = mutableMapOf<String, PluginUserConfig>()
        override fun load(pluginId: String): PluginUserConfig = data[pluginId] ?: PluginUserConfig()
        override fun save(pluginId: String, config: PluginUserConfig) { data[pluginId] = config }
        override fun clear(pluginId: String) { data.remove(pluginId) }
    }

    private fun song(pluginId: String, json: String) = PluginJson.song(pluginId, JsonParser.parseString(json).asJsonObject)

    @Test fun resolveChainPrefersExplicitThenOverrideThenPreferred() {
        val plain = song("demo", """{"id":"s1","title":"晴天","artist":"周杰伦","live":false}""")
        val overridden = PluginJson.withQuality(plain, "flac")
        assertEquals("flac", PluginJson.qualityOverride(overridden))
        // Explicit argument wins over both.
        assertEquals("sq", PluginJson.requestedQuality(overridden, "sq", "hr"))
        // Then the per-song override, then the plugin preference.
        assertEquals("flac", PluginJson.requestedQuality(overridden, null, "hr"))
        assertEquals("hr", PluginJson.requestedQuality(plain, null, "hr"))
        // "highest"/blank everywhere means the plugin default (highest available) — unless a
        // per-song override outranks it.
        assertNull(PluginJson.requestedQuality(plain, "highest", "hr"))
        assertEquals("flac", PluginJson.requestedQuality(overridden, null, "highest"))
        assertNull(PluginJson.requestedQuality(plain, null, ""))
        assertNull(PluginJson.requestedQuality(plain, null, null))
        // The override only tags sourceJson: the id (playlist cross-ref key) stays stable.
        assertEquals(plain.id, overridden.id)
        // pluginArgument strips the tag before calling the plugin.
        assertFalse(PluginJson.pluginArgument(overridden).asJsonObject.has("_mmQualityId"))
    }

    @Test fun preferredQualityRoundTripsThroughPrefs() = runBlocking {
        val context = FakeContext(tmp.root)
        val manager = PluginManager(context, OkHttpClient(), FakeStore())
        assertNull(manager.preferredQuality("demo"))
        manager.setPreferredQuality("demo", "flac")
        assertEquals("flac", manager.preferredQuality("demo"))
        assertEquals("flac", manager.preferredQualities.value["demo"])
        // The menu's first item (✓ 最高可用（默认）) clears the entry.
        manager.setPreferredQuality("demo", null)
        assertNull(manager.preferredQuality("demo"))
        assertEquals("highest", context.prefs.getValue("plugin_qualities").store["demo"])
        manager.setPreferredQuality("demo", "hr")
        // A fresh manager over the same prefs (app restart) reads the preference back.
        assertEquals("hr", PluginManager(context, OkHttpClient(), FakeStore()).preferredQuality("demo"))
    }

    @Test fun menuShowsOnlyWhenPluginHasQualitiesAndSongIsNotLive() {
        File(tmp.root, "plugins").mkdirs()
        listOf("withq", "noq").forEach { File(tmp.root, "plugins/$it.js").writeText("// stub") }
        val context = FakeContext(tmp.root)
        context.prefs["plugin_registry"] = FakePrefs().apply {
            store["items"] = PluginJson.gson.toJson(listOf(
                InstalledPlugin(PluginMetadata("withq", "有音质", "1.0", "music", capabilities = setOf("search", "getMediaSource", "getQualities"))),
                InstalledPlugin(PluginMetadata("noq", "无音质", "1.0", "music", capabilities = setOf("search", "getMediaSource"))),
            ))
        }
        val manager = PluginManager(context, OkHttpClient(), FakeStore())
        assertTrue(manager.supports("withq", "getQualities"))
        assertFalse(manager.supports("noq", "getQualities"))
        // A plugin without getQualities short-circuits to an empty list (no plugin invoke).
        val noq = song("noq", """{"id":"s1","title":"晴天","live":false}""")
        assertEquals(emptyList<AudioQuality>(), runBlocking { manager.qualities(noq) })
        // The live gate hides the 音质… item entirely.
        assertTrue(PluginJson.isLive(song("withq", """{"id":"l1","title":"电台","live":true}""")))
    }
}