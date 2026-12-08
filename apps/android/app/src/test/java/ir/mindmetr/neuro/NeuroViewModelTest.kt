package ir.mindmetr.neuro

import io.mockk.*
import ir.mindmetr.neuro.common.Connectivity
import ir.mindmetr.neuro.datastore.Settings
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import androidx.lifecycle.viewModelScope
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NeuroViewModelTest {
    @Test fun catalogErrorClearsAfterRetry() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = mockk<LearningRepository>(relaxUnitFun = true) {
            every { catalog } returns flowOf(emptyList())
            coEvery { activeAccount() } returns null
            coEvery { refreshCatalog() } throws IOException("Offline") andThen Unit
        }
        val settings = mockk<Settings> {
            every { language } returns flowOf("fa-IR")
            every { theme } returns flowOf("system")
        }
        val network = mockk<Connectivity> { every { online } returns flowOf(false) }
        val vm = NeuroViewModel(repository, settings, network)
        try {
            advanceUntilIdle()
            assertTrue(vm.loadFailed.value)
            assertFalse(vm.loading.value)
            vm.refresh()
            advanceUntilIdle()
            assertFalse(vm.loadFailed.value)
            assertFalse(vm.loading.value)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
