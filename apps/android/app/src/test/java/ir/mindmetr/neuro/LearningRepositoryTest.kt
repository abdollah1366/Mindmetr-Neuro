package ir.mindmetr.neuro

import android.content.Context
import io.mockk.*
import ir.mindmetr.neuro.database.CachedContent
import ir.mindmetr.neuro.database.NeuroDao
import ir.mindmetr.neuro.database.NeuroDatabase
import ir.mindmetr.neuro.model.Content
import ir.mindmetr.neuro.model.ContentPage
import ir.mindmetr.neuro.network.NeuroApi
import java.io.IOException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LearningRepositoryTest {
    private val dao = mockk<NeuroDao>(relaxUnitFun = true) {
        every { catalog() } returns flowOf(emptyList())
    }
    private val database = mockk<NeuroDatabase> { every { neuro() } returns dao }
    private val api = mockk<NeuroApi>()
    private val repository = LearningRepository(api, mockk(), database, mockk<Context>())

    @Test fun successfulRefreshWritesAllPagesTogether() = runBlocking {
        coEvery { api.content(0) } returns ContentPage(listOf(item("first")), 1)
        coEvery { api.content(1) } returns ContentPage(listOf(item("second")), null)
        val cache = slot<List<CachedContent>>()
        repository.refreshCatalog()
        coVerify(exactly = 1) { dao.replaceContent(capture(cache)) }
        assertEquals(listOf("first", "second"), cache.captured.map(CachedContent::id))
    }

    @Test fun aFailedPageLeavesExistingCatalogIntact() = runBlocking {
        coEvery { api.content(0) } returns ContentPage(listOf(item("first")), 1)
        coEvery { api.content(1) } throws IOException("Connection lost")
        assertEquals(IOException::class, runCatching { repository.refreshCatalog() }.exceptionOrNull()!!::class)
        coVerify(exactly = 0) { dao.replaceContent(any()) }
    }

    private fun item(id: String) = Content(id, "lesson", null, id, id, "", 1, "published")
}
