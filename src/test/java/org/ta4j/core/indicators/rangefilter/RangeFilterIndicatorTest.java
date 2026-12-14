package org.ta4j.core.indicators.rangefilter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.ta4j.core.Bar;
import org.ta4j.core.BarSeries;
import org.ta4j.core.BaseBar;
import org.ta4j.core.Indicator;
import org.ta4j.core.RandomWalkSeries;
import org.ta4j.core.TestdataReader;
import org.ta4j.core.indicators.AbstractIndicatorTest;
import org.ta4j.core.indicators.CachedIndicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;
import org.ta4j.core.indicators.helpers.PreviousValueIndicator;
import org.ta4j.core.num.NaN;
import org.ta4j.core.num.Num;
import org.ta4j.core.num.NumFactory;

public class RangeFilterIndicatorTest extends AbstractIndicatorTest<Indicator<Num>, Num> {
  private BarSeries data;

  public RangeFilterIndicatorTest(NumFactory numFactory) {
    super(numFactory);
  }

  @BeforeEach
  public void setUp() throws IOException {
    data = new TestdataReader(numFactory).readCsv("btcusdt-1h.csv");
  }

  @Test
  public void calculationTest() {
    var indicator = new RangeFilterIndicator(new ClosePriceIndicator(data), 100, 3.0);

    int index;
    Num value;

    // TV: 88,086.2; Date: 2025-Dec-31 23:00
    index = data.getEndIndex();
    value = indicator.getValue(index);
    assertEquals(88086.2, value.doubleValue(), 0.1);

    // TV: 87,516.0; Date: 2025-Dec-27 19:00
    index = data.getEndIndex() - 100;
    value = indicator.getValue(index);
    assertEquals(87516.0, value.doubleValue(), 0.1);

    // using default close price indicator
    indicator = new RangeFilterIndicator(data, 100, 3.0);

    // TV: 88,086.2; Date: 2025-Dec-31 23:00
    index = data.getEndIndex();
    value = indicator.getValue(index);
    assertEquals(88086.2, value.doubleValue(), 0.1);

    // TV: 87,516.0; Date: 2025-Dec-27 19:00
    index = data.getEndIndex() - 100;
    value = indicator.getValue(index);
    assertEquals(87516.0, value.doubleValue(), 0.1);
  }

  @Test
  public void valuesEqualTheReplayFromTheFirstBar() {
    BarSeries series = RandomWalkSeries.build(numFactory, 1_000);
    Indicator<Num> close = new ClosePriceIndicator(series);
    assertSameValues(close, 20, 3.0);
    assertSameValues(close, 100, 0.5);
    // the source starts with NaN
    assertSameValues(new PreviousValueIndicator(close, 3), 20, 3.0);
  }

  @Test
  public void aNaNInsideTheSourceKeepsTheLastFilterValue() {
    BarSeries series = RandomWalkSeries.build(numFactory, 400);
    Indicator<Num> close = new ClosePriceIndicator(series);
    Indicator<Num> source = new CachedIndicator<>(series) {
      @Override
      protected Num calculate(int index) {
        return index == 200 ? NaN.NaN : close.getValue(index);
      }

      @Override
      public int getCountOfUnstableBars() {
        return 0;
      }
    };
    // the smooth range is finite at the gap, so only the filter sees the NaN
    SmoothRangeIndicator smoothRange = new SmoothRangeIndicator(close, 20, 3.0);
    var filter = new RangeFilterIndicator(source, smoothRange);
    var legacy = new LegacyRangeFilterIndicator(source, smoothRange);
    for (int i = 0; i <= series.getEndIndex(); i++) {
      assertEquals(legacy.getValue(i), filter.getValue(i), "bar " + i);
    }
    assertTrue(filter.getValue(200).isNaN());
    assertFalse(filter.getValue(201).isNaN());
  }

  @Test
  public void theSerializedFormHoldsOnlyTheSources() {
    BarSeries series = RandomWalkSeries.build(numFactory, 50);
    String json = new RangeFilterIndicator(series, 5, 1.0).toJson();
    String legacy = new LegacyRangeFilterIndicator(new ClosePriceIndicator(series), 5, 1.0).toJson();
    assertEquals(legacy.replace("LegacyRangeFilterIndicator", "RangeFilterIndicator"), json);
  }

