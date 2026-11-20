package fi.remonttireitti.r1.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Lähetyksen välittömän uusinnan säännöt. */
class SendRetryPolicyTest {

    @Test
    fun `401 session error is retried immediately after token refresh`() {
        assertTrue(
            SendRetryPolicy.shouldRetryImmediately(
                SupabaseException("Kirjaudu uudelleen sisään", 401, SupabaseErrorKind.Session),
            ),
        )
    }

    @Test
    fun `401 rejected device key is retried immediately`() {
        assertTrue(
            SendRetryPolicy.shouldRetryImmediately(
                SupabaseException("Laitetunnus ei kelpaa", 401, SupabaseErrorKind.DeviceKey),
            ),
        )
    }

    @Test
    fun `timeout is not retried immediately`() {
        assertFalse(SendRetryPolicy.shouldRetryImmediately(IOException("timeout")))
    }

    @Test
    fun `5xx is not retried immediately`() {
        assertFalse(
            SendRetryPolicy.shouldRetryImmediately(
                SupabaseException("Mittausten lähetys epäonnistui (503)", 503),
            ),
        )
    }

    @Test
    fun `missing error is not retried immediately`() {
        assertFalse(SendRetryPolicy.shouldRetryImmediately(null))
    }
}
