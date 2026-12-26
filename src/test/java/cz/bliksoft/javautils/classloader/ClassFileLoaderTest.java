package cz.bliksoft.javautils.classloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** mod-code.md 3.4 and 11.11: precompiled classes. */
class ClassFileLoaderTest {

	@TempDir
	Path temp;

	private static final String OUTER = "package app; import java.util.concurrent.Callable;"
			+ " public class Outer implements Callable<Object> {"
			+ "  static class Inner { String v() { return \"inner\"; } }"
			+ "  public Object call() { Runnable r = new Runnable() { public void run() {} }; r.run();"
			+ "   return new Inner().v() + Helper.mark(); } }"
			+ " class Helper { static String mark() { return \"!\"; } }";

	private static CompilationResult compiled() {
		CompilationResult r = new SourceCompiler().source(OUTER).compile();
		assertTrue(r.isSuccess(), r.diagnostics().toString());
		return r;
	}

	private static Object call(Class<?> c) throws Exception {
		return ((Callable<?>) c.getDeclaredConstructor().newInstance()).call();
	}

	@Test
	void namesComeFromTheBytesInAnyFolderLayout() throws Exception {
		CompilationResult r = compiled();
		int i = 0;
		for (String name : r.allClassNames()) {
			File f = temp.resolve("x" + (i % 2) + "/file" + i++ + ".class").toFile();
			f.getParentFile().mkdirs();
			Files.write(f.toPath(), r.classBytes(name));
		}
		LoadedClasses loaded = new ClassFileLoader().addFolder(temp).load();
		assertEquals(new java.util.TreeSet<String>(r.allClassNames()),
				new java.util.TreeSet<String>(loaded.allClassNames()));
		assertTrue(loaded.classNames().containsAll(Arrays.asList("app.Outer", "app.Helper")),
				loaded.classNames().toString());
		assertEquals("app.Outer", loaded.mainClass().getName());
		assertEquals("inner!", call(loaded.mainClass()));
	}

	@Test
	void aJarFileAndJarBytes() throws Exception {
		CompilationResult r = compiled();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		JarOutputStream out = new JarOutputStream(bytes);
		for (String name : r.allClassNames()) {
			out.putNextEntry(new JarEntry("any/where/" + name + ".class"));
			out.write(r.classBytes(name));
		}
		out.putNextEntry(new JarEntry("META-INF/versions/99/app/Outer.class"));
		out.write(new byte[] { 1, 2, 3 });
		out.close();
		File jar = temp.resolve("code.jar").toFile();
		FileOutputStream file = new FileOutputStream(jar);
		file.write(bytes.toByteArray());
		file.close();
		assertEquals("inner!", call(new ClassFileLoader().addJar(jar).load().load("app.Outer")));
		assertEquals("inner!", call(new ClassFileLoader().addJar("db row 7", bytes.toByteArray()).load().mainClass()));
		assertTrue(jar.delete(), "closed");
	}

	@Test
	void aMissingNestedClassIsReportedAtLoad() {
		CompilationResult r = compiled();
		ClassFileLoader loader = new ClassFileLoader();
		for (String name : r.allClassNames())
			if (!name.equals("app.Outer$1"))
				loader.add(name + ".class", r.classBytes(name));
		ClassFileException e = assertThrows(ClassFileException.class, loader::load);
		assertTrue(e.getMessage().contains("app.Outer needs app.Outer$1"), e.getMessage());
	}

	@Test
	void aClassForANewerJavaIsRefusedWithBothVersions() {
		byte[] bytes = compiled().classBytes("app.Helper");
		bytes[6] = 0;
		bytes[7] = (byte) 99; // major version 99 = Java 55
		ClassFileException e = assertThrows(ClassFileException.class,
				() -> new ClassFileLoader().add("Helper.class", bytes).load());
		assertTrue(e.getMessage().contains("compiled for Java 55 (class file 99)"), e.getMessage());
		assertTrue(
				e.getMessage().contains(
						"this JVM reads Java " + ClassFileInfo.javaVersion(ClassFileInfo.runtimeMajorVersion())),
				e.getMessage());
	}

	@Test
	void notAClassFileAndDuplicatesListEveryProblem() {
		byte[] helper = compiled().classBytes("app.Helper");
		ClassFileException e = assertThrows(ClassFileException.class, () -> new ClassFileLoader()
				.add("text.class", "not a class".getBytes()).add("a.class", helper).add("b.class", helper).load());
		assertEquals(2, e.problems().size(), e.problems().toString());
		assertTrue(e.problems().get(0).startsWith("text.class: Not a class file"), e.problems().toString());
		assertTrue(e.problems().get(1).contains("app.Helper is also in a.class"), e.problems().toString());
	}

	@Test
	void classesOfTheParentWinAndSourcesCompileAgainstLoadedClasses() throws Exception {
		CompilationResult lib = new SourceCompiler()
				.source("package lib; public class Rate { public static int percent() { return 21; } }").compile();
		LoadedClasses loaded = new ClassFileLoader().add(lib.classBytes("lib.Rate")).load();
		CompilationResult user = new SourceCompiler().parent(loaded.classLoader())
				.source("package app; public class Vat implements java.util.concurrent.Callable<Object> {"
						+ " public Object call() { return lib.Rate.percent(); } }")
				.compile();
		assertTrue(user.isSuccess(), user.diagnostics().toString());
		assertEquals(21, call(user.mainClass()));
		// a class that the parent has is the parent's
		LoadedClasses shadow = new ClassFileLoader().parent(loaded.classLoader()).add(lib.classBytes("lib.Rate"))
				.load();
		assertEquals(loaded.load("lib.Rate"), shadow.load("lib.Rate"));
	}

	@Test
	void classFileInfoReadsTheName() {
		CompilationResult r = compiled();
		ClassFileInfo info = ClassFileInfo.parse(r.classBytes("app.Outer$Inner"));
		assertEquals("app.Outer$Inner", info.name());
		assertTrue(info.majorVersion() >= 52);
		assertTrue(ClassFileInfo.parse(r.classBytes("app.Outer")).referencedClasses().contains("app.Outer$1"));
	}
}
