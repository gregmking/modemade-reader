package com.gregmking.modemade.reader

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.gregmking.modemade.reader.data.CheckWorker
import com.gregmking.modemade.reader.di.ApplicationScope
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class ReaderApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {
    @Inject lateinit var pictures: Provider<ImageLoader>
    @Inject lateinit var workers: HiltWorkerFactory
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // Nothing on screen waits for it.
        scope.launch { CheckWorker.schedule(this@ReaderApplication) }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = pictures.get()

    override val workManagerConfiguration: Configuration get() = Configuration.Builder().setWorkerFactory(workers).build()
}
