package com.kturker.multiplatform.core.room

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import com.kturker.multiplatform.core.domain.LocalDataCleaner
import com.kturker.multiplatform.core.room.favorites.FavoriteUserDao
import com.kturker.multiplatform.core.room.favorites.FavoriteUserEntity
import org.koin.core.annotation.Single

// The app's Room database. To add a table: an @Entity and a @Dao in their own package, the entity in
// `entities`, an abstract function for the DAO and a @Single provider below. Changing a table needs a
// new `version` and a migration; core/room/schemas/ keeps every version's schema (commit it). A table that holds
// the signed-in user's data is emptied in provideRoomDataCleaner too.
@Database(
    entities = [FavoriteUserEntity::class],
    version = 1,
    exportSchema = true
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoriteUserDao(): FavoriteUserDao
}

// Room generates the actual object for each platform (KSP)
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

@Single
fun provideFavoriteUserDao(database: AppDatabase): FavoriteUserDao = database.favoriteUserDao()

// The user's tables; where the app has a sign-in, signing out or deleting the account empties them (LocalDataCleaner).
// Lazy: the database opens when they are emptied, not when the sign-in starts.
@Single(binds = [LocalDataCleaner::class])
fun provideRoomDataCleaner(database: Lazy<AppDatabase>): RoomDataCleaner = RoomDataCleaner {
    database.value.favoriteUserDao().deleteAll()
}
