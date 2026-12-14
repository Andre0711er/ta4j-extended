package org.ta4j.core.indicators;

import org.ta4j.core.BarSeries;
import org.ta4j.core.Indicator;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;
import org.ta4j.core.num.Num;
import org.ta4j.core.num.NumFactory;

/**
 * Jurik Moving Average (JMA) indicator by everget. <a href="https://www.tradingview.com/script/nZuBWW9j-Jurik-Moving-Average/">TradingView</a>
 *
 * <p>
 * The four recursions of the formula (the two EMA stages {@code e0} and {@code e1}, the phase-weighted follower {@code e2} and the JMA itself) advance
 * together as one state per bar, so a value reads exactly one cached predecessor. In the former layout (one {@link RecursiveCachedIndicator} per stage, the
 * follower reading the previous JMA through a previous-value wrapper) one bar recursed through all four stages: ta4j prefills a recursive indicator
 * iteratively only when more than 100 bars are missing, so a first query up to 100 bars past the cached values ran ~100 such chains deep and overflowed a
 * 512 KB thread stack. The arithmetic is unchanged, so the values are identical.
 */
public class JMAIndicator extends RecursiveCachedIndicator<Num> {
    private final StateIndicator state;
    private final int barCount;

    public JMAIndicator(BarSeries series, int barCount, int phase, int power) {
        this(new ClosePriceIndicator(series), barCount, phase, power);
    }

    public JMAIndicator(Indicator<Num> indicator, int barCount, int phase, int power) {
        super(indicator);

        double phaseRatio;

        if (phase < -100) {
            phaseRatio = 0.5;
        } else if (phase > 100) {
            phaseRatio = 2.5;
        } else {
            phaseRatio = phase / 100d + 1.5;
        }

        double beta = 0.45 * (barCount - 1) / (0.45 * (barCount - 1) + 2);
        double alpha = Math.pow(beta, power);

        this.state = new StateIndicator(indicator, alpha, beta, phaseRatio);
        this.barCount = barCount;
    }

    @Override
    protected Num calculate(int index) {
        return state.getValue(index).jma();
    }

    @Override
    public int getCountOfUnstableBars() {
        return barCount;
    }

    /**
     * The stages of one bar: the EMA stages {@code e0} and {@code e1}, the follower {@code e2} and the JMA value.
     */
    private record State(Num e0, Num e1, Num e2, Num jma) {
    }

    private static class StateIndicator extends RecursiveCachedIndicator<State> {
        private final Indicator<Num> indicator;
        private final Num zero;
        private final Num alpha;
        private final Num oneMinusAlpha;
        private final Num beta;
        private final Num oneMinusBeta;
        private final Num phaseRatio;
        private final Num alphaSquared;
        private final Num oneMinusAlphaSquared;

        private StateIndicator(Indicator<Num> indicator, double alpha, double beta, double phaseRatio) {
            super(indicator);

            NumFactory numFactory = indicator.getBarSeries().numFactory();
            this.indicator = indicator;
            this.zero = numFactory.zero();
            this.alpha = numFactory.numOf(alpha);
            this.oneMinusAlpha = numFactory.numOf(1d - alpha);
            this.beta = numFactory.numOf(beta);
            this.oneMinusBeta = numFactory.numOf(1d - beta);
            this.phaseRatio = numFactory.numOf(phaseRatio);
            this.alphaSquared = numFactory.numOf(alpha).pow(2);
            this.oneMinusAlphaSquared = numFactory.numOf(1 - alpha).pow(2);
        }

        @Override
        protected State calculate(int index) {
            Num source = indicator.getValue(index);
            State previous = index == 0 ? null : getValue(index - 1);

            Num e0 = source.multipliedBy(oneMinusAlpha);
            if (previous != null) {
                e0 = e0.plus(alpha.multipliedBy(previous.e0()));
            }

            Num e1 = source.minus(e0).multipliedBy(oneMinusBeta);
            if (previous != null) {
                e1 = e1.plus(beta.multipliedBy(previous.e1()));
            }

            // the previous JMA value; zero before the first bar of the series and where it is NaN
            Num previousJma = previous == null || index - 1 < getBarSeries().getBeginIndex() ? zero : previous.jma();
            if (previousJma.isNaN()) {
                previousJma = zero;
            }

            Num e2 = e0.plus(e1.multipliedBy(phaseRatio)).minus(previousJma).multipliedBy(oneMinusAlphaSquared);
            if (previous != null) {
                e2 = e2.plus(alphaSquared.multipliedBy(previous.e2()));
            }

            Num jma = previous == null ? e2 : e2.plus(previous.jma());
            return new State(e0, e1, e2, jma);
        }

        @Override
        public int getCountOfUnstableBars() {
            return 0;
        }
    }
}
