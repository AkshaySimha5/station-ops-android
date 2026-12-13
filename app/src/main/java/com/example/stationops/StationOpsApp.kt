package com.example.stationops

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

/**
 * Application class, used to configure the shared Coil image loader.
 *
 * Firebase Storage download URLs are immutable (each carries its own token) but are served with
 * "Cache-Control: private, max-age=0", which by default makes Coil revalidate them over the
 * network every time a thumbnail scrolls back into view. Ignoring cache headers lets thumbnails
 * come straight from the disk cache, which makes scrolling back through a station much smoother.
 */
class StationOpsApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(250L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
}
