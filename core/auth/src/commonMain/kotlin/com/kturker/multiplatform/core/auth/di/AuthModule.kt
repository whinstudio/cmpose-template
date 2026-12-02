package com.kturker.multiplatform.core.auth.di

import com.kturker.multiplatform.core.about.AppInfo
import com.kturker.multiplatform.core.auth.AccountDeletedSignOut
import com.kturker.multiplatform.core.auth.AccountDeletionInProgress
import com.kturker.multiplatform.core.auth.AuthService
import com.kturker.multiplatform.core.auth.BackendImageLoaderCustomizer
import com.kturker.multiplatform.core.auth.DeviceSignOut
import com.kturker.multiplatform.core.auth.FirebaseAuthService
import com.kturker.multiplatform.core.auth.FirebaseAvailability
import com.kturker.multiplatform.core.auth.SessionTokens
import com.kturker.multiplatform.core.auth.SocialSignIn
import com.kturker.multiplatform.core.auth.appImageLoader
import com.kturker.multiplatform.core.auth.authServiceFor
import com.kturker.multiplatform.core.auth.platformFirebaseAvailability
import com.kturker.multiplatform.core.auth.platformSocialSignIn
import com.kturker.multiplatform.core.domain.BuildEnvironment
import com.kturker.multiplatform.core.domain.LocalDataCleaner
import com.kturker.multiplatform.core.image.ImageCacheCleaner
import com.kturker.multiplatform.core.image.ImageLoaderCustomizer
import com.kturker.multiplatform.core.network.BACKEND_CLIENT
import com.kturker.multiplatform.core.network.BackendConfig
import com.kturker.multiplatform.core.network.LocalServerStatus
import com.kturker.multiplatform.core.network.TokenSource
import com.kturker.multiplatform.core.network.buildBackendClient
import com.kturker.multiplatform.core.network.forgetToken
import com.kturker.multiplatform.core.update.ForcedUpdateSignal
import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.auth.auth
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.Module
import org.koin.core.annotation.Named
import org.koin.core.annotation.Provided
import org.koin.core.annotation.Single

@Module
@ComponentScan("com.kturker.multiplatform.core.auth")
class AuthModule {

    // One instance is both the AuthService and core:network's TokenSource (the backend's bearer token).
    // Without a Firebase config it is the Unavailable service, and Firebase.auth is never called.
    // A sign-out (account deletion ends with one) runs every LocalDataCleaner the app's modules bind: core:room's
    // tables, the image cache below.
    @Single(binds = [TokenSource::class])
    fun provideAuthService(
        social: SocialSignIn,
        firebase: FirebaseAvailability,
        cleaners: List<LocalDataCleaner>
    ): AuthService = authServiceFor(firebase) {
        FirebaseAuthService(
            auth = Firebase.auth,
            social = social,
            deviceSignOut = DeviceSignOut(social, cleaners),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        )
    }

    // The app's ImageLoader (core:image's ImageLoaderSetup) keeps the signed-in user's pictures: a sign-out empties it
    @Single(binds = [LocalDataCleaner::class])
    fun provideImageCacheCleaner(): ImageCacheCleaner = ImageCacheCleaner.of(::appImageLoader)

    @Single
    fun provideSocialSignIn(): SocialSignIn = platformSocialSignIn()

    @Single
    fun provideFirebaseAvailability(): FirebaseAvailability = platformFirebaseAvailability()

    // The backend's HttpClient (the server module): the signed-in user's ID token and the app's version go to the
    // backend's host only. The app's other HttpClient (core:network, unnamed) stays without them. A 426 from the
    // backend raises the forced-update screen (core:update's AppUpdateEffect). The version comes from core:about's
    // AppInfo, through the graph: a test can stand in for it (Android reads it from the app's Context).
    // A 401 ACCOUNT_DELETED on any backend call signs the user out (AccountDeletedSignOut), with the sign-in screen's
    // "session ended" notice, except while the app deletes the account itself (AccountDeletionInProgress).
    @Single
    @Named(BACKEND_CLIENT)
    fun provideBackendClient(
        @Provided engine: HttpClientEngine,
        @Provided environment: BuildEnvironment,
        @Provided signal: ForcedUpdateSignal,
        @Provided appInfo: AppInfo,
        tokens: TokenSource,
        auth: AuthService,
        deletion: AccountDeletionInProgress,
        localServerStatus: LocalServerStatus
    ): HttpClient {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val accountDeleted = AccountDeletedSignOut(auth, deletion, scope)
        lateinit var client: HttpClient
        client = buildBackendClient(
            engine = engine,
            baseUrl = BackendConfig.baseUrl(environment),
            tokens = tokens,
            isDebug = environment.isDebug,
            clientVersion = appInfo.version.name,
            onUpgradeRequired = signal::raise,
            localServerStatus = localServerStatus,
            onAccountDeleted = { accountDeleted.signOut { client.forgetToken() } }
        )
        return client
    }

    // Whether the debug build's backend client reaches the local server; the shared LocalServerBanner shows it
    @Single
    fun provideLocalServerStatus(): LocalServerStatus = LocalServerStatus()

    // core:image's ImageLoader loads network images through the backend client (its bearer token, its host only)
    @Single
    fun provideBackendImageLoaderCustomizer(
        @Named(BACKEND_CLIENT) client: HttpClient
    ): ImageLoaderCustomizer = BackendImageLoaderCustomizer(backendClient = client)

    // Whoever signs the user out (account settings, a 401 in any feature) drops the backend client's cached token
    @Single
    fun provideSessionTokens(@Named(BACKEND_CLIENT) client: HttpClient): SessionTokens =
        SessionTokens { client.forgetToken() }
}
