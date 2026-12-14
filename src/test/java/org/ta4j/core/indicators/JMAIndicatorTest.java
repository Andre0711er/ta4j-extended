package org.ta4j.core.indicators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.ta4j.core.BarSeries;
import org.ta4j.core.Indicator;
import org.ta4j.core.RandomWalkSeries;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;
import org.ta4j.core.indicators.helpers.PreviousValueIndicator;
import org.ta4j.core.num.DecimalNumFactory;
import org.ta4j.core.num.DoubleNumFactory;
import org.ta4j.core.num.Num;
import org.ta4j.core.num.NumFactory;

public class JMAIndicatorTest {

    private static final int BARS = 3_000;

    static Stream<Arguments> parameters() {
        int[][] parameters = { { 7, 50, 2 }, { 2, 0, 1 }, { 30, -100, 3 }, { 50, 100, 5 }, { 14, -150, 2 }, { 14, 150, 1 } };
        return Stream.of(DoubleNumFactory.getInstance(), DecimalNumFactory.getInstance())
                .flatMap(factory -> Stream.of(parameters)
                        .map(p -> Arguments.of(factory.getClass().getSimpleName(), factory, p[0], p[1], p[2])));
    }

    static Stream<Arguments> numFactories() {
        return Stream.of(DoubleNumFactory.getInstance(), DecimalNumFactory.getInstance())
                .map(factory -> Arguments.of(factory.getClass().getSimpleName(), factory));
    }

    @ParameterizedTest(name = "{0} JMA({2}, {3}, {4})")
    @MethodSource("parameters")
    public void valuesEqualTheDecomposedImplementation(String factoryName, NumFactory numFactory, int barCount, int phase, int power) {
        BarSeries series = RandomWalkSeries.build(numFactory, BARS);
        JMAIndicator jma = new JMAIndicator(series, barCount, phase, power);
        LegacyJMAIndicator legacy = new LegacyJMAIndicator(series, barCount, phase, power);

        for (int i = 0; i < BARS; i++) {
            assertIdentical(legacy.getValue(i), jma.getValue(i), i);
        }
        assertEquals(legacy.getCountOfUnstableBars(), jma.getCountOfUnstableBars());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("numFactories")
    public void leadingNaNSourceValuesGiveTheDecomposedValues(String factoryName, NumFactory numFactory) {
        BarSeries series = RandomWalkSeries.build(numFactory, 500);
        Indicator<Num> source = new PreviousValueIndicator(new ClosePriceIndicator(series), 3);
        JMAIndicator jma = new JMAIndicator(source, 7, 50, 2);
        LegacyJMAIndicator legacy = new LegacyJMAIndicator(source, 7, 50, 2);

        for (int i = 0; i < 500; i++) {
            assertIdentical(legacy.getValue(i), jma.getValue(i), i);
        }
        assertTrue(jma.getValue(0).isNaN(), "a NaN source gives NaN");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("numFactories")
    public void aBoundedLiveSeriesGivesTheDecomposedValues(String factoryName, NumFactory numFactory) {
        // live trading: every new bar is evaluated while its history is still retained, then the series head advances
        BarSeries series = RandomWalkSeries.build(numFactory, 200);
        series.setMaximumBarCount(300);
        JMAIndicator jma = new JMAIndicator(series, 7, 50, 2);
        LegacyJMAIndicator legacy = new LegacyJMAIndicator(series, 7, 50, 2);

        for (int round = 0; round < 6; round++) {
            for (int i = series.getBeginIndex(); i <= series.getEndIndex(); i++) {
                assertIdentical(legacy.getValue(i), jma.getValue(i), i);
            }
            RandomWalkSeries.append(series, 50);
        }
        assertTrue(series.getBeginIndex() > 0, "the head advanced");
    }

    /**
     * ta4j prefills a recursive indicator iteratively only when more than 100 bars are missing. Below that the decomposed JMA recursed through its four
     * stages per bar: a first query at bar 100 needed more than 512 KB of stack (a backtest worker overflowed on it), one state per bar needs less than
     * 256 KB. Checked on 384 KB.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("numFactories")
    public void aFirstQueryBelowThePrefillThresholdNeedsNoDeepStack(String factoryName, NumFactory numFactory) throws InterruptedException {
        BarSeries series = RandomWalkSeries.build(numFactory, 1_000);
        LegacyJMAIndicator legacy = new LegacyJMAIndicator(series, 7, 50, 2);
        for (int i = 0; i < 1_000; i++) {
            legacy.getValue(i);
        }

        for (int first : new int[] { 50, 75, 100, 101, 999 }) {
            JMAIndicator jma = new JMAIndicator(series, 7, 50, 2);
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread thread = new Thread(null, () -> {
                try {
                    jma.getValue(first);
                } catch (Throwable t) {
                    failure.set(t);
                }
            }, "first-query", 384 * 1024);
            thread.start();
            thread.join();
            assertNull(failure.get(), "first query at bar " + first + " failed with " + failure.get());
            assertIdentical(legacy.getValue(first), jma.getValue(first), first);
        }
    }

    private static void assertIdentical(Num expected, Num actual, int index) {
        if (expected.isNaN()) {
            assertTrue(actual.isNaN(), "expected NaN at bar " + index + " but was " + actual);
        } else {
            assertTrue(expected.isEqual(actual), "differs at bar " + index + ": expected " + expected + " but was " + actual);
        }
    }
}
