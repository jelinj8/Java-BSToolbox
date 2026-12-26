package cz.bliksoft.javautils.classloader;

/** One message of the compiler. */
public final class CompilerMessage {

	public enum Severity {
		ERROR, WARNING, NOTE
	}

	private final Severity severity;
	private final String source;
	private final long line;
	private final long column;
	private final String message;

	public CompilerMessage(Severity severity, String source, long line, long column, String message) {
		this.severity = severity;
		this.source = source;
		this.line = line;
		this.column = column;
		this.message = message;
	}

	public Severity severity() {
		return severity;
	}

	/**
	 * @return the label of the source (its path, or {@code source #n}),
	 *         {@code null} for none
	 */
	public String source() {
		return source;
	}

	/** @return 1-based, -1 when not known */
	public long line() {
		return line;
	}

	/** @return 1-based, -1 when not known */
	public long column() {
		return column;
	}

	public String message() {
		return message;
	}

	@Override
	public String toString() {
		return severity + " " + (source != null ? source : "") + (line > 0 ? ":" + line : "")
				+ (column > 0 ? ":" + column : "") + " " + message;
	}
}
