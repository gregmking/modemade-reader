package com.gregmking.modemade.reader

import com.gregmking.modemade.reader.data.db.ReaderDao
import com.gregmking.modemade.reader.listening.Listening
import com.gregmking.modemade.reader.listening.ListeningControl
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Parts of the running app, for the tests on a real Android. Not in releases. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface PartsForTests {
    fun dao(): ReaderDao
    fun listening(): Listening
    fun control(): ListeningControl
}
