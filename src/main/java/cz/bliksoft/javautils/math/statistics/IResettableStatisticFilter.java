package cz.bliksoft.javautils.math.statistics;

/** Filter which can be used for separate periods of time. */
public interface IResettableStatisticFilter extends IStatisticFilter {

	/**
	 * Starts a new period. No value is lost or counted twice, also when other
	 * threads add values meanwhile.
	 *
	 * @return a separate filter with the results of the ended period
	 */
	IResettableStatisticFilter snapshotAndReset();
}
