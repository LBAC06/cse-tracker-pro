package lk.csetracker.pro.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TradeDao {
    @Query("SELECT * FROM trades ORDER BY dateTimeSlt DESC, id DESC")
    fun observeAll(): Flow<List<TradeEntity>>

    @Query("SELECT * FROM trades ORDER BY dateTimeSlt ASC, id ASC")
    suspend fun getAllAsc(): List<TradeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TradeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<TradeEntity>)

    @Query("DELETE FROM trades WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM trades WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM trades")
    suspend fun clearAll()
}

@Dao
interface WatchDao {
    @Query("SELECT * FROM watch_items ORDER BY id DESC")
    fun observeAll(): Flow<List<WatchEntity>>

    @Query("SELECT * FROM watch_items ORDER BY id DESC")
    suspend fun getAll(): List<WatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: WatchEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<WatchEntity>)

    @Update
    suspend fun updateAll(entities: List<WatchEntity>)

    @Query("UPDATE watch_items SET enabled = :enabled, stateTarget = 0, stateStop = 0, stateUp = 0, stateDown = 0 WHERE id = :id")
    suspend fun setEnabledAndReset(id: Long, enabled: Boolean)

    @Query("UPDATE watch_items SET stateTarget = 0, stateStop = 0, stateUp = 0, stateDown = 0")
    suspend fun resetAllStates()

    @Query("DELETE FROM watch_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM watch_items")
    suspend fun clearAll()
}

@Dao
interface PriceAlertDao {
    @Query("SELECT * FROM price_alerts ORDER BY active DESC, id DESC")
    fun observeAll(): Flow<List<PriceAlertEntity>>

    @Query("SELECT * FROM price_alerts")
    suspend fun getAll(): List<PriceAlertEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PriceAlertEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<PriceAlertEntity>)

    @Update
    suspend fun updateAll(entities: List<PriceAlertEntity>)

    @Query("UPDATE price_alerts SET active = :active, fired = :fired, triggeredSlt = :triggeredSlt WHERE id = :id")
    suspend fun setState(id: Long, active: Boolean, fired: Boolean, triggeredSlt: String)

    @Query("DELETE FROM price_alerts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM price_alerts")
    suspend fun clearAll()
}

@Dao
interface AlertLogDao {
    @Query("SELECT * FROM alert_logs ORDER BY id DESC LIMIT 200")
    fun observeRecent(): Flow<List<AlertLogEntity>>

    @Query("SELECT * FROM alert_logs ORDER BY id DESC LIMIT 200")
    suspend fun getRecent(): List<AlertLogEntity>

    @Insert
    suspend fun insertAll(entities: List<AlertLogEntity>)

    @Query("DELETE FROM alert_logs WHERE id NOT IN (SELECT id FROM alert_logs ORDER BY id DESC LIMIT 200)")
    suspend fun pruneOld()

    @Query("DELETE FROM alert_logs")
    suspend fun clearAll()
}

@Dao
interface TargetPriceDao {
    @Query("SELECT * FROM target_prices")
    fun observeAll(): Flow<List<TargetPriceEntity>>

    @Query("SELECT * FROM target_prices")
    suspend fun getAll(): List<TargetPriceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TargetPriceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TargetPriceEntity>)

    @Query("DELETE FROM target_prices WHERE symbol = :symbol")
    suspend fun delete(symbol: String)

    @Query("DELETE FROM target_prices")
    suspend fun clearAll()
}

@Dao
interface GuardrailDao {
    @Query("SELECT * FROM blocked_stocks ORDER BY symbol ASC")
    fun observeBlocked(): Flow<List<BlockedStockEntity>>

    @Query("SELECT * FROM blocked_stocks ORDER BY symbol ASC")
    suspend fun getBlocked(): List<BlockedStockEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlocked(entity: BlockedStockEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllBlocked(entities: List<BlockedStockEntity>)

    @Query("DELETE FROM blocked_stocks WHERE symbol = :symbol")
    suspend fun deleteBlocked(symbol: String)

    @Query("DELETE FROM blocked_stocks")
    suspend fun clearBlocked()

    @Query("SELECT * FROM guardrail_rules ORDER BY id ASC")
    fun observeRules(): Flow<List<GuardrailRuleEntity>>

    @Query("SELECT * FROM guardrail_rules ORDER BY id ASC")
    suspend fun getRules(): List<GuardrailRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(entity: GuardrailRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllRules(entities: List<GuardrailRuleEntity>)

    @Query("DELETE FROM guardrail_rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("DELETE FROM guardrail_rules")
    suspend fun clearRules()
}

@Dao
interface QuoteCacheDao {
    @Query("SELECT * FROM quote_cache ORDER BY symbol ASC")
    fun observeAll(): Flow<List<QuoteCacheEntity>>

    @Query("SELECT * FROM quote_cache")
    suspend fun getAll(): List<QuoteCacheEntity>

    @Query("SELECT MAX(fetchedAtEpochMs) FROM quote_cache")
    fun observeLatestFetchTime(): Flow<Long?>

    @Query("SELECT MAX(fetchedAtEpochMs) FROM quote_cache")
    suspend fun getLatestFetchTime(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<QuoteCacheEntity>)

    @Query("DELETE FROM quote_cache")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceSnapshot(entities: List<QuoteCacheEntity>) {
        clearAll()
        upsertAll(entities)
    }
}

@Dao
interface DailyHistoryDao {
    @Query("SELECT * FROM daily_history_cache WHERE symbol = :symbol ORDER BY dateIso ASC")
    suspend fun getForSymbol(symbol: String): List<DailyHistoryEntity>

    @Query("SELECT MAX(cachedAtEpochMs) FROM daily_history_cache WHERE symbol = :symbol")
    suspend fun getCachedAt(symbol: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<DailyHistoryEntity>)

    @Query("DELETE FROM daily_history_cache WHERE symbol = :symbol")
    suspend fun deleteForSymbol(symbol: String)

    @Query("DELETE FROM daily_history_cache")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceForSymbol(symbol: String, entities: List<DailyHistoryEntity>) {
        deleteForSymbol(symbol)
        insertAll(entities)
    }
}
