package cz.bliksoft.javautils.xmlfilesystem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import cz.bliksoft.javautils.exceptions.InitializationException;
import cz.bliksoft.javautils.modules.Modules;

/**
 * {@link FileSystem#importXmlStrict} throws where {@code importXml} only logs,
 * and {@link Modules#reset()} forgets the modules.
 */
class StrictImportTest {

	private static InputStream xml(String content) {
		return new ByteArrayInputStream(("<root>" + content + "</root>").getBytes(StandardCharsets.UTF_8));
	}

	/** A folder of its own, the filesystem is shared by all tests. */
	private static String folder() {
		return "strict" + UUID.randomUUID().toString().replace("-", "");
	}

	@Test
	void aDetachedDocumentStaysOutOfTheFilesystem() {
		String name = folder();
		FileObject root = FileSystem.parseDetached(
				xml("<file name=\"" + name + "\"><attribute name=\"x\" value=\"1\"/><file name=\"child\"/></file>"),
				"detached.xml");
		assertEquals("1", root.getFile(name).getAttribute("x"));
		assertNotNull(root.getFile(name + "/child"));
		assertEquals(null, FileSystem.getFile(name));
		InitializationException e = assertThrows(InitializationException.class,
				() -> FileSystem.parseDetached(xml("<file name=\"a\">"), "broken-detached.xml"));
		assertTrue(e.getMessage().contains("broken-detached.xml"), e.getMessage());
	}

	@Test
	void aMalformedDocumentFailsWithItsPosition() {
		String name = folder();
		InitializationException e = assertThrows(InitializationException.class, () -> FileSystem.getDefault()
				.importXmlStrict(xml("<file name=\"" + name + "\">\n<file name=\"a\"></file>"), "broken.xml"));
		assertTrue(e.getMessage().contains("broken.xml[2:"), e.getMessage());

		FileSystem.getDefault().importXml(xml("<file name=\"" + name + "\"><file"), "lenient.xml"); // only logged
	}

	@Test
	void changingTheTypeNeedsReplace() {
		String name = folder();
		FileSystem fs = FileSystem.getDefault();
		fs.importXmlStrict(xml("<file name=\"" + name + "\"><file name=\"r\" type=\"a\"/></file>"), "first");
		InitializationException e = assertThrows(InitializationException.class, () -> fs
				.importXmlStrict(xml("<file name=\"" + name + "\"><file name=\"r\" type=\"b\"/></file>"), "second"));
		assertTrue(e.getMessage().contains("replace"), e.getMessage());
		assertEquals("a", FileSystem.getFile(name + "/r").getType());

		fs.importXml(
				xml("<file name=\"" + name
						+ "\"><file name=\"r\" type=\"b\"><attribute name=\"x\" value=\"1\"/></file></file>"),
				"lenient");
		assertEquals("a", FileSystem.getFile(name + "/r").getType());
		assertEquals("1", FileSystem.getFile(name + "/r").getAttribute("x"));

		fs.importXmlStrict(xml("<file name=\"" + name + "\"><file name=\"r\" type=\"b\" replace=\"true\"/></file>"),
				"third");
		assertEquals("b", FileSystem.getFile(name + "/r").getType());
	}

	@Test
	void aMissingClasspathResourceFails() {
		assertThrows(InitializationException.class,
				() -> FileSystem.getDefault().importXmlStrict(xml("<classpath path=\"no/such/file.xml\"/>"), "cp"));
	}

	@Test
	void resetForgetsTheModules() {
		Modules.enableModule("*");
		Modules.loadModules();
		assertNotNull(Modules.getModules());
		Modules.reset();
		assertTrue(Modules.getModules().isEmpty());
		Modules.reset(); // twice is harmless
	}

	/** After a reset, importing the same resource again is no merge into the old files. */
	@Test
	void resetStartsAnEmptyFilesystem() {
		String name = folder();
		String content = "<file name=\"" + name + "\" id=\"" + name + "\"><file name=\"a\"/></file>";
		FileSystem.getDefault().importXml(xml(content), "again.xml");
		assertNotNull(FileSystem.getRoot().getFile(name + "/a"));
		FileSystem.reset();
		assertNull(FileSystem.getRoot().getFile(name));
		assertNull(FileObject.getFileByID(name));
		FileSystem.getDefault().importXml(xml(content), "again.xml");
		assertNotNull(FileSystem.getRoot().getFile(name + "/a"));
	}
}
