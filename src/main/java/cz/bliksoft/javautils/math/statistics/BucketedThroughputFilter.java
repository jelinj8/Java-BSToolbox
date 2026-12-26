package cz.bliksoft.javautils.math.statistics;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Measures events per second over a sliding time window, like
 * {@link ThroughputFilter}, but counts them in short intervals instead of
 * remembering each one. Its memory depends only on the window, and the result
 * is accurate to one interval. Thread-safe.
 */
public class BucketedThroughputFilter implements IStatisticFilter {

	private final double[] buckets;
	private final double bucketsPerSecond;
	private final long bucketNanos;
	private final LongSupplier nanoClock;
	private final long start;

	/** Index of the newest interval since the start. */
	private long newest = 0;
	private double inWindow = 0;
	private double total = 0;

	/**
	 * @param windowSeconds    length of the sliding window
	 * @param bucketsPerSecond number of intervals in each second
	 */
	public BucketedThroughputFilter(int windowSeconds, int bucketsPerSecond) {
		this(windowSeconds, bucketsPerSecond, System::nanoTime);
	}

	BucketedThroughputFilter(int windowSeconds, int bucketsPerSecond, LongSupplier nanoClock) {
		if (windowSeconds < 1 || bucketsPerSecond < 1)
			throw new IllegalArgumentException("The window and the number of buckets must be positive");
		this.buckets = new double[Math.multiplyExact(windowSeconds, bucketsPerSecond)];
		this.bucketsPerSecond = bucketsPerSecond;
		this.bucketNanos = TimeUnit.SECONDS.toNanos(1) / bucketsPerSecond;
		this.nanoClock = nanoClock;
		this.start = nanoClock.getAsLong();
	}

	/** Empties intervals which are older than the window. */
	private void advance() {
		long now = (nanoClock.getAsLong() - start) / bucketNanos;
		if (now <= newest)
			return;
		if (now - newest >= buckets.length) {
			java.util.Arrays.fill(buckets, 0);
			inWindow = 0;
		} else {
			for (long i = newest + 1; i <= now; i++) {
				int index = (int) (i % buckets.length);
				inWindow -= buckets[index];
				buckets[index] = 0;
			}
		}
		newest = now;
	}

	/**
	 * Adds more events at once.
	 *
	 * @param count number of events, also a fraction
	 */
	public synchronized void addEvents(double count) {
		advance();
		buckets[(int) (newest % buckets.length)] += count;
		inWindow += count;
		total += count;
	}

	/** Adds one event, whatever the value is. */
	@Override
	public void addValue(Double value) {
		addEvents(1);
	}

	/** Adds one event, whatever the value is. */
	@Override
	public void addValue(Long value) {
		addEvents(1);
	}

	/** Adds one event, whatever the value is. */
	@Override
	public void addValue(double value) {
		addEvents(1);
	}

	/** Adds one event, whatever the value is. */
	@Override
	public void addValue(long value) {
		addEvents(1);
	}

	/**
	 * Events per second over the window. A filter younger than its window divides
	 * them by its age, at least by one interval.
	 */
	@Override
	public synchronized Double getValue() {
		advance();
		double age = (nanoClock.getAsLong() - start) / (double) bucketNanos;
		return inWindow * bucketsPerSecond / Math.min(buckets.length, Math.max(1, age));
	}

	@Override
	public Long getLongValue() {
		return Math.round(getValue());
	}

	/** Number of events within the current window. */
	@Override
	public synchronized Long getCount() {
		advance();
		return Math.round(inWindow);
	}

	@Override
	public synchronized Long getTotalCount() {
		return Math.round(total);
	}
}
