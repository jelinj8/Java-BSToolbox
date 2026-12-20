package cz.bliksoft.javautils.math.statistics;

public interface IStatisticFilter {

	/**
	 * add new value
	 *
	 * @param value
	 */
	public void addValue(Double value);

	/**
	 * add new value
	 *
	 * @param value
	 */
	public void addValue(Long value);

	/**
	 * add new value without boxing, if the filter supports it
	 *
	 * @param value
	 */
	public default void addValue(double value) {
		addValue(Double.valueOf(value));
	}

	/**
	 * add new value without boxing, if the filter supports it
	 *
	 * @param value
	 */
	public default void addValue(long value) {
		addValue(Long.valueOf(value));
	}

	/**
	 * current {@link Long} value
	 *
	 * @return
	 */
	public Long getLongValue();

	/**
	 * current {@link Double} value
	 *
	 * @return
	 */
	public Double getValue();

	/**
	 * count of values having effect on result
	 *
	 * @return
	 */
	public Long getCount();

	/**
	 * total count of processed values
	 *
	 * @return
	 */
	public Long getTotalCount();
}
