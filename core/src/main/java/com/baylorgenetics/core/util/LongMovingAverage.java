package com.baylorgenetics.core.util;

import java.text.DecimalFormat;
import java.util.Arrays;

public class LongMovingAverage implements Comparable<LongMovingAverage> {
	// private final Queue<Long> window = new LinkedList<Long>();
	private final int period;
	private long sum = 0;

	long[] window;
	int windowIdx = 0;
	DecimalFormat nf = new DecimalFormat("##########.###");

	public LongMovingAverage(int period) {
		this(period, 0);
	}

	public LongMovingAverage(int period, long prefill) {
		assert period > 0 : "Period must be a positive integer";
		this.period = period;
		window = new long[period];
		Arrays.fill(window, prefill);
		sum = prefill * period;
	}

	public synchronized void add(long num) {
		sum = sum + num;
		long oldVal = window[windowIdx];
		sum = sum - oldVal;
		window[windowIdx] = num;
		windowIdx = (windowIdx + 1) % window.length;

	}

	public synchronized float getAverage() {
		return sum / period;
	}

	public synchronized long getAverageAsLong() {
		return sum / period;
	}

	@Override
	public int compareTo(LongMovingAverage o) {
		float ave1 = this.getAverage();
		float ave2 = o.getAverage();
		return (ave1 == ave2) ? 0 : (ave1 < ave2) ? -1 : 1;
	}

	public String toString() {
		return nf.format(getAverage());
	}
}
