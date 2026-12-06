package com.personal.freellm

import android.app.Application
import com.personal.freellm.data.AppSettings
import com.personal.freellm.data.ChatStore
import com.personal.freellm.data.MemoryStore
import com.personal.freellm.data.ProviderStore
import com.personal.freellm.data.StatsRepo
import com.personal.freellm.router.LlmRouter

/** Holds the app-wide singletons shared by the UI and the background server. */
class FreeLlmApp : Application() {
    lateinit var store: ProviderStore
        private set
    lateinit var stats: StatsRepo
        private set
    lateinit var router: LlmRouter
        private set
    lateinit var chats: ChatStore
        private set
    lateinit var memory: MemoryStore
        private set
    lateinit var settings: AppSettings
        private set

    override fun onCreate() {
        super.onCreate()
        store = ProviderStore(this)
        stats = StatsRepo()
        router = LlmRouter(store, stats)
        chats = ChatStore(this)
        memory = MemoryStore(this)
        settings = AppSettings(this)
    }
}
