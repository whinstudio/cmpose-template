@file:OptIn(KoinInternalApi::class)

package com.kturker.multiplatform.di

import com.kturker.multiplatform.core.about.AppInfo
import com.kturker.multiplatform.core.about.AppVersion
import com.kturker.multiplatform.PendingDeepLink
import com.kturker.multiplatform.core.about.LegalLink
import com.kturker.multiplatform.core.auth.AuthService
import com.kturker.multiplatform.core.auth.FirebaseAvailability
import com.kturker.multiplatform.core.auth.SocialSignIn
import com.kturker.multiplatform.core.auth.SocialToken
import com.kturker.multiplatform.core.domain.BuildEnvironment
import com.kturker.multiplatform.core.domain.LocalDataCleaner
import com.kturker.multiplatform.core.image.ImageCacheCleaner
import com.kturker.multiplatform.core.navigation.DeepLinkGate
import com.kturker.multiplatform.core.navigation.DeepLinkHandler
import com.kturker.multiplatform.core.network.BACKEND_CLIENT
import com.kturker.multiplatform.core.network.LocalServerStatus
import com.kturker.multiplatform.core.network.TokenSource
import com.kturker.multiplatform.feature.account.presentation.data.AccountDeletionResume
import io.ktor.client.HttpClient
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.Kind
import org.koin.core.module.flatten
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * KoinGraphTest does not read qualifiers or provider parameters, so the backend's bindings are checked here:
 * the named HttpClient that core:image and the backend features inject, and the auth service that gives it
 * its token.
 */
class BackendBindingsTest {

    private val definitions = flatten(appModules()).flatMap { it.mappings.values }.map { it.beanDefinition }.distinct()

    @Test
    fun theBackendClientIsBoundUnderItsName() {
        val clients = definitions.filter { it.primaryType == HttpClient::class }

        assertEquals(1, clients.count { it.qualifier == named(BACKEND_CLIENT) })
        // The app's other client, without a token, stays unnamed
        assertEquals(1, clients.count { it.qualifier == null })
    }

    @Test
    fun theAuthServiceIsTheTokenSource() {
        val auth = definitions.single { it.primaryType == AuthService::class }

        assertTrue(TokenSource::class in auth.secondaryTypes)
    }

    // The backend client sets it and the banner reads it: both must see the same instance
    @Test
    fun theLocalServerStatusIsASingle() {
        val statuses = definitions.filter { it.primaryType == LocalServerStatus::class }

        assertEquals(1, statuses.size)
        assertEquals(Kind.Singleton, statuses.single().kind)
    }

    // The deep link handler keeps links in the gate the session gate opens: one instance for both
    @Test
    fun thePendingDeepLinkIsTheHandlersGate() {
        val gates = definitions.filter { it.primaryType == PendingDeepLink::class }

        assertEquals(1, gates.size)
        assertEquals(Kind.Singleton, gates.single().kind)
        assertTrue(DeepLinkGate::class in gates.single().secondaryTypes)

        val koin = koinApplication { modules(appModules()) }.koin
        assertSame(koin.get<PendingDeepLink>(), koin.get<DeepLinkGate>())
        assertNotNull(koin.get<DeepLinkHandler>())
    }

    // The session gate injects it in a composable, outside the classes KoinGraphTest reads
    @Test
    fun theAccountDeletionResumeIsDeclared() {
        val resumes = definitions.filter { it.primaryType == AccountDeletionResume::class }

        assertEquals(1, resumes.size)
        assertEquals(Kind.Singleton, resumes.single().kind)
    }

    // The auth service takes every LocalDataCleaner (getAll): each needs its own type, or one would replace the other.
    // The image cache always has one; the database's comes with core/room.
    @Test
    fun everyLocalDataCleanerHasItsOwnType() {
        val cleaners = definitions.filter { LocalDataCleaner::class in it.secondaryTypes }.map { it.primaryType }

        assertTrue(ImageCacheCleaner::class in cleaners)
        assertEquals(cleaners.size, cleaners.toSet().size)
    }

    // Resolved, not only declared: its engine, the build type, the app's version, the token source and the auth
    // service (which ends the session on ACCOUNT_DELETED) all come from the graph. The token source, the app info,
    // Firebase's availability and the social sign-in are stand-ins here: the real ones ask Android for a Context,
    // which a host test has not; without Firebase the auth service is the Unavailable one.
    @Test
    fun theBackendClientResolvesFromTheAppModules() {
        val tokens = object : TokenSource {
            override suspend fun token(forceRefresh: Boolean): String? = null
        }
        val appInfo = object : AppInfo {
            override val version = AppVersion(name = "1.0.0", code = "1")
            override val legalLinks = emptyList<LegalLink>()
        }
        val notConfigured = object : FirebaseAvailability {
            override val isConfigured = false
        }
        val noSocialSignIn = object : SocialSignIn {
            override suspend fun google() = SocialToken.Cancelled

            override suspend fun apple() = SocialToken.Cancelled

            override suspend fun appleForCurrentUser() = SocialToken.Cancelled

            override suspend fun revokeApple(token: String) = false

            override suspend fun signOut() = Unit
        }
        val koin = koinApplication {
            allowOverride(true)
            modules(appModules())
            modules(
                module {
                    single { BuildEnvironment(isDebug = false) }
                    single<TokenSource> { tokens }
                    single<AppInfo> { appInfo }
                    single<FirebaseAvailability> { notConfigured }
                    single<SocialSignIn> { noSocialSignIn }
                }
            )
        }.koin

        val client = koin.getOrNull<HttpClient>(named(BACKEND_CLIENT))

        assertNotNull(client)
        client.close()
    }
}
