package cz.bliksoft.javautils.classloader;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Loads precompiled classes into a class loader of their own:
 *
 * <pre>
 * LoadedClasses r = new ClassFileLoader().parent(loader).addFolder(dir).addJar(jar).add(bytes).load();
 * Class&lt;?&gt; c = r.load("app.Price");
 * </pre>
 *
 * Names are read from the class files, so file and folder names do not matter.
 * Before anything is defined, {@link #load()} checks that every entry is a class
 * file of a version this JVM reads, that no name is there twice, that no class is
 * in {@code java.*}, and that the nested and anonymous classes a class refers to
 * ({@code Outer$1}) are present. A new loader is created on every call. Works
 * without a compiler (a JRE).
 */
public class ClassFileLoader {

	private ClassLoader parent = ClassFileLoader.class.getClassLoader();
	private final List<Entry> entries = new ArrayList<Entry>();

	private static final class Entry {
		final String label;
		final byte[] bytes;

		Entry(String label, byte[] bytes) {
			this.label = label;
			this.bytes = bytes;
		}
	}

	/** Types not among the added classes come from this loader. */
	public ClassFileLoader parent(ClassLoader loader) {
		this.parent = loader;
		return this;
	}

	public ClassFileLoader add(byte[] classFile) {
		return add("bytes #" + (entries.size() + 1), classFile);
	}

	/** @param label where the bytes come from, only for messages */
	public ClassFileLoader add(String label, byte[] classFile) {
		entries.add(new Entry(label, classFile.clone()));
		return this;
	}

	/** Every {@code *.class} below the folder, in any folder structure. */
	public ClassFileLoader addFolder(Path folder) throws IOException {
		List<Path> files;
		Stream<Path> walk = Files.walk(folder);
		try {
			files = walk.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".class")).sorted()
					.collect(Collectors.toList());
		} finally {
			walk.close();
		}
		for (Path file : files)
			add(file.toString(), Files.readAllBytes(file));
		return this;
	}

	/**
	 * The classes of a jar; {@code module-info}, the manifest's class path and the
	 * versioned entries of a multi-release jar are not used.
	 */
	public ClassFileLoader addJar(File jar) throws IOException {
		JarFile file = new JarFile(jar);
		try {
			Enumeration<JarEntry> all = file.entries();
			while (all.hasMoreElements()) {
				JarEntry e = all.nextElement();
				if (e.isDirectory() || !e.getName().endsWith(".class") || e.getName().startsWith("META-INF/"))
					continue;
				InputStream in = file.getInputStream(e);
				try {
					add(jar.getName() + "!/" + e.getName(), readAll(in));
				} finally {
					in.close();
				}
			}
		} finally {
			file.close();
		}
		return this;
	}

	/** Entries of a jar given as bytes, for example a jar read from a database. */
	public ClassFileLoader addJar(String label, byte[] jar) throws IOException {
		java.util.jar.JarInputStream in = new java.util.jar.JarInputStream(new java.io.ByteArrayInputStream(jar));
		try {
			for (JarEntry e = in.getNextJarEntry(); e != null; e = in.getNextJarEntry())
				if (!e.isDirectory() && e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/"))
					add(label + "!/" + e.getName(), readAll(in));
		} finally {
			in.close();
		}
		return this;
	}

	/**
	 * @throws ClassFileException with every problem found; nothing is defined then
	 */
	public LoadedClasses load() {
		List<String> problems = new ArrayList<String>();
		LinkedHashMap<String, byte[]> classes = new LinkedHashMap<String, byte[]>();
		Map<String, String> labels = new LinkedHashMap<String, String>();
		Map<String, ClassFileInfo> infos = new LinkedHashMap<String, ClassFileInfo>();
		int runtime = ClassFileInfo.runtimeMajorVersion();
		for (Entry entry : entries) {
			ClassFileInfo info;
			try {
				info = ClassFileInfo.parse(entry.bytes);
			} catch (IllegalArgumentException e) {
				problems.add(entry.label + ": " + e.getMessage());
				continue;
			}
			if (info.isInfo())
				continue;
			if (info.majorVersion() > runtime) {
				problems.add(entry.label + ": " + info.name() + " is compiled for Java "
						+ ClassFileInfo.javaVersion(info.majorVersion()) + " (class file " + info.majorVersion()
						+ "), this JVM reads Java " + ClassFileInfo.javaVersion(runtime) + " (" + runtime + ")");
				continue;
			}
			if (info.name().startsWith("java.")) {
				problems.add(entry.label + ": " + info.name() + " is in a java.* package");
				continue;
			}
			if (classes.containsKey(info.name())) {
				problems.add(entry.label + ": " + info.name() + " is also in " + labels.get(info.name()));
				continue;
			}
			classes.put(info.name(), entry.bytes);
			labels.put(info.name(), entry.label);
			infos.put(info.name(), info);
		}
		for (ClassFileInfo info : infos.values()) {
			String top = topOf(info.name());
			for (String ref : info.referencedClasses())
				if (ref.startsWith(top + "$") && !classes.containsKey(ref))
					problems.add(labels.get(info.name()) + ": " + info.name() + " needs " + ref
							+ ", which is not among the classes");
		}
		if (!problems.isEmpty())
			throw new ClassFileException(problems);
		return new InMemoryClasses(parent, classes);
	}

	private static String topOf(String name) {
		int dollar = name.indexOf('$', name.lastIndexOf('.') + 1);
		return dollar > 0 ? name.substring(0, dollar) : name;
	}

	static byte[] readAll(InputStream in) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		for (int n; (n = in.read(buffer)) > 0;)
			out.write(buffer, 0, n);
		return out.toByteArray();
	}
}
