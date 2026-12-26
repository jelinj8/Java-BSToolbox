package cz.bliksoft.javautils.classloader;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The shared implementation of {@link LoadedClasses}. */
class InMemoryClasses implements LoadedClasses {

	private final InMemoryClassLoader loader;
	private final List<String> topLevel;
	private final Set<String> all;

	/** @param classes binary name to bytes, in the order found */
	InMemoryClasses(ClassLoader parent, LinkedHashMap<String, byte[]> classes) {
		this.loader = new InMemoryClassLoader(parent, new LinkedHashMap<String, byte[]>(classes));
		this.all = Collections.unmodifiableSet(new LinkedHashSet<String>(classes.keySet()));
		this.topLevel = Collections.unmodifiableList(topLevel(classes.keySet()));
	}

	/**
	 * A name is nested when the part before one of its {@code $} is a class of the
	 * result too.
	 */
	static List<String> topLevel(Set<String> names) {
		List<String> result = new ArrayList<String>();
		for (String name : names)
			if (outer(name, names) == null)
				result.add(name);
		return result;
	}

	static String outer(String name, Set<String> names) {
		for (int i = name.lastIndexOf('$'); i > 0; i = name.lastIndexOf('$', i - 1))
			if (names.contains(name.substring(0, i)))
				return name.substring(0, i);
		return null;
	}

	@Override
	public List<String> classNames() {
		return topLevel;
	}

	@Override
	public Set<String> allClassNames() {
		return all;
	}

	@Override
	public Class<?> load(String className) throws ClassNotFoundException {
		return Class.forName(className, false, loader);
	}

	@Override
	public Class<?> mainClass() {
		List<String> publicOnes = new ArrayList<String>();
		for (String name : topLevel) {
			byte[] bytes = loader.bytes(name);
			if (bytes != null && Modifier.isPublic(ClassFileInfo.parse(bytes).accessFlags()))
				publicOnes.add(name);
		}
		List<String> candidates = publicOnes.size() == 1 ? publicOnes : topLevel;
		if (candidates.size() != 1)
			throw new IllegalStateException(
					"Not one main class: " + (publicOnes.isEmpty() ? topLevel : publicOnes) + "; choose one by name");
		try {
			return load(candidates.get(0));
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
	}

	@Override
	public ClassLoader classLoader() {
		return loader;
	}

	@Override
	public byte[] classBytes(String className) {
		byte[] bytes = loader.bytes(className);
		return bytes == null ? null : bytes.clone();
	}

	/** @return the classes of the package in the chain of loaders created here */
	static Map<String, byte[]> inMemory(ClassLoader loader, String packageName) {
		Map<String, byte[]> result = new LinkedHashMap<String, byte[]>();
		for (ClassLoader l = loader; l != null; l = l.getParent())
			if (l instanceof InMemoryClassLoader)
				for (String name : ((InMemoryClassLoader) l).names()) {
					int dot = name.lastIndexOf('.');
					String pkg = dot < 0 ? "" : name.substring(0, dot);
					if (pkg.equals(packageName) && !result.containsKey(name))
						result.put(name, ((InMemoryClassLoader) l).bytes(name));
				}
		return result;
	}
}
