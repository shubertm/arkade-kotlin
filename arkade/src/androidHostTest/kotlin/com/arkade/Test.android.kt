package com.arkade

import androidx.room.RoomDatabase
import com.arkade.storage.db.Database
import com.arkade.storage.db.initializeTestDatabaseBuilder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
actual abstract class Test {
    actual val dbBuilder: RoomDatabase.Builder<Database> = initializeTestDatabaseBuilder()
}
