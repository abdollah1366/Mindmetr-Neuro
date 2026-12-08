package ir.mindmetr.neuro

import android.content.Context
import android.util.Log
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ir.mindmetr.neuro.common.Connectivity
import ir.mindmetr.neuro.database.NeuroDatabase
import ir.mindmetr.neuro.datastore.Settings
import ir.mindmetr.neuro.model.Refresh
import ir.mindmetr.neuro.model.Tokens
import ir.mindmetr.neuro.network.neuroApi
import ir.mindmetr.neuro.security.Session
import ir.mindmetr.neuro.security.TokenVault
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.OkHttpClient

internal fun Tokens.session() = Session(access, refresh, accountId)

@Singleton
class Sessions @Inject constructor(val vault: TokenVault) {
    private val lock = Any()

    fun current() = vault.read()

    fun save(session: Session) = synchronized(lock) { vault.save(session) }
    fun clear() = synchronized(lock) { vault.clear() }

    fun consent(accountId: String, granted: Boolean) = synchronized(lock) {
        vault.read()?.takeIf { it.accountId == accountId }?.let { vault.save(it.copy(consent = granted)) }
    }

    fun renew(failed: String, request: (Session) -> Tokens?): Session? = synchronized(lock) {
        val active = vault.read() ?: return@synchronized null
        if (failed != active.access) return@synchronized null
        val renewed = request(active)?.session() ?: return@synchronized null
        if (renewed.accountId != active.accountId) return@synchronized null
        renewed.copy(consent = active.consent).also(vault::save)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object Services {
    @Provides @Singleton
    fun vault(@ApplicationContext context: Context) = TokenVault(context)

    @Provides @Singleton
    fun database(@ApplicationContext context: Context) =
        Room.databaseBuilder(context, NeuroDatabase::class.java, "mindmetr.db").build()

    @Provides @Singleton
    fun settings(@ApplicationContext context: Context) = Settings(context)

    @Provides @Singleton
    fun connectivity(@ApplicationContext context: Context) = Connectivity(context)

    @Provides @Singleton
    fun api(sessions: Sessions): ir.mindmetr.neuro.network.NeuroApi {
        val development = BuildConfig.FLAVOR == "development"
        val baseClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
        val refreshApi = neuroApi(BuildConfig.API_URL, baseClient, development)
        val client = baseClient.newBuilder()
            .addInterceptor { chain ->
                val request = chain.request()
                val isPublic = request.url.encodedPath.substringAfter("/api/v1/").let {
                    it.startsWith("auth/login") || it.startsWith("auth/register") || it.startsWith("content")
                }
                val session = if (isPublic) null else sessions.current()
                val signed = session?.let { request.newBuilder().header("Authorization", "Bearer ${it.access}").build() } ?: request
                val response = chain.proceed(signed)
                if (BuildConfig.DEBUG) Log.d("MindmetrHttp", "${request.method} ${response.code}")
                response
            }
            .authenticator { _, response ->
                val token = response.request.header("Authorization")?.removePrefix("Bearer ")
                if (token == null || response.priorResponse != null) {
                    null
                } else {
                    sessions.renew(token) { refreshApi.refresh(Refresh(it.refresh)).execute().body() }
                        ?.let { response.request.newBuilder().header("Authorization", "Bearer ${it.access}").build() }
                }
            }
            .build()
        return neuroApi(BuildConfig.API_URL, client, development)
    }
}
