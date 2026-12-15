package org.ta4j.core.indicators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.ta4j.core.Bar;
import org.ta4j.core.BarSeries;
import org.ta4j.core.BaseBar;
import org.ta4j.core.BaseBarSeriesBuilder;
import org.ta4j.core.Indicator;
import org.ta4j.core.RandomWalkSeries;
import org.ta4j.core.TestdataReader;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;
import org.ta4j.core.indicators.helpers.OHLC4PriceIndicator;
import org.ta4j.core.num.Num;
import org.ta4j.core.num.NumFactory;

public class CMAIndicatorTest extends AbstractIndicatorTest<Indicator<Num>, Num> {
    private BarSeries data;

    public CMAIndicatorTest(NumFactory numFactory) {
        super(numFactory);
    }

    @BeforeEach
    public void setUp() throws IOException {
        data = new TestdataReader(numFactory).readCsv("btcusdt-1h.csv", Duration.ofHours(1));
    }

    @Test
    public void theValuesEqualTheFormerFixedIterationCount() {
        for (int barCount : new int[] { 1, 14, 50 }) {
            assertSameValues(new LegacyCMAIndicator(data, barCount), new CMAIndicator(data, barCount),
                    "barCount " + barCount);
        }
        BarSeries walk = RandomWalkSeries.build(numFactory, 3_000);
        Indicator<Num> source = new OHLC4PriceIndicator(walk);
        assertSameValues(new LegacyCMAIndicator(source, 20), new CMAIndicator(source, 20), "random walk");
    }

    @Test
    public void aFlatSeriesFollowsItsPrice() {
        BarSeries flat = new BaseBarSeriesBuilder().withNumFactory(numFactory).withName("flat").build();
        Instant start = Instant.parse("2020-01-01T00:00:00Z");
        for (int i = 0; i < 100; i++) {
            flat.barBuilder()
                    .timePeriod(Duration.ofHours(1))
                    .endTime(start.plus(Duration.ofHours(i + 1)))
                    .openPrice(100)
                    .highPrice(100)
                    .lowPrice(100)
                    .closePrice(100)
                    .volume(10)
                    .add();
        }
        CMAIndicator cma = new CMAIndicator(new ClosePriceIndicator(flat), 10);
        assertSameValues(new LegacyCMAIndicator(new ClosePriceIndicator(flat), 10), cma, "flat");
        assertEquals(100.0, cma.getValue(99).doubleValue(), 0.0);
    }

    @Test
    public void aReplacedLastBarGivesTheValuesOfTheFormerImplementation() {
        BarSeries series = RandomWalkSeries.build(numFactory, 300);
        Indicator<Num> indicator = new CMAIndicator(series, 14);
        Indicator<Num> legacy = new LegacyCMAIndicator(series, 14);
        for (int i = 0; i <= series.getEndIndex(); i++) {
            indicator.getValue(i);
            legacy.getValue(i);
        }
        Bar last = series.getBar(299);
        Num jump = last.getHighPrice().multipliedBy(numFactory.two());
        series.addBar(new BaseBar(last.getTimePeriod(), last.getBeginTime(), last.getEndTime(), last.getOpenPrice(),
                jump, last.getLowPrice(), jump, last.getVolume(), last.getAmount(), last.getTrades()), true);
        assertEquals(legacy.getValue(299), indicator.getValue(299));
        RandomWalkSeries.append(series, 1);
        assertEquals(legacy.getValue(300), indicator.getValue(300));
    }

    @Test
    public void aMovingSeriesGivesTheValuesOfTheFormerImplementation() {
        BarSeries full = RandomWalkSeries.build(numFactory, 600);
        BarSeries series = RandomWalkSeries.build(numFactory, 0);
        series.setMaximumBarCount(80);
        Indicator<Num> indicator = new CMAIndicator(series, 14);
        Indicator<Num> legacy = new LegacyCMAIndicator(series, 14);
        for (int i = 0; i <= full.getEndIndex(); i++) {
            series.addBar(full.getBar(i));
            assertEquals(legacy.getValue(i), indicator.getValue(i), "bar " + i);
        }
        assertTrue(series.getBeginIndex() > 0);
    }

    private static void assertSameValues(Indicator<Num> expected, Indicator<Num> actual, String label) {
        for (int i = actual.getBarSeries().getBeginIndex(); i <= actual.getBarSeries().getEndIndex(); i++) {
            assertEquals(expected.getValue(i), actual.getValue(i), label + ", bar " + i);
        }
    }
}
