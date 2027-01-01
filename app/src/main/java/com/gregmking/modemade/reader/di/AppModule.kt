package com.gregmking.modemade.reader.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.gregmking.modemade.reader.BuildConfig
import com.gregmking.modemade.reader.data.TextWork
import com.gregmking.modemade.reader.data.article.Extractor
import com.gregmking.modemade.reader.data.article.WebViewExtractor
import com.gregmking.modemade.reader.data.db.ReaderDao
import com.gregmking.modemade.reader.data.db.ReaderDatabase
import com.gregmking.modemade.reader.listening.Listening
import com.gregmking.modemade.reader.listening.ListeningControl
import com.gregmking.modemade.reader.listening.PhoneVoice
import com.gregmking.modemade.reader.listening.Voices
import com.gregmking.modemade.web.HttpsFirst
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.Cache
import okhttp3.OkHttpClient

/** A scope that lives as long as the app, for work that must outlive any screen. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

/** How Reader names itself to sites: the app and its version, nothing about who reads. */
private const val USER_AGENT = "ModemadeReader/${BuildConfig.VERSION_NAME} (Android; +https://github.com/gregmking/modemade-reader)"

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    fun clock(): Clock = Clock.systemUTC()

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): ReaderDatabase = Room.databaseBuilder(context, ReaderDatabase::class.java, ReaderDatabase.NAME).build()

    @Provides
    fun dao(database: ReaderDatabase): ReaderDao = database.dao()

    @Provides @Singleton
    fun settings(@ApplicationContext context: Context): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        // A damaged file starts over with the defaults instead of crashing every launch.
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { context.preferencesDataStoreFile("settings") }

    @Provides
    fun extractor(extractor: WebViewExtractor): Extractor = extractor

    @Provides
    fun texts(work: TextWork.Background): TextWork = work

    @Provides
    fun listening(control: ListeningControl): Listening = control

    @Provides
    fun voices(@ApplicationContext context: Context): Voices = Voices { PhoneVoice(context, it) }

    /** One client for feeds, pages and pictures. */
    @Provides @Singleton
    fun client(@ApplicationContext context: Context): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(HttpsFirst())
        .cache(Cache(context.cacheDir.resolve("http"), 50L * 1024 * 1024))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
        .build()

    @Provides @Singleton
    fun pictures(@ApplicationContext context: Context, client: OkHttpClient): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
        .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("pictures")).maxSizeBytes(200L * 1024 * 1024).build() }
        .crossfade(true)
        .build()
}
