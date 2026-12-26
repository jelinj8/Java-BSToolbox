package cz.bliksoft.javautils.classloader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Class files that cannot be loaded together; {@link #problems()} lists every
 * reason.
 */
public class ClassFileException extends IllegalArgumentException {

	private static final long serialVersionUID = 1L;

	private final List<String> problems;

	public ClassFileException(List<String> problems) {
		super(problems.size() == 1 ? problems.get(0) : problems.size() + " problems: " + String.join("; ", problems));
		this.problems = Collections.unmodifiableList(new ArrayList<String>(problems));
	}

	public List<String> problems() {
		return problems;
	}
}
