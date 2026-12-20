package cz.bliksoft.javautils.math.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class StatisticFiltersTest {

	private final AtomicLong clock = new AtomicLong(-5);

	private void pass(long millis) {
		clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(millis));
	}

	@Test
	void throughputIsCountedInBuckets() {
		BucketedThroughputFilter filter = new BucketedThroughputFilter(2, 10, clock::get);
		assertEquals(0, filter.getValue());
		filter.addValue(100d);
		filter.addEvents(9);
		assertEquals(100, filter.getValue(), 1e-9, "10 events in the first 100 ms");
		pass(1000);
		assertEquals(10, filter.getValue(), 1e-9);
		filter.addEvents(2.5);
		filter.addValue(7L);
		pass(950);
		assertEquals(13.5 / 1.95, filter.getValue(), 1e-9);
		pass(100);
		assertEquals(1.75, filter.getValue(), 1e-9, "the first bucket is too old");
		assertEquals(4, filter.getCount());
		pass(60_000);
		assertEquals(0, filter.getValue());
		filter.addEvents(4);
		assertEquals(2, filter.getValue(), 1e-9);
		assertEquals(18, filter.getTotalCount());
		assertThrows(IllegalArgumentException.class, () -> new BucketedThroughputFilter(0, 1));
	}

	@Test
	void extremesAndTheLastValueAreRemembered() {
		MinMaxFilter range = new MinMaxFilter();
		LastValueFilter last = new LastValueFilter();
		assertTrue(Double.isNaN(range.getMin()) && Double.isNaN(range.getValue()) && Double.isNaN(last.getValue()));
		for (double value : new double[] { -3, -7, -5 }) {
			range.addValue(value);
			last.addValue(value);
		}
		assertEquals(-7, range.getMin());
		assertEquals(-3, range.getMax());
		assertEquals(-5, last.getValue());
		assertEquals(1, last.getCount());
		assertEquals(3, last.getTotalCount());
		MinMaxFilter ended = range.snapshotAndReset();
		assertEquals(-7, ended.getMin());
		assertEquals(3, ended.getCount());
		assertEquals(0, range.getCount());
		assertTrue(Double.isNaN(range.getMax()));
	}

	@Test
	void averagesCanBeReset() {
		AverageFilter filter = new AverageFilter();
		filter.addValue(1d);
		filter.addValue(5d, 2L);
		AverageFilter ended = filter.snapshotAndReset();
		assertEquals(2, ended.getValue());
		assertEquals(3, ended.getCount());
		assertEquals(0, filter.getCount());
		filter.addValue(8L);
		assertEquals(8, filter.getValue());
	}

	@Test
	void primitiveValuesWorkInAllFilters() {
		List<IStatisticFilter> filters = new ArrayList<>(Arrays.asList(new AverageFilter(), new RollingAverageFilter(5),
				new ApproximatedRollingAverage(5), new MinMaxFilter(), new LastValueFilter(), new CountFilter(),
				new ThroughputFilter(5), new BucketedThroughputFilter(5, 1)));
		for (IStatisticFilter filter : filters) {
			filter.addValue(4.0);
			filter.addValue(4);
			assertEquals(2, filter.getTotalCount(), filter.getClass().getName());
		}
		for (IStatisticFilter filter : filters.subList(0, 5))
			assertEquals(4, filter.getValue(), filter.getClass().getName());
	}

	@Test
	void noValueIsLostByAReset() throws InterruptedException {
		AverageFilter filter = new AverageFilter();
		Thread[] threads = new Thread[4];
		for (int i = 0; i < threads.length; i++) {
			threads[i] = new Thread(() -> {
				for (int j = 0; j < 10_000; j++)
					filter.addValue(1d);
			});
			threads[i].start();
		}
		long counted = 0;
		for (int i = 0; i < 100; i++)
			counted += filter.snapshotAndReset().getCount();
		for (Thread thread : threads)
			thread.join();
		assertEquals(40_000, counted + filter.getCount());
	}
}
