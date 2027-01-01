package com.gregmking.modemade.reader

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.gregmking.modemade.reader.data.CheckWorker
import com.gregmking.modemade.reader.data.ReaderRepository
import com.gregmking.modemade.reader.data.TextWork
import com.gregmking.modemade.reader.data.backup.LibrarySnapshot
import com.gregmking.modemade.reader.di.ApplicationScope
import com.gregmking.modemade.reader.listening.ListeningControl
import com.gregmking.modemade.reader.settings.ReaderSettings
import com.gregmking.modemade.reader.widgets.WidgetKeeper
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltAndroidApp
class ReaderApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    @Inject lateinit var pictures: Provider<ImageLoader>
    @Inject lateinit var workers: HiltWorkerFactory
    @Inject lateinit var library: Provider<LibrarySnapshot>
    @Inject lateinit var settings: Provider<ReaderSettings>
    @Inject lateinit var repository: Provider<ReaderRepository>
    @Inject lateinit var texts: Provider<TextWork>
    @Inject lateinit var widgets: Provider<WidgetKeeper>
    @Inject lateinit var control: Provider<ListeningControl>
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // Nothing on screen waits for it.
        scope.launch {
            val isBack = library.get().begin()
            CheckWorker.schedule(this@ReaderApplication, settings.get().choices.first().checkHours)
            launch { widgets.get().keep() }
            if (isBack) { repository.get().check(); texts.get().start() }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = pictures.get()

    override val workManagerConfiguration: Configuration get() = Configuration.Builder().setWorkerFactory(workers).build()
}
