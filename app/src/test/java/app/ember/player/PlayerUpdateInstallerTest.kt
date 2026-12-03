package app.ember.player

import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PlayerUpdateInstallerTest {
    @Test fun sessionResultsKeepConfirmationAndTerminalStatesDistinct() {
        val id = 17
        fun status(code: Int, session: Int = id) = Intent()
            .setData(Uri.fromParts("ember-update", id.toString(), null))
            .putExtra(PackageInstaller.EXTRA_SESSION_ID, session)
            .putExtra(PackageInstaller.EXTRA_STATUS, code)

        val confirmation = Intent("test.install.confirm")
        try {
            PlayerUpdateInstaller.onResult(status(PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT, confirmation))
            assertTrue(PlayerUpdateInstaller.busy)
            assertEquals(confirmation.action, (PlayerUpdateInstaller.state.value as PlayerUpdateInstaller.State.Confirm).intent.action)

            PlayerUpdateInstaller.onResult(status(PackageInstaller.STATUS_SUCCESS, session = 18))
            assertTrue(PlayerUpdateInstaller.busy)

            PlayerUpdateInstaller.onResult(status(PackageInstaller.STATUS_FAILURE_ABORTED))
            assertFalse(PlayerUpdateInstaller.busy)
            assertEquals(PlayerUpdateInstaller.State.Finished(id, success = false, cancelled = true), PlayerUpdateInstaller.state.value)

            PlayerUpdateInstaller.onResult(status(PackageInstaller.STATUS_SUCCESS))
            assertEquals(PlayerUpdateInstaller.State.Finished(id, success = true), PlayerUpdateInstaller.state.value)
        } finally {
            PlayerUpdateInstaller.clearResult()
        }
    }
}
