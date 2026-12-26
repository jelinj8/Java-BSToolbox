package cz.bliksoft.javautils.classloader;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.JarURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.JavaFileObject.Kind;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/**
 * Compiles Java sources in memory:
 *
 * <pre>
 * CompilationResult r = new SourceCompiler().parent(loader).options("-parameters").source(text).compile();
 * r.diagnostics();
 * r.classNames();
 * Class&lt;?&gt; c = r.mainClass();
 * </pre>
 *
 * <ul>
 * <li>Package and class names come from the source; a source needs no name
 * ({@link #source(String, CharSequence)} sets one for messages only).</li>
 * <li>Every class the compiler produces (nested, anonymous, several top-level
 * classes) is kept under its own name; each result has a new class loader.</li>
 * <li>Types are resolved through the parent class loader too, so classes of
 * jars that are not on {@code java.class.path} (an application server, a Spring
 * Boot jar, an earlier result) can be used.</li>
 * </ul>
 * Needs a JDK ({@link #isAvailable()}).
 */
public class SourceCompiler {

	private ClassLoader parent = SourceCompiler.class.getClassLoader();
	private final List<File> classPath = new ArrayList<File>();
	private final List<String> options = new ArrayList<String>();
	private final List<String[]> sources = new ArrayList<String[]>();

