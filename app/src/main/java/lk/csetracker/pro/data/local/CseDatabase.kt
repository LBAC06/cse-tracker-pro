package lk.csetracker.pro.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import lk.csetracker.pro.domain.model.AppSettings

@Database(
    entities = [
        TradeEntity::class,
        WatchEntity::class,
        PriceAlertEntity::class,
        AlertLogEntity::class,
        TargetPriceEntity::class,
        BlockedStockEntity::class,
        GuardrailRuleEntity::class,
        QuoteCacheEntity::class,
        DailyHistoryEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class CseDatabase : RoomDatabase() {
    abstract fun tradeDao(): TradeDao
    abstract fun watchDao(): WatchDao
    abstract fun priceAlertDao(): PriceAlertDao
    abstract fun alertLogDao(): AlertLogDao
    abstract fun targetPriceDao(): TargetPriceDao
    abstract fun guardrailDao(): GuardrailDao
    abstract fun quoteCacheDao(): QuoteCacheDao
    abstract fun dailyHistoryDao(): DailyHistoryDao

    companion object {
        const val DB_NAME = "cse_tracker.db"

        fun create(context: Context): CseDatabase {
            lateinit var db: CseDatabase
            db = Room.databaseBuilder(context.applicationContext, CseDatabase::class.java, DB_NAME)
                .addCallback(object : Callback() {
                    override fun onCreate(sqliteDb: SupportSQLiteDatabase) {
                        super.onCreate(sqliteDb)
                        CoroutineScope(Dispatchers.IO).launch {
                            seedDefaults(db)
                        }
                    }
                })
                .build()
            return db
        }

        private suspend fun seedDefaults(db: CseDatabase) {
            val guardrailDao = db.guardrailDao()
            if (guardrailDao.getBlocked().isEmpty()) {
                guardrailDao.upsertAllBlocked(
                    AppSettings.DEFAULT_BLOCKED.map { BlockedStockEntity(it.symbol, it.reason) }
                )
            }
            if (guardrailDao.getRules().isEmpty()) {
                guardrailDao.insertAllRules(
                    AppSettings.DEFAULT_RULES.map { GuardrailRuleEntity(text = it) }
                )
            }
        }
    }
}
