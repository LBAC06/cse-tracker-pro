package lk.csetracker.pro

import com.google.common.truth.Truth.assertThat
import lk.csetracker.pro.data.transfer.CsvAndBackupManager
import lk.csetracker.pro.domain.analysis.MarketAnalyzer
import lk.csetracker.pro.domain.model.AlertOp
import lk.csetracker.pro.domain.model.FeeMode
import lk.csetracker.pro.domain.model.IntradayTick
import lk.csetracker.pro.domain.model.MarketQuote
import lk.csetracker.pro.domain.model.PriceAlert
import lk.csetracker.pro.domain.model.TradeRecord
import lk.csetracker.pro.domain.model.TradeSide
import lk.csetracker.pro.domain.model.WatchItem
import lk.csetracker.pro.domain.portfolio.PortfolioCalculator
import lk.csetracker.pro.domain.time.ColomboTime
import lk.csetracker.pro.domain.validation.ValidationResult
import lk.csetracker.pro.domain.validation.Validators
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class PortfolioAndLogicParityTest {

    @Test
    fun netPctAndBreakEven_matchPythonV2PerLegFeeMath() {
        val fee = 0.0112
        val cost = 100.0
        val be = PortfolioCalculator.breakEvenPrice(cost, fee)
        assertThat(be).isWithin(1e-6).of(100.0 * 1.0112 / (1.0 - 0.0112))
        assertThat(PortfolioCalculator.netPct(be, cost, fee)).isWithin(1e-9).of(0.0)
        // Selling at cost yields negative net return (~-2.215%)
        val expected = (100.0 * (1 - fee) - 100.0 * (1 + fee)) / (100.0 * (1 + fee)) * 100.0
        assertThat(PortfolioCalculator.netPct(100.0, cost, fee)).isWithin(1e-9).of(expected)
    }

    @Test
    fun positionsAndRealizedPnl_weightedAvgMatchesV2() {
        val fee = 0.0112
        val trades = listOf(
            TradeRecord(id = 1, symbol = "JKH.N0000", side = TradeSide.BUY, price = 200.0, qty = 100, dateTimeSlt = "2026-01-01 10:00"),
            TradeRecord(id = 2, symbol = "JKH.N0000", side = TradeSide.BUY, price = 220.0, qty = 100, dateTimeSlt = "2026-01-02 10:00"),
            TradeRecord(id = 3, symbol = "JKH.N0000", side = TradeSide.SELL, price = 230.0, qty = 50, dateTimeSlt = "2026-01-03 10:00")
        )
        val positions = PortfolioCalculator.computePositions(trades, fee)
        val jkh = positions["JKH.N0000"]!!
        assertThat(jkh.qty).isEqualTo(150)
        assertThat(jkh.avgCost).isWithin(1e-6).of(210.0)
        assertThat(jkh.realizedGross).isWithin(1e-6).of(50 * (230.0 - 210.0))
        assertThat(jkh.realizedFees).isWithin(1e-6).of((50 * 230.0 + 50 * 210.0) * fee)
    }

    @Test
    fun oversell_isTrackedWithoutNegativeQuantity() {
        val trades = listOf(
            TradeRecord(id = 1, symbol = "COMB.N0000", side = TradeSide.BUY, price = 100.0, qty = 20, dateTimeSlt = "2026-01-01 10:00"),
            TradeRecord(id = 2, symbol = "COMB.N0000", side = TradeSide.SELL, price = 110.0, qty = 35, dateTimeSlt = "2026-01-02 10:00")
        )
        val pos = PortfolioCalculator.computePositions(trades, 0.0112)["COMB.N0000"]!!
        assertThat(pos.qty).isEqualTo(0)
        assertThat(pos.avgCost).isWithin(1e-9).of(0.0)
        assertThat(pos.oversoldQty).isEqualTo(15)
    }

    @Test
    fun evaluateAlerts_isEdgeTriggeredAndOnlyUpdatesChangedRows() {
        val quotes = mapOf("JKH.N0000" to MarketQuote(symbol = "JKH.N0000", price = 220.0))
        val watches = listOf(
            WatchItem(
                id = 1,
                symbol = "JKH.N0000",
                manualCost = 200.0,
                feeMode = FeeMode.WITHOUT_FEES,
                targetPct = 5.0,
                stopPct = 4.0,
                targetPrice = null,
                stopPrice = null
            )
        )
        val alerts = listOf(
            PriceAlert(id = 1, symbol = "JKH.N0000", op = AlertOp.ABOVE, value = 215.0, once = true, active = true)
        )
        val first = PortfolioCalculator.evaluateAlerts(watches, alerts, emptyMap(), quotes, 0.0112, "2026-01-05 11:00")
        assertThat(first.newLogs).hasSize(2)
        assertThat(first.updatedWatches).hasSize(1)
        assertThat(first.updatedWatches[0].stateTarget).isTrue()
        assertThat(first.updatedPriceAlerts).hasSize(1)
        assertThat(first.updatedPriceAlerts[0].active).isFalse()

        // Running again with unchanged state produces ZERO DB writes and ZERO duplicate alerts
        val second = PortfolioCalculator.evaluateAlerts(first.updatedWatches, first.updatedPriceAlerts, emptyMap(), quotes, 0.0112, "2026-01-05 11:01")
        assertThat(second.newLogs).isEmpty()
        assertThat(second.updatedWatches).isEmpty()
        assertThat(second.updatedPriceAlerts).isEmpty()
    }

    @Test
    fun intradayAggregation_excludesFormingCandleAndPreMarketTicks() {
        val day = LocalDate.of(2026, 3, 2)
        val ticks = listOf(
            IntradayTick(ZonedDateTime.of(day, LocalTime.of(9, 25), ColomboTime.ZONE), 100.0, 10.0), // pre-market ignored
            IntradayTick(ZonedDateTime.of(day, LocalTime.of(9, 32), ColomboTime.ZONE), 101.0, 50.0),
            IntradayTick(ZonedDateTime.of(day, LocalTime.of(9, 44), ColomboTime.ZONE), 103.0, 30.0),
            IntradayTick(ZonedDateTime.of(day, LocalTime.of(9, 47), ColomboTime.ZONE), 102.0, 20.0)  // currently forming at 09:55
        )
        val now = ZonedDateTime.of(day, LocalTime.of(9, 55), ColomboTime.ZONE)
        val bars = MarketAnalyzer.aggregateIntradayBars(ticks, minutes = 15, nowSlt = now)
        assertThat(bars).hasSize(1)
        assertThat(bars[0].open).isWithin(1e-9).of(101.0)
        assertThat(bars[0].high).isWithin(1e-9).of(103.0)
        assertThat(bars[0].low).isWithin(1e-9).of(101.0)
        assertThat(bars[0].close).isWithin(1e-9).of(103.0)
        assertThat(bars[0].volume).isWithin(1e-9).of(80.0)
    }

    @Test
    fun colomboMarketHours_respectWeekdaySessionWindow() {
        val monOpen = ZonedDateTime.of(2026, 3, 2, 10, 0, 0, 0, ColomboTime.ZONE)
        val monClose = ZonedDateTime.of(2026, 3, 2, 14, 30, 0, 0, ColomboTime.ZONE)
        val sat = ZonedDateTime.of(2026, 3, 7, 10, 0, 0, 0, ColomboTime.ZONE)
        assertThat(ColomboTime.isMarketOpen(monOpen)).isTrue()
        assertThat(ColomboTime.isMarketOpen(monClose)).isFalse()
        assertThat(ColomboTime.isCloseWindow(monClose)).isTrue()
        assertThat(ColomboTime.isMarketOpen(sat)).isFalse()
    }

    @Test
    fun symbolValidation_blocksPathTraversal() {
        assertThat(Validators.isValidSymbol("JKH.N0000")).isTrue()
        assertThat(Validators.isValidSymbol("../secret")).isFalse()
        assertThat(Validators.isValidSymbol("JKH/foo")).isFalse()
        assertThat(Validators.isValidSymbol("")).isFalse()

        val alreadyHit = Validators.validatePriceAlert("JKH.N0000", AlertOp.ABOVE, "100", livePrice = 105.0, knownSymbols = setOf("JKH.N0000"))
        assertThat(alreadyHit).isInstanceOf(ValidationResult.Invalid::class.java)
    }

    @Test
    fun csvParser_reportsSkippedRowsAndSortsChronologically() {
        val csv = """
            date,close
            2026-01-03,103.5
            bad-line
            2026-01-01,100.0
            2026-01-02,-5.0
            2026-01-02,102.0
        """.trimIndent()
        val parsed = CsvAndBackupManager.parseDailyCloseCsv(csv)
        assertThat(parsed.rows).hasSize(3)
        assertThat(parsed.skippedRows).isEqualTo(3)
        assertThat(parsed.rows.map { it.date.toString() })
            .containsExactly("2026-01-01", "2026-01-02", "2026-01-03")
            .inOrder()
    }
}
