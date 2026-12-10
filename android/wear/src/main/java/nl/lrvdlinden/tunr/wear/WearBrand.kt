package nl.lrvdlinden.tunr.wear

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json

/** Naam, adressen en de openbare statistiek-instellingen (zelfde waarden als android/app/.../Brand.kt). */
object WearBrand {
    const val NAME = "Tunr"
    const val APP_ID = "nl.lrvdlinden.tunr"
    const val DEVELOPER_APPS = "https://lrvdlinden.app"
    const val STATS_URL = "https://vbhkewgyujzgbukkbtml.supabase.co"
    const val STATS_KEY = "sb_publishable_0Fp86h5uCovv00KReb3Pvg_lTH7TwU6"
    val version: String get() = BuildConfig.VERSION_NAME
    /** Eigen User-Agent (verplicht bij Radio Browser): "Tunr/1.0.0 (nl.lrvdlinden.tunr; WearOS)" */
    val userAgent: String get() = "$NAME/$version ($APP_ID; WearOS)"
}

object Http {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", WearBrand.userAgent).build())
            }
            .build()
    }
    val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true; explicitNulls = false }
}
