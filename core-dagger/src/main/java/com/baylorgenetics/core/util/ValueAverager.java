package com.baylorgenetics.core.util;

import java.util.Arrays;

public class ValueAverager<T extends Number> {
	Number[] values;
	int index = 0;

	public ValueAverager(int averageCount) {
		this.values = new Number[averageCount];
	}

	public void addValue(T value) {

		if (value != null) {
			index = (index + 1) % values.length;
			values[index] = value;

		}
	}

	public Float readValue() {
		float sum = 0f;
		int numberOfValues = 0;
		boolean valueFound = false;
		for (Number value : values) {
			if (value != null) {
				sum += value.floatValue();
				numberOfValues++;
				valueFound = true;
			}
		}
		return (valueFound) ? sum / numberOfValues : null;
	}

	public void setAverageCount(int count) {
		Float average = this.readValue();
		if (average != average)
			average = 0f;
		this.values = new Number[count];
		Arrays.fill(this.values, average);
	}

	public void resetAverage() {
		this.values = new Number[values.length];
	}

	public String toString() {
		return this.readValue().toString();
	}
}
