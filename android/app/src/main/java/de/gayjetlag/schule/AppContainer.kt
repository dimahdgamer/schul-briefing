package de.gayjetlag.schule

import android.content.Context
import de.gayjetlag.schule.data.Prefs
import de.gayjetlag.schule.net.Api
import de.gayjetlag.schule.net.PersistentCookieJar
import de.gayjetlag.schule.net.ResponseCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** The few app-wide objects. No DI framework: read AppContainer.api, .prefs, .scope. */
object AppContainer {
    lateinit var api: Api
        private set
    lateinit var prefs: Prefs
        private set

    /** Scope for work that must outlive a screen (logout, badge). */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun init(context: Context) {
        val app = context.applicationContext
        val cookies = PersistentCookieJar(app)
        val client = OkHttpClient.Builder()
            .cookieJar(cookies)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
            }
            .build()
        val cache = ResponseCache(File(app.noBackupFilesDir, "api-cache"))
        api = Api(BuildConfig.BASE_URL, client, cache, cookies)
        prefs = Prefs(app)
    }

    val USER_AGENT = "SchuleAndroid/${BuildConfig.VERSION_NAME}"
}
