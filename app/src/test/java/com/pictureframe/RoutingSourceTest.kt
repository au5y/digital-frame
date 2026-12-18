package com.pictureframe

import androidx.test.core.app.ApplicationProvider
import com.pictureframe.data.RoutingSource
import com.pictureframe.data.auth.Accounts
import com.pictureframe.data.auth.DropboxAuth
import com.pictureframe.data.auth.OneDriveAuth
import com.pictureframe.data.auth.Provider
import com.pictureframe.data.auth.TokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoutingSourceTest {
    @Test fun callsGoToTheChosenProvider() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val accounts = Accounts(
            app, CoroutineScope(Dispatchers.Unconfined),
            DropboxAuth(TokenStore(app)), OneDriveAuth(app, TokenStore(app, "t_od", "t_od")),
        )
        val dropbox = FakeSource()
        val oneDrive = object : com.pictureframe.data.dropbox.MediaSource by FakeSource() {
            override val serviceName = "OneDrive"
            override suspend fun accountName() = "od user"
        }
        val source = RoutingSource(accounts, dropbox, oneDrive)

        accounts.select(Provider.DROPBOX)
        assertEquals("Dropbox", source.serviceName)
        source.listFolder("")
        assertTrue(dropbox.calls.isNotEmpty())

        accounts.select(Provider.ONEDRIVE)
        assertEquals("OneDrive", source.serviceName)
        assertEquals("od user", source.accountName())
        // The choice survives a restart.
        val again = Accounts(app, CoroutineScope(Dispatchers.Unconfined), accounts.dropbox, accounts.oneDrive)
        assertEquals(Provider.ONEDRIVE, again.provider.value)

        accounts.oneDrive.markSignedInForTest()
        assertTrue(accounts.signedIn.value)
    }
}
