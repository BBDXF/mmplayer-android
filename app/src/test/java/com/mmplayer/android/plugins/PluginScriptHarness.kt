package com.mmplayer.android.plugins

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
            for (method in listOf("base64Encode", "base64Decode")) ScriptableObject.putProperty(utility, method, object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any>): Any {
                    val text = Context.toString(args[0])
                    return if (method == "base64Encode") HostUtilities.base64Encode(text) else HostUtilities.base64Decode(text)
                }
            })
            ScriptableObject.putProperty(scope, "util", utility)
            val crypto = context.newObject(scope)
            ScriptableObject.putProperty(crypto, "md5", object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any>): Any = HostCrypto.md5(Context.toString(args[0]))
            })
            ScriptableObject.putProperty(crypto, "hmacMd5", object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any>): Any = HostCrypto.hmacMd5(Context.toString(args[0]), Context.toString(args[1]))
            })
            ScriptableObject.putProperty(scope, "crypto", crypto)
            context.evaluateString(scope, """
                var logs=[],console={log:function(x){logs.push(String(x));},warn:function(x){logs.push(String(x));},error:function(x){logs.push(String(x));}};
                var http={get:function(){throw new Error('Unmocked HTTP GET');},post:function(){throw new Error('Unmocked HTTP POST');}};
                var storage={get:function(){return null;},set:function(){}};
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
}
