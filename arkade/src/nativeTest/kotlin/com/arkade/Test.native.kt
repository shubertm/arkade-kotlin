package com.arkade

actual abstract class Test {
    actual val dbBuilder: RoomDatabase.Builder<Database> = initializeTestDatabaseBuilder()
}
