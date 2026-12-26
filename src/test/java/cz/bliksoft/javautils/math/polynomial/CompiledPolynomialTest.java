package cz.bliksoft.javautils.math.polynomial;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

class CompiledPolynomialTest {

	@Test
	void arithmeticFollowsPrecedence() {
		assertEquals(14, PolynomialEvaluator.evalFast("2 + 3 * 4"));
		assertEquals(5, PolynomialEvaluator.evalFast("10 - 3 - 2"));
		assertEquals(16, PolynomialEvaluator.evalFast("24 / 3 * 2"));
		assertEquals(1, PolynomialEvaluator.evalFast("10 % 3"));
		assertEquals(256, PolynomialEvaluator.evalFast("2^2^3"));
		assertEquals(4, PolynomialEvaluator.evalFast("-2^2")); // the sign is applied before ^
		assertEquals(1200, PolynomialEvaluator.evalFast(" 1.2e3 "));
		assertEquals(Double.POSITIVE_INFINITY, PolynomialEvaluator.evalFast("1/0"));
	}

	@Test
	void comparisonsGiveOneOrZero() {
		String[] operators = { ">", ">=", "<", "<=", "=", "==", "!=" };
		String[] functions = { "gt(%s,%s)", "gte(%s,%s)", "lt(%s,%s)", "lte(%s,%s)", "eq(%s,%s)", "eq(%s,%s)",
				"not(eq(%s,%s))" };
		String[][] pairs = { { "1", "2" }, { "2", "1" }, { "2", "2" }, { "-1", "-2" }, { "0.1+0.2", "0.3" },
				{ "0/0", "1" } };
		for (int i = 0; i < operators.length; i++) {
			for (String[] pair : pairs) {
				double expected = PolynomialEvaluator.eval(String.format(functions[i], pair[0], pair[1]));
				String text = pair[0] + operators[i] + pair[1];
				assertEquals(expected, PolynomialEvaluator.evalFast(text), text);
				PolynomialBindings b = new PolynomialBindings().variable("a", PolynomialEvaluator.eval(pair[0]))
						.variable("b", PolynomialEvaluator.eval(pair[1]));
				assertEquals(expected, PolynomialEvaluator.compile("a " + operators[i] + " b").evaluate(b), text);
			}
		}
	}

	@Test
	void comparisonsHaveTheLowestPrecedence() {
		assertEquals(1, PolynomialEvaluator.evalFast("1 + 2 * 3 > 2 ^ 2 + 2"));
		assertEquals(1, PolynomialEvaluator.evalFast("3 > -5"));
		assertEquals(2, PolynomialEvaluator.evalFast("(3 > 2) + (1 != 2)"));
		assertEquals(7, PolynomialEvaluator.eval("max(3 > 2, 7)"));
		assertTrue(PolynomialEvaluator.compile("1 + 1 = 2").isConstant());
		assertFalse(PolynomialEvaluator.compile("$n > 5").isConstant());
		assertEquals(Collections.singleton("$n"), PolynomialEvaluator.compile("$n>5").variables());
	}

	@Test
	void fastModeRefusesIdentifiers() {
		assertThrows(IllegalArgumentException.class, () -> PolynomialEvaluator.evalFast("PI"));
		assertThrows(IllegalArgumentException.class, () -> PolynomialEvaluator.evalFast("abs(1)"));
	}

	@Test
	void evaluatorUsesLocalEntriesFirst() {
		PolynomialEvaluator ev = new PolynomialEvaluator();
		ev.registerVariable("PI", 3);
		ev.registerFunction("abs", args -> 42);
		assertEquals(45, ev.evaluate("abs(-1) + PI"));
		assertEquals(1 + Math.PI, PolynomialEvaluator.eval("abs(-1) + PI"));
		ev.registerVariable("PI", 4);
		assertEquals(46, ev.evaluate("abs(-1) + PI"));
	}

