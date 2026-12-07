package de.gayjetlag.schule

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory

class SchuleApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
    }

    /** Coil uses the same OkHttp client, so images from /api carry the session cookie. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(AppContainer.api.client)
        .crossfade(false)
        .build()
}
