package org.ta4j.core.indicators.volume;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.ta4j.core.Bar;
import org.ta4j.core.BarSeries;
import org.ta4j.core.BaseBar;
import org.ta4j.core.Indicator;
import org.ta4j.core.RandomWalkSeries;
import org.ta4j.core.TestdataReader;
import org.ta4j.core.indicators.AbstractIndicatorTest;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;
import org.ta4j.core.num.DecimalNumFactory;
import org.ta4j.core.num.DoubleNumFactory;
import org.ta4j.core.num.Num;
import org.ta4j.core.num.NumFactory;

public class VolumeFlowIndicatorTest extends AbstractIndicatorTest<Indicator<Num>, Num> {
    private BarSeries data;

    public VolumeFlowIndicatorTest(NumFactory numFactory) {
        super(numFactory);
    }

    @BeforeEach
    public void setUp() throws IOException {
        data = new TestdataReader(numFactory).readCsv("btcusdt-1h.csv", Duration.ofHours(1));
    }

    @Test
    public void calculationTest() {
        var indicator = new VolumeFlowIndicator(data, 130, 0.2, 2.5);

        // TV: -0.9 Date: 2025-Dec-31 23:00
        Num value1 = indicator.getValue(data.getEndIndex());
        assertEquals(-0.9, value1.doubleValue(), 0.1);

        // TV: 0.8 Date: 2025-Dec-31 22:00
        Num value2 = indicator.getValue(data.getEndIndex() - 1);
        assertEquals(0.8, value2.doubleValue(), 0.1);

        // TV: 12.1 Date: 2025-Dec-31 11:00
        Num value3 = indicator.getValue(data.getEndIndex() - 12);

        // the value differs in the case of a DoubleNumFactory and DecimalNumFactory due to the different precision
        // of the underlying number types
        if (numFactory instanceof DoubleNumFactory) {
            assertEquals(12.1, value3.doubleValue(), 0.1);
        } else if (numFactory instanceof DecimalNumFactory) {
            assertEquals(10.7, value3.doubleValue(), 0.1);
        }
    }

    @Test
    public void theValuesEqualTheFormerUncachedLogarithm() {
        assertSameValues(new LegacyVolumeFlowIndicator(data, 130, 0.2, 2.5),
                new VolumeFlowIndicator(data, 130, 0.2, 2.5), "btcusdt");

        BarSeries walk = RandomWalkSeries.build(numFactory, 2_000);
        assertSameValues(new LegacyVolumeFlowIndicator(walk, 14, 0.5, 1.5),
                new VolumeFlowIndicator(walk, 14, 0.5, 1.5), "random walk");

        Indicator<Num> close = new ClosePriceIndicator(walk);
        assertSameValues(new LegacyVolumeFlowIndicator(close, 30, 0.2, 2.5),
                new VolumeFlowIndicator(close, 30, 0.2, 2.5), "close as source");
    }

    @Test
    public void aReplacedLastBarGivesTheValuesOfTheFormerImplementation() {
        BarSeries series = RandomWalkSeries.build(numFactory, 300);
        Indicator<Num> indicator = new VolumeFlowIndicator(series, 14, 0.2, 2.5);
        Indicator<Num> legacy = new LegacyVolumeFlowIndicator(series, 14, 0.2, 2.5);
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
        Indicator<Num> indicator = new VolumeFlowIndicator(series, 14, 0.2, 2.5);
        Indicator<Num> legacy = new LegacyVolumeFlowIndicator(series, 14, 0.2, 2.5);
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
        assertEquals(expected.getCountOfUnstableBars(), actual.getCountOfUnstableBars(), label + ", unstable bars");
    }
}
