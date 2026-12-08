package ir.mindmetr.neuro

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import ir.mindmetr.neuro.model.Tokens
import ir.mindmetr.neuro.security.Session
import ir.mindmetr.neuro.security.TokenVault
import org.junit.Assert.*
import org.junit.Test

class SessionsTest {
    private val vault = mockk<TokenVault>(relaxUnitFun = true)
    private val sessions = Sessions(vault)
    private val original = Session("old", "refresh", "account", true)

    @Test fun rotatedSessionPreservesConsent() {
        every { vault.read() } returns original
        val updated = sessions.renew("old") { Tokens("new", "new-refresh", "account") }
        assertEquals(Session("new", "new-refresh", "account", true), updated)
        verify(exactly = 1) { vault.save(requireNotNull(updated)) }
    }

    @Test fun refreshCannotReplaceAccount() {
        every { vault.read() } returns original
        assertNull(sessions.renew("old") { Tokens("new", "new-refresh", "different") })
        verify(exactly = 0) { vault.save(any()) }
    }

    @Test fun staleAccessDoesNotRefreshAnotherSession() {
        every { vault.read() } returns original
        assertNull(sessions.renew("stale") { error("Unexpected refresh") })
    }
}
