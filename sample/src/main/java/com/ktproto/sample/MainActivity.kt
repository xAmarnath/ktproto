package com.ktproto.sample

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import com.ktproto.KtProtoClient
import com.ktproto.KtProtoConfig
import com.ktproto.cache.SharedPrefsCacheStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : Activity() {
    private lateinit var log: TextView
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        log = TextView(this).apply { textSize = 14f; setPadding(24, 24, 24, 24) }
        setContentView(ScrollView(this).apply { addView(log) })

        val botToken = BuildConfig.KTPROTO_BOT_TOKEN
        if (BuildConfig.KTPROTO_API_ID == 0 || BuildConfig.KTPROTO_API_HASH.isBlank() || botToken.isBlank()) {
            append("Set KTPROTO_API_ID, KTPROTO_API_HASH and KTPROTO_BOT_TOKEN before building the sample.")
            return
        }
        val prefs = getSharedPreferences("ktproto", Context.MODE_PRIVATE)
        val cachePrefs = getSharedPreferences("ktproto_cache", Context.MODE_PRIVATE)
        val savedSession = prefs.getString("session", null)
        val client = KtProtoClient(
            KtProtoConfig(
                apiId = BuildConfig.KTPROTO_API_ID,
                apiHash = BuildConfig.KTPROTO_API_HASH,
                session = savedSession,
                defaultDcId = 2,
                mediaConnectionPoolSize = 8,
                cacheStore = SharedPrefsCacheStore(cachePrefs),
            )
        )

        scope.launch {
            try {
                append("starting")
                client.start()
                if (savedSession == null) {
                    append("logging in as bot")
                    client.signInBot(botToken)
                    val s = client.exportSessionString()
                    prefs.edit().putString("session", s).apply()
                    append("saved session (${s.length} chars)")
                }
                append("getMe")
                val me = client.getMe()
                append("me: id=${me.id} @${me.username} first=${me.firstName} isBot=${me.isBot}")
            } catch (e: Throwable) {
                append("error: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    override fun onDestroy() { super.onDestroy(); scope.cancel() }

    private fun append(s: String) {
        runOnUiThread { log.append("$s\n") }
    }
}
