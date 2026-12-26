package cz.bliksoft.javautils.classloader;

import java.util.HashMap;
import java.util.Map;

import javax.tools.SimpleJavaFileObject;

/**
 * Compiles and loads classes from a source of type {@code T} (a string, a file,
 * a stream), built on {@link SourceCompiler}; {@link #createNewInstance} caches
 * by class name and source.
 */

@SuppressWarnings({ "unchecked", "rawtypes" })
public abstract class AbstractSourceClassLoader<T, U> extends ClassLoader {

	public AbstractSourceClassLoader() {
		super(AbstractSourceClassLoader.class.getClassLoader());
	}

	public AbstractSourceClassLoader(ClassLoader parent) {
		super(parent);
	}

	/**
	 * e.g. for String loader:
	 *
	 * <pre>{@code
	 * return new SimpleJavaFileObject(URI.create("file:///" + className.replace('.', '/') + ".java"), Kind.SOURCE) {
	 * 	@Override
	 * 	public CharSequence getCharContent(boolean ignoreEncErrors) {
	 * 		return javaSource;
	 * 	}
	 * };
	 * }</pre>
	 *
	 * @param className
	 * @param src
	 * @return
	 */
	public abstract SimpleJavaFileObject getSource(String className, T src);

	/**
	 * Load class from source. Compiled by {@link SourceCompiler}: the package and
	 * class names come from the source, nested, anonymous and further top-level
	 * classes are kept, and types are resolved through this loader's parent. Every
	 * call gives a new class loader (a child of this loader's parent), so a changed
	 * source gives a new class.
	 *
	 * @param className  e.g. test.MyClass; selects the class of the source,
	 *                   {@code null} for the main class (the only public top-level
	 *                   class)
	 * @param javaSource source content, type dependent on implementation (basically
	 *                   content of .java file)
	 * @return loaded {@code Class<?>}, e.g. to create instance and cast to known
	 *         interface or to use reflection calls
	 * @throws Exception with the compiler's messages when the source does not
	 *                   compile
	 */
	public Class<?> compileAndLoad(String className, T javaSource) throws Exception {
		if (!SourceCompiler.isAvailable())
			throw new Exception("Couldn't get a compiler (JRE instead of JDK?)");
		CompilationResult result = compile(className, javaSource);
		if (!result.isSuccess()) {
			StringBuilder text = new StringBuilder();
			for (CompilerMessage m : result.errors())
				text.append(m).append('\n');
			throw new Exception(text.toString());
		}
		return className != null ? result.load(className) : result.mainClass();
	}

	/** @return the compilation of the source, with all its messages and classes */
	public CompilationResult compile(String className, T javaSource) throws Exception {
		SimpleJavaFileObject sourceFile = getSource(className != null ? className : "Source", javaSource);
		return new SourceCompiler().parent(getParent())
				.source(className != null ? className : sourceFile.getName(), sourceFile.getCharContent(true))
				.compile();
	}

	private Map<String, Class<?>> classCache = null;

	/**
	 * Creates object instance, optionally loading Class from source
	 *
	 * @param className class name to be created (cache key)
	 * @param input     source code (if null, no loading attempt will be performed,
	 *                  calling Class.forName instead if not already cached and no
	 *                  source is provided)
	 * @return
	 * @throws Exception
	 */
	public U createNewInstance(String className, T input) throws Exception {
		Class<?> res = null;
		// the source is part of the key: a changed source gives a new class
		String key = input != null ? className + "\u0000" + getSource(className, input).getCharContent(true)
				: className;
		if (classCache == null) {
			classCache = new HashMap<>();
		} else {
			res = classCache.get(key);
		}

		if (res == null) {
			if (input != null) {
				res = compileAndLoad(className, input);
				classCache.put(key, res);
			} else {
				res = Class.forName(className);
				if (res != null)
					classCache.put(key, res);
			}
		}

		if (res != null) {
			return (U) res.getDeclaredConstructor().newInstance();
		} else {
			return null;
		}
	}
}