  @Test
  public void anEmptySeriesFailsWithTheSameExceptionAsBefore() {
    BarSeries empty = RandomWalkSeries.build(numFactory, 0);
    assertThrows(IndexOutOfBoundsException.class, () -> new LegacyRangeFilterIndicator(empty, 5, 1.0).getValue(0));
    assertThrows(IndexOutOfBoundsException.class, () -> new RangeFilterIndicator(empty, 5, 1.0).getValue(0));
  }

  @Test
  public void theSmoothRangeMayComeFromAnotherSeries() {
    BarSeries series = RandomWalkSeries.build(numFactory, 300);
    SmoothRangeIndicator otherRange = new SmoothRangeIndicator(RandomWalkSeries.build(numFactory, 300), 5, 1.0);
    Indicator<Num> close = new ClosePriceIndicator(series);
    assertEquals(new LegacyRangeFilterIndicator(close, otherRange).getValue(299), new RangeFilterIndicator(close, otherRange).getValue(299));
  }

  @Test
  public void aReplacedLastBarReplacesTheFilterState() {
    BarSeries series = RandomWalkSeries.build(numFactory, 300);
    var filter = new RangeFilterIndicator(series, 20, 1.0);
    Num before = filter.getValue(299);
    Bar last = series.getBar(299);
    Num jump = last.getHighPrice().multipliedBy(numFactory.two());
    series.addBar(new BaseBar(last.getTimePeriod(), last.getBeginTime(), last.getEndTime(), last.getOpenPrice(), jump, last.getLowPrice(), jump,
        last.getVolume(), last.getAmount(), last.getTrades()), true);
    assertNotEquals(before, filter.getValue(299));
    // the next bar starts from the replaced state
    RandomWalkSeries.append(series, 1);
    var legacy = new LegacyRangeFilterIndicator(series, 20, 1.0);
    assertEquals(legacy.getValue(299), filter.getValue(299));
    assertEquals(legacy.getValue(300), filter.getValue(300));
  }

  @Test
  public void aMovingSeriesKeepsTheValuesOfTheFullHistory() {
    BarSeries full = RandomWalkSeries.build(numFactory, 1_200);
    BarSeries moving = RandomWalkSeries.build(numFactory, 0);
    moving.setMaximumBarCount(60);
    var expected = new RangeFilterIndicator(full, 20, 8.0);
    var actual = new RangeFilterIndicator(moving, 20, 8.0);
    // restarts at the first retained bar
    var legacy = new LegacyRangeFilterIndicator(moving, 20, 8.0);
    int legacyDeviations = 0;
    for (int i = 0; i <= full.getEndIndex(); i++) {
      moving.addBar(full.getBar(i));
      Num value = expected.getValue(i);
      assertTrue(value.isNaN() ? actual.getValue(i).isNaN() : Math.abs(value.doubleValue() - actual.getValue(i).doubleValue()) < 1e-9, "bar " + i);
      if (!value.isNaN() && Math.abs(value.doubleValue() - legacy.getValue(i).doubleValue()) >= 1e-9) {
        legacyDeviations++;
      }
    }
    assertTrue(moving.getBeginIndex() > 0);
    assertTrue(legacyDeviations > 0, "the window is short enough to tell a restart from the full history");
  }

  private static void assertSameValues(Indicator<Num> source, int barCount, double multiplier) {
    var filter = new RangeFilterIndicator(source, barCount, multiplier);
    var legacy = new LegacyRangeFilterIndicator(source, barCount, multiplier);
    // -1 is what the rising / falling counters read at the first bar
    for (int i = -1; i <= source.getBarSeries().getEndIndex(); i++) {
      Num expected = legacy.getValue(i);
      Num actual = filter.getValue(i);
      assertTrue(expected.isNaN() ? actual.isNaN() : expected.equals(actual), "bar " + i + ": expected " + expected + " but was " + actual);
    }
    assertFalse(filter.getValue(source.getBarSeries().getEndIndex()).isNaN());
    assertEquals(legacy.getCountOfUnstableBars(), filter.getCountOfUnstableBars());
  }
}
