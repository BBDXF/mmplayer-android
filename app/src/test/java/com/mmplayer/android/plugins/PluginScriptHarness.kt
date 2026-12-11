package com.mmplayer.android.plugins

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import org.mozilla.javascript.*

/** Safe Rhino scope: every HTTP call is a fixture; no Java packages/network access. */
object PluginScriptHarness {
    fun evaluate(asset: String?, expression: String, fixture: String = ""): String {
        val context = Context.enter()
        try {
            context.languageVersion = Context.VERSION_ES6
            context.optimizationLevel = -1
            val scope = context.initSafeStandardObjects()
            val utility = context.newObject(scope)
            for (method in listOf("base64Encode", "base64Decode", "hexEncode", "hexDecode")) ScriptableObject.putProperty(utility, method, object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any>): Any {
                    val text = Context.toString(args[0])
                    return when (method) {
                        "base64Encode" -> HostUtilities.base64Encode(text)
                        "base64Decode" -> HostUtilities.base64Decode(text)
                        "hexEncode" -> HostUtilities.hexEncode(text)
                        else -> HostUtilities.hexDecode(text)
                    }
                }
            })
            ScriptableObject.putProperty(scope, "util", utility)
            val crypto = context.newObject(scope)
            fun cryptoFn(name: String, fn: (Array<out Any>) -> Any) {
                ScriptableObject.putProperty(crypto, name, object : BaseFunction() {
                    override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any>): Any = fn(args)
                })
            }
            // C++ arg_str/tostr stringifies every argument; opt_str/hash_out only treat undefined as absent.
            fun rawStr(value: Any?): String = when {
                Undefined.isUndefined(value) -> "undefined"
                value == null -> "null"
                else -> Context.toString(value)
            }
            /** hash_out/opt_str: missing or undefined → null (default); anything else stringifies (explicit null → "null"). */
            fun optional(args: Array<out Any>, index: Int): String? = args.getOrNull(index)?.let { if (Undefined.isUndefined(it)) null else rawStr(it) }
            /** js_aes key: missing argument → null ("needs data and key"); otherwise stringified. */
            fun keyArg(args: Array<out Any>, index: Int): String? = if (index < args.size) rawStr(args[index]) else null
            cryptoFn("md5") { HostCrypto.md5(rawStr(it[0])) }
            cryptoFn("sha1") { HostCrypto.sha1(rawStr(it[0]), optional(it, 1)) }
            cryptoFn("sha256") { HostCrypto.sha256(rawStr(it[0]), optional(it, 1)) }
            cryptoFn("sha512") { HostCrypto.sha512(rawStr(it[0]), optional(it, 1)) }
            cryptoFn("hmacMd5") { HostCrypto.hmacMd5(rawStr(it[0]), rawStr(it[1])) }
            cryptoFn("hmacSha1") { HostCrypto.hmacSha1(rawStr(it[0]), rawStr(it[1]), optional(it, 2)) }
            cryptoFn("hmacSha256") { HostCrypto.hmacSha256(rawStr(it[0]), rawStr(it[1]), optional(it, 2)) }
            cryptoFn("aesEncrypt") { args -> HostCrypto.aesEncrypt(rawStr(args.getOrNull(0)), keyArg(args, 1), opts(context, scope, args.getOrNull(2))) }
            cryptoFn("aesDecrypt") { args -> HostCrypto.aesDecrypt(rawStr(args.getOrNull(0)), keyArg(args, 1), opts(context, scope, args.getOrNull(2))) }
            cryptoFn("rsaNoPadEncrypt") { HostCrypto.rsaNoPadEncrypt(rawStr(it[0]), rawStr(it[1]), rawStr(it[2])) }
            cryptoFn("randomHex") { HostCrypto.randomHex(Context.toString(it[0]).trim().toDouble().toInt()) }
            ScriptableObject.putProperty(scope, "crypto", crypto)
            context.evaluateString(scope, """
                var logs=[],console={log:function(x){logs.push(String(x));},warn:function(x){logs.push(String(x));},error:function(x){logs.push(String(x));}};
                var http={get:function(){throw new Error('Unmocked HTTP GET');},post:function(){throw new Error('Unmocked HTTP POST');}};
                var stData={},storage={get:function(k){k=String(k);return Object.prototype.hasOwnProperty.call(stData,k)?JSON.parse(stData[k]):null;},set:function(k,v){stData[String(k)]=JSON.stringify(v===undefined?null:v);},remove:function(k){delete stData[String(k)];}};
                var envData={},env={get:function(k){return Object.prototype.hasOwnProperty.call(envData,k)?String(envData[k]):null;},getAll:function(){return JSON.parse(JSON.stringify(envData));}};
                function form(body){var out={};String(body).split('&').forEach(function(pair){var at=pair.indexOf('=');out[decodeURIComponent(pair.slice(0,at))]=decodeURIComponent(pair.slice(at+1));});return out;}
                function response(value){return {status:200,headers:{},body:JSON.stringify(value)};}
            """.trimIndent(), "host", 1, null)
            val loader = javaClass.classLoader!!
            context.evaluateString(scope, loader.getResourceAsStream("plugins/lyrics_common.js")!!.bufferedReader().use { it.readText() }, "lyrics_common.js", 1, null)
            context.evaluateString(scope, loader.getResourceAsStream("plugins/config_common.js")!!.bufferedReader().use { it.readText() }, "config_common.js", 1, null)
            context.evaluateString(scope, fixture, "fixture", 1, null)
            if (asset != null) context.evaluateString(scope, loader.getResourceAsStream("plugins/$asset")!!.bufferedReader().use { it.readText() }, asset, 1, null)
            return Context.toString(context.evaluateString(scope, expression, "test", 1, null))
        } finally { Context.exit() }
    }

    /** AES opts argument (JS object or undefined) as a Gson object; anything else counts as "no opts". */
    private fun opts(cx: Context, scope: Scriptable, value: Any?): JsonObject? = jsonOf(cx, scope, value) as? JsonObject
    private fun jsonOf(cx: Context, scope: Scriptable, value: Any?): JsonElement = when {
        value == null || Undefined.isUndefined(value) -> JsonNull.INSTANCE
        value is String -> JsonPrimitive(value)
        value is Int -> JsonPrimitive(value)
        value is Double -> JsonPrimitive(value)
        value is Boolean -> JsonPrimitive(value)
        value is Scriptable -> {
            val so = value as Scriptable
            if (so is NativeArray) {
                val array = JsonArray()
                val length = ScriptableObject.getProperty(so, "length")
                if (length is Number) for (i in 0 until length.toInt()) array.add(jsonOf(cx, scope, ScriptableObject.getProperty(so, i.toString())))
                array
            } else {
                val obj = JsonObject()
                for (id in ScriptableObject.getPropertyIds(so)) {
                    val name = Context.toString(id)
                    obj.add(name, jsonOf(cx, scope, ScriptableObject.getProperty(so, name)))
                }
                obj
            }
        }
        else -> JsonNull.INSTANCE
    }
}