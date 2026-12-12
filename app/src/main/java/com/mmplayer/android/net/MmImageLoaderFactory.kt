package com.mmplayer.android.net

import coil.ImageLoader
import coil.ImageLoaderFactory
import com.mmplayer.android.MmApplication

/**
 * Routes Coil's network fetcher (online cover art) through the app's shared OkHttpClient so
 * it inherits the X1-augmented trust manager on API 23-24 — Coil's default is its own bare
 * `OkHttpClient()` with platform-only trust. Discovered by Coil via ServiceLoader
 * (META-INF/services/coil.ImageLoaderFactory); called on first image load, well after
 * [MmApplication.onCreate] has set the instance.
 */
class MmImageLoaderFactory : ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val app = MmApplication.instance
        return ImageLoader.Builder(app)
            .callFactory(app.container.http)
            .build()
    }
}