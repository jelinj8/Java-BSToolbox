package cz.bliksoft.javautils.classloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import java.util.concurrent.Callable;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * mod-code.md 3.1, 3.2 and 11.1: every row of the table of the old loader
 * works.
 */
class SourceCompilerTest {

	@TempDir
	Path temp;

	private static Object call(Class<?> c) throws Exception {
		java.lang.reflect.Constructor<?> constructor = c.getDeclaredConstructor();
		constructor.setAccessible(true); // also package-private classes
		return ((Callable<?>) constructor.newInstance()).call();
	}

	private static CompilationResult compile(String... sources) {
		SourceCompiler compiler = new SourceCompiler();
		for (String s : sources)
			compiler.source(s);
		CompilationResult r = compiler.compile();
		assertTrue(r.isSuccess(), String.valueOf(r.diagnostics()));
		return r;
	}

	@Test
	void oneClassWithALambda() throws Exception {
		CompilationResult r = compile(
				"package app; import java.util.concurrent.Callable; import java.util.function.Supplier;"
						+ " public class Price implements Callable<Object> { public Object call() {"
						+ " Supplier<String> s = () -> \"lambda\"; return s.get(); } }");
		assertEquals(Arrays.asList("app.Price"), r.classNames());
		assertEquals("lambda", call(r.mainClass()));
	}

	@Test
	void anonymousNestedClassesAndASwitchOverAnEnum() throws Exception {
		CompilationResult r = compile("package app; import java.util.concurrent.Callable;"
				+ " public class Outer implements Callable<Object> {" + "  enum Color { RED, GREEN }"
				+ "  static class Inner { String v() { return \"inner\"; } }" + "  public Object call() {"
				+ "   Runnable anon = new Runnable() { public void run() {} }; anon.run();"
				+ "   String c; switch (Color.GREEN) { case RED: c = \"r\"; break; default: c = \"g\"; }"
				+ "   return new Inner().v() + c; } }");
		assertEquals(Arrays.asList("app.Outer"), r.classNames(), "nested ones are not top-level");
		assertTrue(r.allClassNames().contains("app.Outer$Inner"), r.allClassNames().toString());
		assertTrue(r.allClassNames().contains("app.Outer$1"), r.allClassNames().toString());
		assertEquals("innerg", call(r.mainClass()));
	}

	@Test
	void aRecordWhereTheRuntimeHasThem() throws Exception {
		if (ClassFileInfo.runtimeMajorVersion() < 60)
			return; // Java 16+
		CompilationResult r = compile(
				"package app; public class Holder implements java.util.concurrent.Callable<Object> {"
						+ " record Point(int x, int y) {} public Object call() { return new Point(1, 2).toString(); } }");
		assertEquals("Point[x=1, y=2]", call(r.mainClass()));
	}

	@Test
	void aSecondTopLevelClassInTheSameSource() throws Exception {
		CompilationResult r = compile(
				"package app; public class First implements java.util.concurrent.Callable<Object> {"
						+ " public Object call() { return new Second().v(); } } class Second { String v() { return \"second\"; } }");
		assertEquals(Arrays.asList("app.First", "app.Second"), r.classNames());
		assertEquals("app.First", r.mainClass().getName(), "the public one");
		assertEquals("second", call(r.mainClass()));
	}

	@Test
	void aChangedSourceUnderTheSameNameGivesTheNewClass() throws Exception {
		String v1 = "package app; public class V implements java.util.concurrent.Callable<Object> {"
				+ " public Object call() { return 1; } }";
		Class<?> first = compile(v1).mainClass();
		Class<?> second = compile(v1.replace("return 1", "return 2")).mainClass();
		assertEquals(1, call(first));
		assertEquals(2, call(second));
		StringSourceClassLoader<Callable<Object>> loader = new StringSourceClassLoader<Callable<Object>>();
		assertEquals(1, loader.createNewInstance("app.V", v1).call());
		assertEquals(2, loader.createNewInstance("app.V", v1.replace("return 1", "return 2")).call(),
				"the cache compares the source");
		assertSame(loader.createNewInstance("app.V", v1).getClass(), loader.createNewInstance("app.V", v1).getClass());
	}

	@Test
	void namesComeFromTheSource() throws Exception {
		CompilationResult noPackage = compile("class Hidden implements java.util.concurrent.Callable<Object> {"
				+ " public Object call() { return \"default package\"; } }");
		assertEquals(Arrays.asList("Hidden"), noPackage.classNames());
		assertEquals("default package", call(noPackage.mainClass()), "no public class: the only one");
		CompilationResult comments = compile("/* licence */\n// more\npackage a.b.c;\n"
				+ "public class Deep implements java.util.concurrent.Callable<Object> { public Object call() { return 3; } }");
		assertEquals("a.b.c.Deep", comments.mainClass().getName());
		StringSourceClassLoader<Object> old = new StringSourceClassLoader<Object>();
		assertEquals("a.b.c.Deep", old.compileAndLoad(null, "package a.b.c; public class Deep {}").getName(),
				"the old API without a class name");
		assertEquals("a.b.c.Deep", old.compileAndLoad("a.b.c.Deep", "package a.b.c; public class Deep {}").getName());
	}

