package cz.bliksoft.javautils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import cz.bliksoft.javautils.classloader.CompilationResult;
import cz.bliksoft.javautils.classloader.SourceCompiler;

/**
 * ClasspathUtils.forName: classes of a child class loader set as the context
 * class loader.
 */
class ClasspathUtilsTest {

	@TempDir
	Path temp;

	@Test
	void classesAreFoundThroughTheContextClassLoader() throws Exception {
		CompilationResult r = new SourceCompiler().source("package hidden; public class Plugin {}").compile();
		assertTrue(r.isSuccess(), r.diagnostics().toString());
		File f = temp.resolve("hidden/Plugin.class").toFile();
		f.getParentFile().mkdirs();
		Files.write(f.toPath(), r.classBytes("hidden.Plugin"));

		assertThrows(ClassNotFoundException.class, () -> ClasspathUtils.forName("hidden.Plugin"));
		ClassLoader previous = Thread.currentThread().getContextClassLoader();
		try (URLClassLoader modules = new URLClassLoader(new URL[] { temp.toUri().toURL() },
				ClasspathUtils.class.getClassLoader())) {
			Thread.currentThread().setContextClassLoader(modules);
			Class<?> c = ClasspathUtils.forName("hidden.Plugin");
			assertSame(modules, c.getClassLoader());
			// classes of the library itself are still found
			assertEquals(String.class, ClasspathUtils.forName("java.lang.String"));
			assertSame(ClasspathUtils.class, ClasspathUtils.forName(ClasspathUtils.class.getName()));
		} finally {
			Thread.currentThread().setContextClassLoader(previous);
		}
	}
}
