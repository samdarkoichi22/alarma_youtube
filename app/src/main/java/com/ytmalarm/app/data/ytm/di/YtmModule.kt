package com.ytmalarm.app.data.ytm.di

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.StreamExtractor
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.ytmalarm.app.data.ytm.MusicSourceRepository
import com.ytmalarm.app.data.ytm.YtmMusicSourceRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class YtmModule {

    @Binds
    @Singleton
    abstract fun bindMusicSourceRepository(impl: YtmMusicSourceRepository): MusicSourceRepository

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000L
        private const val SOCKET_TIMEOUT_MS = 15_000L
        private const val REQUEST_TIMEOUT_MS = 30_000L

        /**
         * Cliente Ktor/OkHttp propio de YTM.
         * - `ContentNegotiation` con `ignoreUnknownKeys = true` es requerido por `InnerTube` para
         *   peticiones autenticadas (`authenticatedPostClient` hereda la config del caller).
         * - `HttpTimeout` es requerido por `InnerTube`, `YtConfigParserImpl` y `YouTubeCipherService`.
         * - Redirecciones desactivadas para evitar filtrar cookies entre hosts.
         */
        @Provides
        @Singleton
        fun provideYtmHttpClient(): HttpClient = HttpClient(OkHttp) {
            engine {
                config {
                    connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    readTimeout(SOCKET_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    writeTimeout(SOCKET_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    followRedirects(false)
                    followSslRedirects(false)
                }
            }
            install(HttpTimeout) {
                requestTimeoutMillis = REQUEST_TIMEOUT_MS
                connectTimeoutMillis = CONNECT_TIMEOUT_MS
                socketTimeoutMillis = SOCKET_TIMEOUT_MS
            }
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            followRedirects = false
        }

        /** Sin `InnerTubeLogger` (por defecto `NONE`): el cliente nunca debe loguear cookies ni URLs. */
        @Provides
        @Singleton
        fun provideInnerTube(httpClient: HttpClient): InnerTube = InnerTube(httpClient = httpClient)

        @Provides
        @Singleton
        fun provideStreamExtractor(innerTube: InnerTube): StreamExtractor {
            val httpClient = innerTube.httpClient
            val configStore = RemotePlayerConfigStore(
                httpClient = httpClient,
                repository = PlayerConfigRepository.disabled(),
            )
            val cipherService = YouTubeCipherService(httpClient, configStore)
            return InnerTubeExtractor(
                configParser = YtConfigParserImpl(
                    httpClient = httpClient,
                    innerTube = innerTube,
                    remotePlayerConfigStore = configStore,
                    cipherService = cipherService,
                ),
                cipherService = cipherService,
                innerTube = innerTube,
            )
        }
    }
}
