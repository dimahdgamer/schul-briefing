package de.gayjetlag.schule

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import de.gayjetlag.schule.push.Notifications
import de.gayjetlag.schule.ui.screens.einstellungen.FcmRegistrar

class SchuleApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
        FcmRegistrar.appContext = this
        Notifications.createChannels(this)
    }

    /** Coil uses the same OkHttp client, so images from /api carry the session cookie. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(AppContainer.api.client)
        .crossfade(false)
        .build()
}
