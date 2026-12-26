package cz.bliksoft.javautils.classloader;

import java.util.List;
import java.util.Set;

/**
 * Classes compiled by {@link SourceCompiler} or read by
 * {@link ClassFileLoader}, in a class loader of their own. Names come from the
 * classes themselves, never from file names.
 */
public interface LoadedClasses {

	/**
	 * @return top-level classes in the order they were found, for example
	 *         {@code app.Price}
	 */
	List<String> classNames();

	/**
	 * @return all classes, nested and anonymous ones included ({@code app.Price$1})
	 */
	Set<String> allClassNames();

	/**
	 * @return the class (from this result, or from the parent loader when it is not
	 *         one of {@link #allClassNames()})
	 * @throws ClassNotFoundException when neither has it
	 */
	Class<?> load(String className) throws ClassNotFoundException;

	/**
	 * @return the only public top-level class, else the only top-level class
	 * @throws IllegalStateException when that is not one class; the message lists
	 *                               them
	 */
	Class<?> mainClass();

	/**
	 * @return the loader of these classes; its parent is the one given to the
	 *         builder
	 */
	ClassLoader classLoader();

	/**
	 * @return the bytes of a class of this result, {@code null} for another name
	 */
	byte[] classBytes(String className);
}
