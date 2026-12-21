package com.baylorgenetics.core.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedList;
import java.util.Queue;

public class MovingAverage {

	private final Queue<BigDecimal> window = new LinkedList<BigDecimal>();
	private final int period;
	private BigDecimal sum = BigDecimal.ZERO;

	public MovingAverage(int period) {
		assert period > 0 : "Period must be a positive integer";
		this.period = period;
	}

	public MovingAverage(int period, Number prefill) {
		assert period > 0 : "Period must be a positive integer";
		this.period = period;
		for (int i = 0; i < period; i++)
			this.add(prefill);
	}

	public synchronized void add(Number num) {
		if (num != null) {
			BigDecimal bigD = new BigDecimal(num.doubleValue());
			this.add(bigD);
		}
	}

	public synchronized void add(BigDecimal num) {
		sum = sum.add(num);
		window.add(num);
		if (window.size() > period) {
			sum = sum.subtract(window.remove());
		}
	}

	public synchronized BigDecimal getAverage() {
		if (window.isEmpty())
			return BigDecimal.ZERO; // technically the average is undefined
		BigDecimal divisor = BigDecimal.valueOf(window.size());
		return sum.divide(divisor, 2, RoundingMode.HALF_UP);
	}
}