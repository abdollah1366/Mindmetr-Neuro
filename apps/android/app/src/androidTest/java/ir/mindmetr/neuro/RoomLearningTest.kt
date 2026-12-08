package ir.mindmetr.neuro

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import ir.mindmetr.neuro.database.LocalRecord
import ir.mindmetr.neuro.database.NeuroDatabase
import ir.mindmetr.neuro.database.PendingEvent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomLearningTest {
    @Test fun acknowledgedMutationDoesNotRemoveReplacementOrOtherAccount() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, NeuroDatabase::class.java).build()
        try {
            val dao = database.neuro()
            val old = PendingEvent("old", "a", "bookmark", "lesson", "true", 0)
            dao.queue(old)
            dao.queue(old.copy(id = "new", value = "false"))
            dao.queue(old.copy(id = "other", account = "b"))
            dao.applySync("a", listOf(LocalRecord("a", "bookmark", "lesson", "true", 1)), listOf("old"))
            assertEquals(listOf("new"), dao.pending("a").map { it.id })
            assertEquals(listOf("other"), dao.pending("b").map { it.id })
            assertEquals(1, dao.records("a").first().single().version)
            dao.clearAccount("a")
            assertTrue(dao.pending("a").isEmpty())
            assertEquals(1, dao.pending("b").size)
        } finally {
            database.close()
        }
    }
}
