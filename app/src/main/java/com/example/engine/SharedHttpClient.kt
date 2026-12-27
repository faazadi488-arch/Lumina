package com.example.engine

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Process-wide OkHttpClient singleton so WebNovelScraper, LuminaRepository, and UniversalAiRepository
 * share a single connection pool, dispatcher thread pool, and TLS session cache.
 */
object SharedHttpClient {
    val instance: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
