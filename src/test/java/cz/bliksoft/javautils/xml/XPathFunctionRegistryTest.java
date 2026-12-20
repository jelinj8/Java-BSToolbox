package cz.bliksoft.javautils.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.stream.Collectors;

import javax.xml.namespace.QName;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathFactory;
import javax.xml.xpath.XPathFunction;

import org.junit.jupiter.api.Test;

import cz.bliksoft.javautils.xml.XmlUtils.BasicFunctionResolver;
import cz.bliksoft.javautils.xml.XmlUtils.BasicNamespaceContext;
import cz.bliksoft.javautils.xml.XmlUtils.RegisteredFunction;

class XPathFunctionRegistryTest {

	private static final XPathFunction A = args -> "a";
	private static final XPathFunction B = args -> "b";

	@Test
	void resolvesByNamespaceWithoutRegisteredExtensions() {
		BasicFunctionResolver r = new BasicFunctionResolver();
		assertNull(r.resolveFunction(new QName("urn:none", "f"), 0)); // used to throw NullPointerException
		r.bindNamespace("p", "urn:p");
		r.addFunction("p", "f", A);
		r.addFunction("p", "f:2", B);
		assertSame(A, r.resolveFunction(new QName("urn:p", "f"), 1));
		assertSame(B, r.resolveFunction(new QName("urn:p", "f"), 2));
		assertSame(B, r.resolveFunction(new QName("urn:p", "f", "other"), 2));
		assertNull(r.resolveFunction(new QName("urn:p", "g"), 0));
	}

	@Test
	void prefixOfAnotherNamespaceIsNotUsed() {
		BasicFunctionResolver r = new BasicFunctionResolver();
		r.bindNamespace("p", "urn:p");
		r.addFunction("p", "f", A);
		r.addFunction("free", "f", B);
		assertNull(r.resolveFunction(new QName("urn:x", "f", "p"), 0));
		assertSame(B, r.resolveFunction(new QName("urn:x", "f", "free"), 0)); // prefix with no known namespace
	}

	@Test
	void evaluatesWithAnotherPrefixOfTheSameNamespace() throws Exception {
		XmlUtils.registerXPathExtensions();
		XmlUtils.registerXPathNamespace("regtest", "urn:regtest");
		XmlUtils.getDefaultFunctionResolver().addFunction("regtest", "hello:0", args -> "hi");
		assertEquals("hi", XmlUtils.compileXPath("regtest:hello()").evaluate(XmlUtils.createDocument("x")));

		BasicNamespaceContext ctx = new BasicNamespaceContext();
		ctx.put("q", "urn:regtest");
		ctx.put("e", "http://bliksoft.cz");
		XPath xpath = XPathFactory.newInstance().newXPath();
		xpath.setNamespaceContext(ctx);
		xpath.setXPathFunctionResolver(XmlUtils.getDefaultFunctionResolver());
		assertEquals("hi-y", xpath.evaluate("e:join('-', q:hello(), 'y')", XmlUtils.createDocument("x")));
	}

	@Test
	void registeringExtensionsAgainKeepsFunctions() {
		BasicFunctionResolver r = new BasicFunctionResolver();
		BasicNamespaceContext ctx = new BasicNamespaceContext();
		r.registerXPathExtensions(ctx, "e", r);
		List<RegisteredFunction> first = r.getRegisteredFunctions();
		r.addFunction("e", "join", A);
		BasicNamespaceContext second = new BasicNamespaceContext();
		r.registerXPathExtensions(second, "e", r);
		assertEquals("http://bliksoft.cz", second.getNamespaceURI("e"));
		assertEquals(first.size(), r.getRegisteredFunctions().size());
		assertSame(A, r.resolveFunction(new QName("http://bliksoft.cz", "join"), 3));
	}

	@Test
	void enumeratesFunctions() {
		BasicFunctionResolver r = new BasicFunctionResolver();
		r.bindNamespace("p", "urn:p");
		r.addFunction("p", "g", A);
		r.addFunction("p", "f:2", B);
		r.addFunction("enumtest_unbound", "h", B);
		List<RegisteredFunction> all = r.getRegisteredFunctions();
		assertEquals("[enumtest_unbound:h, p:f:2, p:g]",
				all.stream().map(Object::toString).collect(Collectors.toList()).toString());
		assertNull(all.get(0).getNamespaceUri());
		assertEquals("urn:p", all.get(1).getNamespaceUri());
		assertEquals("f", all.get(1).getLocalName());
		assertEquals(2, all.get(1).getArity());
		assertEquals(-1, all.get(2).getArity());
		assertNotNull(all.get(2).getFunction());
	}

}
