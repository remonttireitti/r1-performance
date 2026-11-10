package fi.remonttireitti.r1.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Istunnon uudistamisen testit.
 *
 * Käyttäjän ongelma oli, että kirjautuminen ei kestänyt: istunto vanhentui
 * tunnin kuluttua ja laitteen rekisteröinti jäi kokonaan tekemättä, jos
 * käyttäjällä ei ollut yritystä.
 */
class SessionManagerTest {

    /** Tallennus, jota voi käyttää testissä. */
    private class FakeStore : SessionStore {
        var accessToken: String? = null
        var refreshToken: String? = null
        var registeredUser: String? = null
        var deviceKey: String? = null
        var deviceId: String? = null

        /** Kuinka monta kerta tunnukset tallennettiin. */
        var saveCount = 0

        override suspend fun accessToken(): String? = accessToken

        override suspend fun refreshToken(): String? = refreshToken

        override suspend fun saveSessionTokens(accessToken: String, refreshToken: String) {
            this.accessToken = accessToken
            this.refreshToken = refreshToken
            saveCount++
        }

        override suspend fun registeredUser(): String? = registeredUser

        override suspend fun saveDeviceRegistration(
            registration: DeviceRegistration,
            user: String?,
        ) {
            deviceKey = registration.deviceKey
            deviceId = registration.deviceId
            registeredUser = user
        }
    }

    /** Uudistuksen tulos: onnistui, hylättiin vai ei tavoitettavissa. */
    private fun refreshedTokens(access: String, refresh: String) = SupabaseAuthResponse(
        accessToken = access,
        refreshToken = refresh,
        expiresIn = 3600,
    )

    private fun registration(key: String = "avain-123") = DeviceRegistration(
        deviceId = "device-1",
        hardwareId = "hw-1",
        deviceKey = key,
    )

