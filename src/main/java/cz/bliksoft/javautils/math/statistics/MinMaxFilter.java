package cz.bliksoft.javautils.math.statistics;

/**
 * Remembers the lowest and the highest value. Without any value both are NaN.
 * Thread-safe.
 */
public class MinMaxFilter implements IResettableStatisticFilter {

	private double min = Double.NaN;
	private double max = Double.NaN;
	private long count = 0;

	@Override
	public synchronized void addValue(double value) {
		if (count == 0 || value < min)
			min = value;
		if (count == 0 || value > max)
			max = value;
		count++;
	}

	@Override
	public void addValue(Double value) {
		addValue(value.doubleValue());
	}

	@Override
	public void addValue(Long value) {
		addValue(value.doubleValue());
	}

	public synchronized double getMin() {
		return min;
	}

	public synchronized double getMax() {
		return max;
	}

	/** The highest value. */
	@Override
	public Double getValue() {
		return getMax();
	}

	/** The highest value, 0 when there is none. */
	@Override
	public Long getLongValue() {
		return Math.round(getMax());
	}

	@Override
	public synchronized Long getCount() {
		return count;
	}

	@Override
	public synchronized Long getTotalCount() {
		return count;
	}

	@Override
	public synchronized MinMaxFilter snapshotAndReset() {
		MinMaxFilter result = new MinMaxFilter();
		result.min = min;
		result.max = max;
		result.count = count;
		min = Double.NaN;
		max = Double.NaN;
		count = 0;
		return result;
	}
}
