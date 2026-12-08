package ir.mindmetr.neuro

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ir.mindmetr.neuro.database.CachedContent
import ir.mindmetr.neuro.database.LocalRecord
import ir.mindmetr.neuro.database.NeuroDatabase
import ir.mindmetr.neuro.database.PendingEvent
import ir.mindmetr.neuro.model.Credentials
import ir.mindmetr.neuro.model.LearningEvent
import ir.mindmetr.neuro.model.Preferences
import ir.mindmetr.neuro.model.Registration
import ir.mindmetr.neuro.model.SyncRequest
import ir.mindmetr.neuro.network.NeuroApi
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException

class ConsentRequiredException : IllegalStateException()

data class LearningState(
    val values: Map<Pair<String, String>, String> = emptyMap(),
    val pending: Int = 0,
)

@Singleton
class LearningRepository @Inject constructor(
    private val api: NeuroApi,
    private val sessions: Sessions,
    database: NeuroDatabase,
    @param:ApplicationContext private val context: Context,
) {
    private val dao = database.neuro()
    private val syncLock = Mutex()
    private val catalogLock = Mutex()
    val catalog = dao.catalog()

    fun learning(account: String) = combine(dao.records(account), dao.pendingFlow(account)) { records, pending ->
        val values = records.associate { (it.kind to it.item) to it.value }.toMutableMap()
        pending.forEach { values[it.kind to it.item] = it.value }
        LearningState(values, pending.size)
    }

    suspend fun refreshCatalog() = catalogLock.withLock {
        val entries = mutableListOf<CachedContent>()
        var next: Int? = 0
        while (next != null) {
            val page = api.content(next)
            entries += page.items.map {
                CachedContent(it.id, it.kind, it.parentId, it.title, it.titleEn, it.body, it.version, false, it.bodyEn, it.audiences.joinToString(","))
            }
            val offset = page.nextOffset
            check(offset == null || offset > next)
            next = offset
        }
        dao.replaceContent(entries.distinctBy { it.id })
    }

    suspend fun logIn(username: String, password: String, audience: String?, consent: Boolean): String =
        syncLock.withLock {
            val tokens = if (audience == null) api.login(Credentials(username, password))
            else api.register(Registration(username, password, audience, if (consent) "2026-01" else ""))
            withContext(Dispatchers.IO) { sessions.save(tokens.session()) }
            enqueue()
            tokens.accountId
        }

    suspend fun activeAccount(): String? = withContext(Dispatchers.IO) { sessions.current()?.accountId }

    suspend fun signOut(delete: Boolean) = syncLock.withLock {
        val account = activeAccount() ?: return
        if (delete) api.deleteAccount() else {
            try { api.logout() }
            catch (error: HttpException) { if (error.code() != 401) throw error }
        }
        withContext(Dispatchers.IO) { sessions.clear() }
        dao.clearAccount(account)
    }

    suspend fun profile() = api.profile().also { profile ->
        withContext(Dispatchers.IO) { sessions.consent(profile.id, profile.consent != null) }
        if (profile.consent == null) dao.clearAccount(profile.id)
    }
    suspend fun preferences(audience: String, consent: Boolean) = syncLock.withLock {
        val updated = api.preferences(Preferences(audience, if (consent) "2026-01" else null))
        withContext(Dispatchers.IO) { sessions.consent(updated.id, consent) }
        if (!consent) dao.clearAccount(updated.id)
        updated
    }
    suspend fun linkCode() = api.linkToken()
    suspend fun unlink() = api.unlinkTelegram()

    suspend fun download(item: String, saved: Boolean) = dao.download(item, saved)

    suspend fun queue(kind: String, item: String, value: String) = syncLock.withLock {
        val session = withContext(Dispatchers.IO) { sessions.current() } ?: error("Account required")
        if (!session.consent) throw ConsentRequiredException()
        val account = session.accountId
        val version = dao.version(account, kind, item) ?: 0
        dao.queue(PendingEvent(UUID.randomUUID().toString(), account, kind, item, value, version))
        enqueue()
    }

    suspend fun synchronize() = syncLock.withLock {
        val account = activeAccount() ?: return
        do {
            val pending = dao.pending(account)
            val result = api.sync(SyncRequest(pending.map {
                LearningEvent(it.id, it.kind, it.item, it.value, it.baseVersion)
            }))
            dao.applySync(account, result.records.map {
                LocalRecord(account, it.kind, it.item, it.value, it.version)
            }, result.accepted + result.conflicts)
            check(pending.size < 100 || result.accepted.isNotEmpty() || result.conflicts.isNotEmpty())
        } while (pending.size == 100)
    }

    private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun enqueue() {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "learning-sync", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<LearningWorker>().setConstraints(constraints).build(),
        )
    }

    fun schedule() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "learning-periodic", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<LearningWorker>(6, TimeUnit.HOURS).setConstraints(constraints).build(),
        )
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface LearningEntryPoint {
    fun learningRepository(): LearningRepository
}

class LearningWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = EntryPointAccessors.fromApplication(applicationContext, LearningEntryPoint::class.java)
            .learningRepository()
        return try {
            repository.synchronize()
            Result.success()
        } catch (_: IOException) {
            Result.retry()
        } catch (error: HttpException) {
            if (error.code() == 429 || error.code() >= 500) Result.retry() else Result.success()
        }
    }
}
