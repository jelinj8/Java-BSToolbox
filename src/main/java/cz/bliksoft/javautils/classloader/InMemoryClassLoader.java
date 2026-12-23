package cz.bliksoft.javautils.classloader;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * Defines classes from bytes kept in memory. Parent first: a class that the
 * parent also has is taken from the parent.
 */
final class InMemoryClassLoader extends ClassLoader {

	static {
		registerAsParallelCapable();
	}

	private final Map<String, byte[]> classes;

	InMemoryClassLoader(ClassLoader parent, Map<String, byte[]> classes) {
		super(parent);
		this.classes = classes;
	}

	@Override
	protected Class<?> findClass(String name) throws ClassNotFoundException {
		byte[] bytes = classes.get(name);
		if (bytes == null)
			throw new ClassNotFoundException(name);
		return defineClass(name, bytes, 0, bytes.length);
	}

	@Override
	public java.io.InputStream getResourceAsStream(String name) {
		java.io.InputStream parent = super.getResourceAsStream(name);
		if (parent != null || !name.endsWith(".class"))
			return parent;
		byte[] bytes = classes.get(name.substring(0, name.length() - 6).replace('/', '.'));
		return bytes != null ? new java.io.ByteArrayInputStream(bytes) : null;
	}

	byte[] bytes(String name) {
		return classes.get(name);
	}

	Set<String> names() {
		return Collections.unmodifiableSet(classes.keySet());
	}
}