	@Test
	void severalSourcesThatUseEachOther() throws Exception {
		CompilationResult r = new SourceCompiler()
				.source("A.java",
						"package x; public class A implements java.util.concurrent.Callable<Object> {"
								+ " public Object call() { return y.z.B.twice(21); } }")
				.source("B.java", "package y.z; public class B { public static int twice(int v) { return v * 2; } }")
				.source("C.java", "package x; import y.z.B; class C { int v = B.twice(1); }").compile();
		assertTrue(r.isSuccess(), r.diagnostics().toString());
		assertEquals(Arrays.asList("x.A", "y.z.B", "x.C"), r.classNames());
		assertEquals(42, call(r.load("x.A")));
	}

	@Test
	void messagesHaveLineAndColumn() {
		CompilationResult r = new SourceCompiler()
				.source("broken/Price.java", "package app;\npublic class Price {\n" + "  int v = \"text\";\n}\n")
				.compile();
		assertFalse(r.isSuccess());
		CompilerMessage error = r.errors().get(0);
		assertEquals("broken/Price.java", error.source());
		assertEquals(3, error.line());
		assertEquals(11, error.column());
		assertTrue(error.message().contains("String"), error.message());
		assertThrows(IllegalStateException.class, r::mainClass);
	}

	@Test
	void typesThatOnlyTheParentLoaderKnows() throws Exception {
		// a library compiled into a folder and a jar that are not on java.class.path
		CompilationResult lib = compile(
				"package lib; public class Tax { public static int of(int v) { return v / 10; } }");
		File folder = temp.resolve("classes").toFile();
		File file = new File(folder, "lib/Tax.class");
		file.getParentFile().mkdirs();
		Files.write(file.toPath(), lib.classBytes("lib.Tax"));
		File jar = temp.resolve("lib.jar").toFile();
		JarOutputStream out = new JarOutputStream(new FileOutputStream(jar));
		out.putNextEntry(new JarEntry("lib/Tax.class")); // no directory entries
		out.write(lib.classBytes("lib.Tax"));
		out.close();
		String user = "package app; public class UsesTax implements java.util.concurrent.Callable<Object> {"
				+ " public Object call() { return lib.Tax.of(500); } }";
		assertFalse(new SourceCompiler().source(user).compile().isSuccess(), "not on the class path");
		for (File root : new File[] { folder, jar }) {
			URLClassLoader parent = new URLClassLoader(new URL[] { root.toURI().toURL() }, getClass().getClassLoader());
			try {
				CompilationResult r = new SourceCompiler().parent(parent).source(user).compile();
				assertTrue(r.isSuccess(), root + ": " + r.diagnostics());
				assertEquals(50, call(r.mainClass()));
				assertSame(parent.loadClass("lib.Tax"), r.load("lib.Tax"), "the parent's class, not a copy");
			} finally {
				parent.close();
			}
		}
		// an earlier result as the parent
		CompilationResult chained = new SourceCompiler().parent(lib.classLoader()).source(user).compile();
		assertTrue(chained.isSuccess(), chained.diagnostics().toString());
		assertEquals(50, call(chained.mainClass()));
	}

	@Test
	void eachResultHasItsOwnLoaderAndOptionsAreUsed() throws Exception {
		String source = "package app; public class P { public void m(int price) {} }";
		CompilationResult a = new SourceCompiler().options("-parameters").source(source).compile();
		CompilationResult b = new SourceCompiler().source(source).compile();
		assertNotSame(a.classLoader(), b.classLoader());
		assertEquals("price", a.mainClass().getMethod("m", int.class).getParameters()[0].getName());
		assertEquals("arg0", b.mainClass().getMethod("m", int.class).getParameters()[0].getName());
	}

	@Test
	void manyRecompilationsKeepNoFilesOpen() throws Exception {
		CompilationResult lib = compile("package lib; public class K { public static int v() { return 7; } }");
		File jar = temp.resolve("k.jar").toFile();
		JarOutputStream out = new JarOutputStream(new FileOutputStream(jar));
		out.putNextEntry(new JarEntry("lib/K.class"));
		out.write(lib.classBytes("lib.K"));
		out.close();
		URLClassLoader parent = new URLClassLoader(new URL[] { jar.toURI().toURL() }, getClass().getClassLoader());
		for (int i = 0; i < 200; i++) {
			CompilationResult r = new SourceCompiler().parent(parent)
					.source("package app; public class R" + " { int v = lib.K.v() + " + i + "; }").compile();
			assertTrue(r.isSuccess(), r.diagnostics().toString());
		}
		parent.close();
		assertTrue(jar.delete(), "the jar is not held open (Windows refuses to delete an open file)");
	}

}
