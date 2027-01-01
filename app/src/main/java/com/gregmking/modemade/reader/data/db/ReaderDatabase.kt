package com.gregmking.modemade.reader.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [Site::class, Article::class, ArticleText::class, ArticleWords::class, FeedText::class], version = 1)
abstract class ReaderDatabase : RoomDatabase() {
    abstract fun dao(): ReaderDao

    companion object { const val NAME = "reader.db" }
}
