package cz.bliksoft.javautils.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.xml.transform.TransformerFactory;
import javax.xml.transform.TransformerFactoryConfigurationError;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.xml.sax.SAXException;

class XmlUtilsStrictTest {

	private static final String FACTORY_PROPERTY = "javax.xml.transform.TransformerFactory";

	@Test
	void strictParsingIsNamespaceAware() throws Exception {
		Document d = XmlUtils.convertStringToDocumentStrict("<a:r xmlns:a='urn:a'>&lt;x</a:r>");
		assertEquals("urn:a", d.getDocumentElement().getNamespaceURI());
		assertEquals("<x", XmlUtils.convertStringToNodeStrict("<r>&lt;x</r>").getTextContent());
	}

	@Test
	void strictParsingRefusesMalformedText() {
		for (String s : new String[] { "", "text", "<a>", "<a></b>", "<a/><b/>", "<a:b/>" })
			assertThrows(SAXException.class, () -> XmlUtils.convertStringToDocumentStrict(s), s);
	}

	@Test
	void strictParsingRefusesDtd(@TempDir Path dir) throws Exception {
		Path file = Files.write(dir.resolve("f.txt"), "content".getBytes("UTF-8"));
		String external = "<!DOCTYPE r [<!ENTITY e SYSTEM '" + file.toUri() + "'>]><r>&e;</r>";
		assertThrows(SAXException.class, () -> XmlUtils.convertStringToDocumentStrict(external));
		assertThrows(SAXException.class,
				() -> XmlUtils.convertStringToNodeStrict("<!DOCTYPE r [<!ENTITY e 'x'>]><r>&e;</r>"));
		// the original method stays compatible
		assertEquals("content", XmlUtils.convertStringToDocument(external).getDocumentElement().getTextContent());
	}

	@Test
	void serializationIgnoresOtherTransformers() throws Exception {
		Document d = XmlUtils.convertStringToDocument("<r><i>1</i></r>");
		String expected = XmlUtils.prettyPrintXml(d);
		String original = System.getProperty(FACTORY_PROPERTY);
		System.setProperty(FACTORY_PROPERTY, "missing.TransformerFactoryImpl");
		try {
			assertThrows(TransformerFactoryConfigurationError.class, TransformerFactory::newInstance);
			assertEquals(expected, XmlUtils.prettyPrintXml(d));
			assertTrue(XmlUtils.getStringFromNode(d).contains("<i>1</i>"));
		} finally {
			if (original == null)
				System.clearProperty(FACTORY_PROPERTY);
			else
				System.setProperty(FACTORY_PROPERTY, original);
		}
	}

	@Test
	void transformsWithGivenOrDefaultFactory() throws Exception {
		String xslt = "<xsl:stylesheet version='1.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
				+ "<xsl:output method='text'/><xsl:param name='p'/>"
				+ "<xsl:template match='/'><xsl:value-of select='concat(r, $p)'/></xsl:template></xsl:stylesheet>";
		java.util.Map<String, Object> params = java.util.Collections.singletonMap("p", "!");
		StringWriter w1 = new StringWriter();
		XmlUtils.transform(new StreamSource(new StringReader("<r>a</r>")), new StreamSource(new StringReader(xslt)),
				new StreamResult(w1), params);
		assertEquals("a!", w1.toString());
		StringWriter w2 = new StringWriter();
		XmlUtils.transform(TransformerFactory.newInstance(), new StreamSource(new StringReader("<r>b</r>")),
				new StreamSource(new StringReader(xslt)), new StreamResult(w2), params);
		assertEquals("b!", w2.toString());
		assertFalse(w2.toString().contains("<"));
	}

}
