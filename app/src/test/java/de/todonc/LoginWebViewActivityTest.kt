package de.todonc

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import de.todonc.data.security.AccountCredentials
import de.todonc.data.security.InMemoryCredentialStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class LoginWebViewActivityTest {
    private lateinit var application: ToDoNCApp
    private lateinit var originalContainer: AppContainer
    private lateinit var testContainer: AppContainer
    private lateinit var activityController: ActivityController<LoginWebViewActivity>

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
        application = ApplicationProvider.getApplicationContext()
        originalContainer = application.container
        testContainer = AppContainer(
            context,
            "login-webview-${System.nanoTime()}.db",
            InMemoryCredentialStore(),
        )
        setApplicationContainer(testContainer)
        testContainer.sessionManager.createOrActivateLocalProfile()
        assertTrue(testContainer.sessionManager.credentials.value?.isLocal == true)
    }

    @After
    fun tearDown() {
        setApplicationContainer(originalContainer)
        testContainer.close()
    }

    @Test
    fun existingLocalProfileDoesNotImmediatelyFinishLoginWebViewActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, LoginWebViewActivity::class.java)
            .putExtra(LoginWebViewActivity.EXTRA_LOGIN_URL, "about:blank")
        activityController = Robolectric.buildActivity(LoginWebViewActivity::class.java, intent)
            .create()
            .start()
            .resume()
        shadowOf(Looper.getMainLooper()).idle()

        val activity = activityController.get()
        assertFalse(activity.isFinishing)
        assertEquals(Lifecycle.State.RESUMED, activity.lifecycle.currentState)
        val content = activity.findViewById<View>(android.R.id.content)
        assertTrue("Login WebView should remain visible", content.containsWebView())
        assertEquals(1, testContainer.sessionManager.accounts.value.size)

        testContainer.sessionManager.saveCredentials(
            AccountCredentials("https://cloud.example.test", "new-user", "new-app-password"),
        )
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("A newly authenticated Nextcloud account should close the WebView", activity.isFinishing)
        assertEquals(2, testContainer.sessionManager.accounts.value.size)
        assertTrue(testContainer.sessionManager.accounts.value.any { it.credentials.isLocal })
    }

    private fun setApplicationContainer(container: AppContainer) {
        ToDoNCApp::class.java.getDeclaredField("container").apply {
            isAccessible = true
            set(application, container)
        }
    }

    private fun View.containsWebView(): Boolean =
        this is WebView || (this is ViewGroup && (0 until childCount).any { getChildAt(it).containsWebView() })
}
