package ma.juris.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * بيانات المستخدم (user.db): المفضلة والمراجعة والملاحظات.
 * ترتبط المواد بالمفتاح (lawId + numberKey) لا بمعرّف الصف، لذلك تبقى سليمة بعد تحديث القاعدة القانونية.
 */

@Entity(tableName = "favorites", primaryKeys = ["lawId", "numberKey"])
data class FavoriteEntity(
    val lawId: String,
    val numberKey: String,
    val addedAt: Long,
)

object ReviewStatus {
    const val NEW = "NEW"
    const val REVIEWED = "REVIEWED"
    const val NEEDS_MORE = "NEEDS_MORE"
}

@Entity(tableName = "review_items", primaryKeys = ["lawId", "numberKey"])
data class ReviewItemEntity(
    val lawId: String,
    val numberKey: String,
    val note: String = "",
    val status: String = ReviewStatus.NEW,
    val addedAt: Long = 0L,
    val reviewedAt: Long = 0L,
    val reviewCount: Int = 0,
)

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites ORDER BY lawId, numberKey")
    suspend fun all(): List<FavoriteEntity>

    @Query("SELECT COUNT(*) FROM favorites WHERE lawId = :lawId AND numberKey = :key")
    fun observeCount(lawId: String, key: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM favorites WHERE lawId = :lawId AND numberKey = :key")
    suspend fun count(lawId: String, key: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(f: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE lawId = :lawId AND numberKey = :key")
    suspend fun delete(lawId: String, key: String)
}

@Database(
    entities = [FavoriteEntity::class, ReviewItemEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class UserDatabase : RoomDatabase() {
    abstract fun favorites(): FavoriteDao
}

/**
 * 1 → 2: حذف ميزة الاختبارات نهائياً من قاعدة المستخدم دون المساس بالمفضلة والمراجعة:
 * يُحذف جدول quiz_results، وتُزال من review_items أعمدة موعد الاختبار، وتُحذف أسئلة الاختبارات
 * المحفوظة في المفضلة (مفاتيحها تبدأ بـ «#q:»).
 */
val USER_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS quiz_results")
        db.execSQL(
            "CREATE TABLE review_items_new (" +
                "lawId TEXT NOT NULL, numberKey TEXT NOT NULL, note TEXT NOT NULL, status TEXT NOT NULL, " +
                "addedAt INTEGER NOT NULL, reviewedAt INTEGER NOT NULL, reviewCount INTEGER NOT NULL, " +
                "PRIMARY KEY(lawId, numberKey))"
        )
        db.execSQL(
            "INSERT INTO review_items_new (lawId, numberKey, note, status, addedAt, reviewedAt, reviewCount) " +
                "SELECT lawId, numberKey, note, status, addedAt, reviewedAt, reviewCount FROM review_items"
        )
        db.execSQL("DROP TABLE review_items")
        db.execSQL("ALTER TABLE review_items_new RENAME TO review_items")
        db.execSQL("DELETE FROM favorites WHERE numberKey LIKE '#q:%'")
    }
}
