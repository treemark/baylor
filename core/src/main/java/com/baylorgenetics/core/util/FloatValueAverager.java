package com.baylorgenetics.core.util;

import java.util.Arrays;

public class FloatValueAverager {
	Float[] values;
	int index = 0;

	public FloatValueAverager(int averageCount) {
		this.values = new Float[averageCount];
	}

	public void addValue(Float value) {

		if (value != null) {
			index = (index + 1) % values.length;
			values[index] = value;

		}
	}

	public Float readValue() {
		float sum = 0f;
		int numberOfValues = 0;
		boolean valueFound = false;
		for (Float value : values) {
			if (value != null) {
				sum += value;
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
		this.values = new Float[count];
		Arrays.fill(this.values, average);
	}

	public void resetAverage() {
		this.values = new Float[values.length];
	}

	public String toString() {
		return this.readValue().toString();
	}
}