    @Test
    fun `successful refresh returns new tokens`() = runTest {
        val store = FakeStore().apply { refreshToken = "vanha-refresh" }
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.success("uusi-access", "uusi-refresh") },
            registerDevice = { _, _ -> Result.success(registration()) },
        )

        val state = manager.refresh()

        assertTrue(state is SessionState.Active)
        state as SessionState.Active
        assertEquals("uusi-access", state.accessToken)
        assertTrue(state.refreshed)
        // Uudet tunnukset tallennettiin.
        assertEquals("uusi-access", store.accessToken)
        assertEquals("uusi-refresh", store.refreshToken)
    }

    @Test
    fun `failed refresh returns rejection and keeps no new tokens`() = runTest {
        val store = FakeStore().apply {
            refreshToken = "vanha-refresh"
            accessToken = "vanha-access"
        }
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.rejected() },
            registerDevice = { _, _ -> Result.success(registration()) },
        )

        val state = manager.refresh()

        assertTrue(state is SessionState.Rejected)
        assertEquals(SessionManager.REJECTED_MESSAGE, (state as SessionState.Rejected).message)
        // Tunnuksia ei päivitetty.
        assertEquals("vanha-access", store.accessToken)
        assertEquals("vanha-refresh", store.refreshToken)
    }

    @Test
    fun `network failure does not log the user out`() = runTest {
        val store = FakeStore().apply {
            refreshToken = "vanha-refresh"
            accessToken = "vanha-access"
        }
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.unreachable() },
            registerDevice = { _, _ -> Result.success(registration()) },
        )

        val state = manager.refresh()

        // Pilvipalvelu ei ole tavoitettavissa: kirjautuminen säilyy, jotta
        // mittaus ja COP-laskenta toimivat myös ilman pilveä.
        assertTrue(state is SessionState.Unreachable)
        assertEquals("vanha-access", store.accessToken)
    }

    @Test
    fun `expired refresh token leads to the login view`() = runTest {
        val store = FakeStore().apply { refreshToken = "vanhentunut-refresh" }
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.rejected() },
            registerDevice = { _, _ -> Result.success(registration()) },
        )

        val state = manager.restore()

        // Käyttäjä näkee kirjautumisnäkymän selkeällä viestillä.
        assertTrue(state is SessionState.Rejected)
        assertEquals(SessionManager.REJECTED_MESSAGE, (state as SessionState.Rejected).message)
    }

    @Test
    fun `restore without stored tokens is anonymous`() = runTest {
        val store = FakeStore()
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.success("a", "r") },
            registerDevice = { _, _ -> Result.success(registration()) },
        )

        assertTrue(manager.restore() is SessionState.Anonymous)
    }

    @Test
    fun `restore refreshes the stored session so no login is needed`() = runTest {
        val store = FakeStore().apply { refreshToken = "refreshtoken" }
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.success("access", "uusirefresh") },
            registerDevice = { _, _ -> Result.success(registration()) },
        )

        val state = manager.restore()

        assertTrue(state is SessionState.Active)
        assertEquals("uusirefresh", store.refreshToken)
    }

    @Test
    fun `device is registered once per login`() = runTest {
        val store = FakeStore()
        var registrations = 0
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.success("access", "refresh") },
            registerDevice = { _, _ ->
                registrations++
                Result.success(registration("avain-$registrations"))
            },
        )

        // Ensimmäinen kirjautuminen rekisteröi laitteen.
        manager.ensureDeviceRegistered("access", null, "kayttaja@x.fi", force = true)
        assertEquals(1, registrations)
        assertEquals("avain-1", store.deviceKey)
        assertEquals("kayttaja@x.fi", store.registeredUser)

        // Sama käyttäjä kirjautuu uudelleen: avainta ei kierretä uudelleen.
        val second = manager.ensureDeviceRegistered("access", null, "kayttaja@x.fi")
        assertTrue(second.isFailure)
        assertEquals(1, registrations)
        assertEquals("avain-1", store.deviceKey)
    }

    @Test
    fun `device is registered without a company`() = runTest {
        val store = FakeStore()
        var receivedCompany: String? = "asetettu"
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.success("access", "refresh") },
            registerDevice = { _, companyId ->
                receivedCompany = companyId
                Result.success(registration())
            },
        )

        // Käyttäjällä ei ole yritystä: laite rekisteröidään silti.
        val result = manager.ensureDeviceRegistered("access", null, "kayttaja@x.fi", force = true)

        assertTrue(result.isSuccess)
        assertNull(receivedCompany)
        assertEquals("avain-123", store.deviceKey)
    }

    @Test
    fun `switching user registers the device for the new user`() = runTest {
        val store = FakeStore().apply { registeredUser = "vanha@x.fi" }
        var registrations = 0
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.success("access", "refresh") },
            registerDevice = { _, _ ->
                registrations++
                Result.success(registration("avain-$registrations"))
            },
        )

        manager.ensureDeviceRegistered("access", null, "uusi@x.fi", force = true)

        assertEquals(1, registrations)
        assertEquals("uusi@x.fi", store.registeredUser)
    }

    @Test
    fun `refresh access token returns null when the session is rejected`() = runTest {
        val store = FakeStore().apply { refreshToken = "refreshtoken" }
        val manager = SessionManager(
            store = store,
            refreshSession = { RefreshResult.rejected() },
            registerDevice = { _, _ -> Result.success(registration()) },
        )

        assertNull(manager.refreshAccessToken())
    }
}

/**
 * Uudistuksen tuloksen apurit.
 *
 * Testit eivät käytä oikeaa verkkoa, joten tulokset rakennetaan suoraan.
 */
private object RefreshResult {

    /** Onnistunut uudistus. */
    fun success(access: String, refresh: String): Result<SupabaseAuthResponse> =
        Result.success(
            SupabaseAuthResponse(
                accessToken = access,
                refreshToken = refresh,
                expiresIn = 3600,
            ),
        )

    /** Tunnukset hyljättiin (401). */
    fun rejected(): Result<SupabaseAuthResponse> =
        Result.failure(SupabaseException("Istunto vanhentui", 401))

    /** Pilvipalvelu ei ole tavoitettavissa. */
    fun unreachable(): Result<SupabaseAuthResponse> =
        Result.failure(java.io.IOException("Ei yhteyttä"))
}
