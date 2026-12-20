package cz.bliksoft.javautils.math.statistics;

/** Remembers the last value, NaN when there is none. Thread-safe. */
public class LastValueFilter implements IStatisticFilter {

	private double last = Double.NaN;
	private long count = 0;

	@Override
	public synchronized void addValue(double value) {
		last = value;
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

	@Override
	public synchronized Double getValue() {
		return last;
	}

	/** The last value, 0 when there is none. */
	@Override
	public Long getLongValue() {
		return Math.round(getValue());
	}

	/** 1, or 0 when there is no value. */
	@Override
	public synchronized Long getCount() {
		return Math.min(count, 1);
	}

	@Override
	public synchronized Long getTotalCount() {
		return count;
	}
}
