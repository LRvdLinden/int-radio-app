package nl.lrvdlinden.tunr.wear

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache

class WearApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        WearStore.init(this)
        PhoneLink.start(this)
    }

    /** Coil met onze OkHttp-client (eigen User-Agent) en een kleine schijfcache voor zenderlogo's */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { Http.client }
        .respectCacheHeaders(false)
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("logos")).maxSizeBytes(16L * 1024 * 1024).build() }
        .build()
}