	/**
	 * @return whether this runtime has a compiler (a JDK, not a JRE or a reduced
	 *         image)
	 */
	public static boolean isAvailable() {
		try {
			return ToolProvider.getSystemJavaCompiler() != null;
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	/**
	 * Types are resolved through this loader, and it is the parent of the result's
	 * loader.
	 */
	public SourceCompiler parent(ClassLoader loader) {
		this.parent = loader;
		return this;
	}

	public SourceCompiler classPath(List<File> entries) {
		classPath.addAll(entries);
		return this;
	}

	public SourceCompiler options(String... values) {
		options.addAll(Arrays.asList(values));
		return this;
	}

	public SourceCompiler source(CharSequence text) {
		return source("source #" + (sources.size() + 1), text);
	}

	/** @param label a name for messages, for example the file path */
	public SourceCompiler source(String label, CharSequence text) {
		sources.add(new String[] { label, text.toString() });
		return this;
	}

	/**
	 * @return messages and, when successful, the classes; a failed compilation is a
	 *         result too ({@link CompilationResult#isSuccess()})
	 * @throws IllegalStateException without a compiler
	 */
	public CompilationResult compile() {
		JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
		if (compiler == null)
			throw new IllegalStateException("There is no Java compiler in this runtime (a JRE instead of a JDK?)");
		if (sources.isEmpty())
			throw new IllegalStateException("No source to compile");
		DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<JavaFileObject>();
		StandardJavaFileManager standard = compiler.getStandardFileManager(collector, Locale.ROOT,
				Charset.forName("UTF-8"));
		LinkedHashMap<String, byte[]> output = new LinkedHashMap<String, byte[]>();
		List<SourceFile> files = new ArrayList<SourceFile>();
		for (int i = 0; i < sources.size(); i++)
			files.add(new SourceFile(i, sources.get(i)[0], sources.get(i)[1]));
		boolean success;
		try {
			if (!classPath.isEmpty()) {
				List<File> path = new ArrayList<File>(classPath);
				for (String entry : System.getProperty("java.class.path", "").split(File.pathSeparator))
					if (!entry.isEmpty())
						path.add(new File(entry));
				standard.setLocation(StandardLocation.CLASS_PATH, path);
			}
			Manager manager = new Manager(standard, parent, output);
			try {
				success = compiler.getTask(null, manager, collector, options, null, files).call();
			} finally {
				manager.close();
			}
		} catch (IOException e) {
			throw new IllegalStateException("Compiling failed: " + e, e);
		}
		List<CompilerMessage> messages = new ArrayList<CompilerMessage>();
		for (Diagnostic<? extends JavaFileObject> d : collector.getDiagnostics()) {
			CompilerMessage.Severity severity = d.getKind() == Diagnostic.Kind.ERROR ? CompilerMessage.Severity.ERROR
					: d.getKind() == Diagnostic.Kind.WARNING || d.getKind() == Diagnostic.Kind.MANDATORY_WARNING
							? CompilerMessage.Severity.WARNING
							: CompilerMessage.Severity.NOTE;
			String label = d.getSource() instanceof SourceFile ? ((SourceFile) d.getSource()).label
					: d.getSource() != null ? d.getSource().getName() : null;
			messages.add(new CompilerMessage(severity, label, d.getLineNumber(), d.getColumnNumber(),
					d.getMessage(Locale.ROOT)));
		}
		return new CompilationResult(messages, parent, output, success);
	}

	/** A source whose name fits any class: the names come from its content. */
	private static final class SourceFile extends SimpleJavaFileObject {
		final String label;
		private final String text;

		SourceFile(int index, String label, String text) {
			super(URI.create("string:///source" + index + "/Source" + index + ".java"), Kind.SOURCE);
			this.label = label;
			this.text = text;
		}

		@Override
		public boolean isNameCompatible(String simpleName, Kind kind) {
			return kind == Kind.SOURCE && !simpleName.equals("package-info") && !simpleName.equals("module-info");
		}

		@Override
		public CharSequence getCharContent(boolean ignoreEncodingErrors) {
			return text;
		}

		@Override
		public String toString() {
			return label;
		}
	}

	/** A class written by the compiler. */
	private static final class OutputClass extends SimpleJavaFileObject {
		private final String name;
		private final Map<String, byte[]> output;

		OutputClass(String name, Map<String, byte[]> output) {
			super(URI.create("mem:///" + name.replace('.', '/') + ".class"), Kind.CLASS);
			this.name = name;
			this.output = output;
		}

		@Override
		public OutputStream openOutputStream() {
			return new ByteArrayOutputStream() {
				@Override
				public void close() throws IOException {
					super.close();
					synchronized (output) {
						output.put(name, toByteArray());
					}
				}
			};
		}
	}

	/** A class of the parent loader, offered to the compiler. */
	private static final class ParentClass extends SimpleJavaFileObject {
		final String binaryName;
		private final URL url;
		private final byte[] bytes;
		private JarFile jar;
		private JarEntry entry;

		ParentClass(String binaryName, JarFile jar, JarEntry entry) {
			this(binaryName, (URL) null, (byte[]) null);
			this.jar = jar;
			this.entry = entry;
		}

		ParentClass(String binaryName, URL url, byte[] bytes) {
			// jar: URIs have no path, which SimpleJavaFileObject needs; the URL is only
			// read
			super(URI.create("parent:///" + binaryName.replace('.', '/') + ".class"), Kind.CLASS);
			this.binaryName = binaryName;
			this.url = url;
			this.bytes = bytes;
		}

		@Override
		public InputStream openInputStream() throws IOException {
			if (jar != null) // the compiler's own JarFile, closed after the compilation
				return jar.getInputStream(entry);
			return bytes != null ? new ByteArrayInputStream(bytes) : url.openStream();
		}
	}

	/**
	 * Keeps the output in memory and lists, next to {@code java.class.path}, the
	 * classes of the parent loader: folders and jars of {@link URLClassLoader}s
	 * (nested Spring Boot jars too), and results of earlier compilations.
	 */
	private static final class Manager extends ForwardingJavaFileManager<StandardJavaFileManager> {
		private final ClassLoader parent;
		private final Map<String, byte[]> output;
		/**
		 * package name to classes, of the parent loaders' class path roots; filled
		 * lazily
		 */
		private Map<String, List<ParentClass>> index;
		private final List<JarFile> opened = new ArrayList<JarFile>();

		Manager(StandardJavaFileManager standard, ClassLoader parent, Map<String, byte[]> output) {
			super(standard);
			this.parent = parent;
			this.output = output;
		}

		@Override
		public JavaFileObject getJavaFileForOutput(Location location, String className, Kind kind, FileObject sibling)
				throws IOException {
			if (kind == Kind.CLASS)
				return new OutputClass(className, output);
			return super.getJavaFileForOutput(location, className, kind, sibling);
		}

		@Override
		public Iterable<JavaFileObject> list(Location location, String packageName, Set<Kind> kinds, boolean recurse)
				throws IOException {
			Iterable<JavaFileObject> standard = super.list(location, packageName, kinds, recurse);
			if (location != StandardLocation.CLASS_PATH || !kinds.contains(Kind.CLASS) || parent == null)
				return standard;
			List<JavaFileObject> result = new ArrayList<JavaFileObject>();
			Set<String> seen = new HashSet<String>();
			for (JavaFileObject f : standard) {
				result.add(f);
				if (f.getKind() == Kind.CLASS)
					seen.add(inferBinaryName(location, f));
			}
			for (Map.Entry<String, byte[]> e : InMemoryClasses.inMemory(parent, packageName).entrySet())
				if (seen.add(e.getKey()))
					result.add(new ParentClass(e.getKey(), null, e.getValue()));
			List<ParentClass> fromRoots = index().get(packageName);
			if (fromRoots != null)
				for (ParentClass c : fromRoots)
					if (seen.add(c.binaryName))
						result.add(c);
			return result;
		}

		@Override
		public String inferBinaryName(Location location, JavaFileObject file) {
			if (file instanceof ParentClass)
				return ((ParentClass) file).binaryName;
			return super.inferBinaryName(location, file);
		}

		@Override
		public boolean hasLocation(Location location) {
			return location == StandardLocation.CLASS_PATH || super.hasLocation(location);
		}

		private Map<String, List<ParentClass>> index() {
			if (index != null)
				return index;
			index = new HashMap<String, List<ParentClass>>();
			Set<String> roots = new HashSet<String>();
			for (String entry : System.getProperty("java.class.path", "").split(File.pathSeparator))
				if (!entry.isEmpty())
					roots.add(new File(entry).getAbsoluteFile().toURI().toString());
			List<URL> urls = new ArrayList<URL>();
			for (ClassLoader l = parent; l != null; l = l.getParent())
				if (l instanceof URLClassLoader)
					urls.addAll(Arrays.asList(((URLClassLoader) l).getURLs()));
			for (URL url : urls) {
				try {
					if (roots.contains(url.toString()))
						continue; // already on the standard class path
					indexRoot(url);
				} catch (IOException | RuntimeException e) {
					// an entry that cannot be read is skipped, as javac does with a missing one
				}
			}
			return index;
		}

		private void indexRoot(URL url) throws IOException {
			if ("file".equals(url.getProtocol())) {
				File file;
				try {
					file = new File(url.toURI());
				} catch (URISyntaxException e) {
					file = new File(url.getPath());
				}
				if (file.isDirectory())
					indexFolder(file, file, url);
				else if (file.isFile()) {
					JarFile jar = new JarFile(file);
					opened.add(jar);
					indexJar(jar, new URL("jar:" + url + "!/"));
				}
				return;
			}
			String text = url.toString();
			URL jarUrl = new URL(
					text.startsWith("jar:") ? (text.endsWith("!/") ? text : text + "!/") : "jar:" + text + "!/");
			URLConnection connection = jarUrl.openConnection();
			if (connection instanceof JarURLConnection) {
				connection.setUseCaches(false);
				JarFile jar = ((JarURLConnection) connection).getJarFile();
				opened.add(jar);
				indexJar(jar, jarUrl);
			}
		}

		private void indexFolder(File root, File folder, URL rootUrl) throws IOException {
			File[] children = folder.listFiles();
			if (children == null)
				return;
			for (File child : children) {
				if (child.isDirectory())
					indexFolder(root, child, rootUrl);
				else if (child.getName().endsWith(".class")) {
					String relative = root.toURI().relativize(child.toURI()).getPath();
					add(relative, child.toURI().toURL());
				}
			}
		}

		private void indexJar(JarFile jar, URL jarUrl) throws IOException {
			Enumeration<JarEntry> entries = jar.entries();
			while (entries.hasMoreElements()) {
				JarEntry e = entries.nextElement();
				if (!e.isDirectory() && e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/"))
					add(e.getName(), jar, e);
			}
		}

		private void add(String path, JarFile jar, JarEntry entry) {
			String name = name(path);
			if (name != null)
				list(name).add(new ParentClass(name, jar, entry));
		}

		private void add(String path, URL url) {
			String name = name(path);
			if (name != null)
				list(name).add(new ParentClass(name, url, null));
		}

		private static String name(String path) {
			String name = path.substring(0, path.length() - 6).replace('/', '.');
			return name.endsWith("module-info") || name.endsWith("package-info") ? null : name;
		}

		private List<ParentClass> list(String name) {
			int dot = name.lastIndexOf('.');
			String pkg = dot < 0 ? "" : name.substring(0, dot);
			List<ParentClass> list = index.get(pkg);
			if (list == null)
				index.put(pkg, list = new ArrayList<ParentClass>());
			return list;
		}

		@Override
		public void close() throws IOException {
			try {
				super.close();
			} finally {
				for (JarFile jar : opened)
					try {
						jar.close();
					} catch (IOException e) {
						// closing only
					}
				opened.clear();
			}
		}
	}
}
