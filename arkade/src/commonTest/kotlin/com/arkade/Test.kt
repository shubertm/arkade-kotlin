package com.arkade

import androidx.room.RoomDatabase
import com.arkade.storage.db.Database

/**
 * Base class for all platform specific tests.
 * All platforms should define an actual implementation of this class.
 * Any test with a platform specific behavior should extend this class.
 */
expect abstract class Test() {
    val dbBuilder: RoomDatabase.Builder<Database>
}