	@Test
	void compiledExpressionTakesBindingsPerEvaluation() {
		CompiledPolynomial p = PolynomialEvaluator.compile("$a * 2 + @b.rate - x");
		assertEquals(17, p.evaluate(
				new PolynomialBindings().getter('$', n -> 10).getter('@', n -> n.length() - 5).variable("x", 5)));
		assertEquals(3, p.evaluate(
				new PolynomialBindings().getter('$', n -> 1).getter('@', n -> n.length() - 5).variable("x", 1)));
		assertThrows(IllegalArgumentException.class, () -> p.evaluate());
	}

	@Test
	void globalEntriesAreResolvedByEvaluation() {
		CompiledPolynomial p = PolynomialEvaluator.compile("cpt_late(2) + cpt_var");
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, p::evaluate);
		assertTrue(e.getMessage().contains("Unknown function: 'cpt_late' at position 0"), e.getMessage());
		PolynomialEvaluator.registerGlobalFunction("cpt_late", args -> args[0] * 10);
		PolynomialEvaluator.registerGlobalVariable("cpt_var", 1);
		assertEquals(21, p.evaluate());
	}

	@Test
	void metadataListsNames() {
		CompiledPolynomial p = PolynomialEvaluator.compile("max($a, x) + max(1, 2, @n.p) * random() + $a");
		assertEquals(Arrays.asList("$a", "x", "@n.p"), new ArrayList<>(p.variables()));
		assertEquals(Arrays.asList("max", "random"), new ArrayList<>(p.functions().keySet()));
		assertEquals(new TreeSet<>(Arrays.asList(2, 3)), p.functions().get("max"));
		assertEquals(Collections.singleton(0), p.functions().get("random"));
		assertThrows(UnsupportedOperationException.class, () -> p.variables().clear());
		assertThrows(UnsupportedOperationException.class, () -> p.functions().get("max").clear());
	}

	@Test
	void constantsAreFolded() {
		assertTrue(PolynomialEvaluator.compile("-(2 + 3) * 4 ^ 2 % 7").isConstant());
		assertFalse(PolynomialEvaluator.compile("2 + PI").isConstant());
		assertFalse(PolynomialEvaluator.compile("random()").isConstant());
		// folding must not change the order of operations
		PolynomialBindings b = new PolynomialBindings().variable("x", 1e16);
		assertEquals(1e16 + 1 + 1, PolynomialEvaluator.compile("x + 1 + 1").evaluate(b));
	}

	@Test
	void syntaxErrorsAreReportedByCompile() {
		for (String s : new String[] { "", "1 +", "(1", "abs(1", "1 2", "1.2.3", "#", "$a(1)", "1 >", "> 1", "1 ! 2",
				"1 => 2", "1 > = 2", "1 < 2 < 3", "a = b = c", "!1" }) {
			IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
					() -> PolynomialEvaluator.compile(s), s);
			assertTrue(e.getMessage().startsWith("Error compiling '" + s + "': "), e.getMessage());
		}
	}

	@Test
	void longSumNeedsNoDeepStack() {
		StringBuilder sb = new StringBuilder("x");
		for (int i = 0; i < 100_000; i++)
			sb.append("+x");
		assertEquals(100_001,
				PolynomialEvaluator.compile(sb.toString()).evaluate(new PolynomialBindings().variable("x", 1)));
	}

	@Test
	void concurrentEvaluationsDoNotMixBindings() throws Exception {
		CompiledPolynomial p = PolynomialEvaluator.compile("max($v, 0) * 2 + w");
		ExecutorService pool = Executors.newFixedThreadPool(8);
		try {
			List<Future<Boolean>> results = new ArrayList<>();
			for (int t = 0; t < 8; t++) {
				int base = t * 1000;
				results.add(pool.submit(() -> {
					PolynomialEvaluator ev = new PolynomialEvaluator();
					for (int i = 0; i < 5000; i++) {
						int v = base + i;
						if (p.evaluate(new PolynomialBindings().getter('$', n -> v).variable("w", v)) != 3.0 * v)
							return false;
						ev.registerVariable("w", v);
						if (ev.evaluate("w * " + i % 600) != (double) v * (i % 600))
							return false;
					}
					return true;
				}));
			}
			for (Future<Boolean> r : results)
				assertTrue(r.get());
		} finally {
			pool.shutdownNow();
		}
	}

}
