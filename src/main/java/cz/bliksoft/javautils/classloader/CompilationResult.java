package cz.bliksoft.javautils.classloader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/**
 * What {@link SourceCompiler#compile()} produced: messages and, when it
 * succeeded, the classes.
 */
public final class CompilationResult implements LoadedClasses {

	private final List<CompilerMessage> diagnostics;
	private final InMemoryClasses classes;

	CompilationResult(List<CompilerMessage> diagnostics, ClassLoader parent, LinkedHashMap<String, byte[]> classes,
			boolean success) {
		this.diagnostics = Collections.unmodifiableList(new ArrayList<CompilerMessage>(diagnostics));
		this.classes = success ? new InMemoryClasses(parent, classes) : null;
	}

	public boolean isSuccess() {
		return classes != null;
	}

	public List<CompilerMessage> diagnostics() {
		return diagnostics;
	}

	/** @return the error messages */
	public List<CompilerMessage> errors() {
		List<CompilerMessage> errors = new ArrayList<CompilerMessage>();
		for (CompilerMessage m : diagnostics)
			if (m.severity() == CompilerMessage.Severity.ERROR)
				errors.add(m);
		return errors;
	}

	private InMemoryClasses classes() {
		if (classes == null)
			throw new IllegalStateException("The compilation failed: " + errors());
		return classes;
	}

	@Override
	public List<String> classNames() {
		return classes().classNames();
	}

	@Override
	public Set<String> allClassNames() {
		return classes().allClassNames();
	}

	@Override
	public Class<?> load(String className) throws ClassNotFoundException {
		return classes().load(className);
	}

	@Override
	public Class<?> mainClass() {
		return classes().mainClass();
	}

	@Override
	public ClassLoader classLoader() {
		return classes().classLoader();
	}

	@Override
	public byte[] classBytes(String className) {
		return classes().classBytes(className);
	}
}
