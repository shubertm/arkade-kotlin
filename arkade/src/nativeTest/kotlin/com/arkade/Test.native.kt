package com.arkade

import androidx.room.RoomDatabase
import com.arkade.storage.db.Database
import com.arkade.storage.db.initializeTestDatabaseBuilder

actual abstract class Test {
    actual val dbBuilder: RoomDatabase.Builder<Database> = initializeTestDatabaseBuilder()
}
