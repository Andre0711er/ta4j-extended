package org.ta4j.core.indicators.rangefilter;

import org.ta4j.core.BarSeries;
import org.ta4j.core.Indicator;
import org.ta4j.core.indicators.CachedIndicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;
import org.ta4j.core.num.Num;

/**
 * The former {@link RangeFilterIndicator}, which replayed the filter from bar 0 for every value (quadratic over a series): the reference for the values.
 */
class LegacyRangeFilterIndicator extends CachedIndicator<Num> {
    private final Indicator<Num> indicator;
    private final SmoothRangeIndicator smoothRangeIndicator;

    LegacyRangeFilterIndicator(BarSeries series, int barCount, double multiplier) {
        this(new ClosePriceIndicator(series), barCount, multiplier);
    }

    LegacyRangeFilterIndicator(Indicator<Num> indicator, int barCount, double multiplier) {
        this(indicator, new SmoothRangeIndicator(indicator, barCount, multiplier));
    }

    LegacyRangeFilterIndicator(Indicator<Num> indicator, SmoothRangeIndicator smoothRangeIndicator) {
        super(indicator);

        this.indicator = indicator;
        this.smoothRangeIndicator = smoothRangeIndicator;
    }

    @Override protected Num calculate(int index) {
        // PineScript: nz(rngfilt[1]) — replaces na with 0.
        //
        // NOTE: We intentionally do NOT call getValue(index - 1) here, because that would
        // cause deep recursion (StackOverflowError) for large un-cached index values.
        // Instead, we iterate from 0 to `index` to build up the running filter value.
        // CachedIndicator ensures calculate(i) is only ever called once per index, so the
        // repeated iteration is not a correctness problem; it is at most O(N) work per call.
        Num prevValue = getBarSeries().numFactory().zero();

        for (int i = 0; i <= index; i++) {
            Num x = indicator.getValue(i);
            Num r = smoothRangeIndicator.getValue(i);
            Num rngfilt;

            if (x.isGreaterThan(prevValue)) {
                if (x.minus(r).isLessThan(prevValue)) {
                    rngfilt = prevValue;
                } else {
                    rngfilt = x.minus(r);
                }
            } else {
                if (x.plus(r).isGreaterThan(prevValue)) {
                    rngfilt = prevValue;
                } else {
                    rngfilt = x.plus(r);
                }
            }

            if (i == index) {
                return rngfilt;
            }

            if (!Num.isNaNOrNull(rngfilt)) {
                prevValue = rngfilt;
            }
        }

        // unreachable, but required by the compiler
        return getBarSeries().numFactory().zero();
    }

    @Override public int getCountOfUnstableBars() {
        return smoothRangeIndicator.getCountOfUnstableBars();
    }
}
