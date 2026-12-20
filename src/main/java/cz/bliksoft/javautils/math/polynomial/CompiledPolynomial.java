package cz.bliksoft.javautils.math.polynomial;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.ToDoubleFunction;

import cz.bliksoft.javautils.math.polynomial.functions.EqFunction;

/**
 * A parsed expression, created by {@link PolynomialEvaluator#compile(String)}.
 * Immutable and safe for concurrent evaluation.
 * <p>
 * Global functions, variables and getters are looked up at the time of the
 * evaluation, so entries registered after the compilation are visible. Parts of
 * the expression which contain only numbers and operators are computed during
 * the compilation.
 */
public final class CompiledPolynomial {

	private static final PolynomialBindings NO_BINDINGS = new PolynomialBindings();

	private final String expression;
	private final Node root;
	private final Set<String> variables;
	private final Map<String, Set<Integer>> functions;

	CompiledPolynomial(String expression, Node root, Set<String> variables, Map<String, Set<Integer>> functions) {
		this.expression = expression;
		this.root = root;
		this.variables = Collections.unmodifiableSet(new LinkedHashSet<>(variables));
		Map<String, Set<Integer>> f = new LinkedHashMap<>();
		for (Map.Entry<String, Set<Integer>> e : functions.entrySet())
			f.put(e.getKey(), Collections.unmodifiableSet(new TreeSet<>(e.getValue())));
		this.functions = Collections.unmodifiableMap(f);
	}

	/**
	 * Evaluates the expression using the global registries only.
	 *
	 * @return the result
	 * @throws IllegalArgumentException for unknown names and wrong arguments
	 */
	public double evaluate() {
		return evaluate(null);
	}

	/**
	 * Evaluates the expression using the given bindings and the global registries.
	 * Bindings take priority.
	 *
	 * @param bindings local variables, functions and getters, may be {@code null}
	 * @return the result
	 * @throws IllegalArgumentException for unknown names and wrong arguments
	 */
	public double evaluate(PolynomialBindings bindings) {
		try {
			return root.eval(bindings != null ? bindings : NO_BINDINGS);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Error evaluating '" + expression + "': " + e.getMessage(), e);
		}
	}

	/**
	 * @return the source text of the expression
	 */
	public String getExpression() {
		return expression;
	}

	/**
	 * @return names of all variables used in the expression in the order of their
	 *         first use, including the {@code $} or {@code @} prefix
	 */
	public Set<String> variables() {
		return variables;
	}

	/**
	 * @return names of all functions called in the expression in the order of their
	 *         first use, with the argument counts they are called with
	 */
	public Map<String, Set<Integer>> functions() {
		return functions;
	}

	/**
	 * @return {@code true} if the expression uses no variables and no functions
	 */
	public boolean isConstant() {
		return root instanceof Constant;
	}

	@Override
	public String toString() {
		return expression;
	}

	/** Part of the parsed expression. */
	abstract static class Node {
		abstract double eval(PolynomialBindings bindings);
	}

	static final class Constant extends Node {
		final double value;

		Constant(double value) {
			this.value = value;
		}

		@Override
		double eval(PolynomialBindings bindings) {
			return value;
		}
	}

	static final class Negation extends Node {
		private final Node operand;

		Negation(Node operand) {
			this.operand = operand;
		}

		@Override
		double eval(PolynomialBindings bindings) {
			return -operand.eval(bindings);
		}
	}

	static final class Power extends Node {
		private final Node base;
		private final Node exponent;

		Power(Node base, Node exponent) {
			this.base = base;
			this.exponent = exponent;
		}

		@Override
		double eval(PolynomialBindings bindings) {
			return Math.pow(base.eval(bindings), exponent.eval(bindings));
		}
	}

	/**
	 * Operators of the same precedence applied from left to right. Kept flat, so a
	 * long sum does not need a deep recursion.
	 */
	static final class Chain extends Node {
		private final Node first;
		private final char[] operators;
		private final Node[] operands;

		Chain(Node first, char[] operators, Node[] operands) {
			this.first = first;
			this.operators = operators;
			this.operands = operands;
		}

		@Override
		double eval(PolynomialBindings bindings) {
			double result = first.eval(bindings);
			for (int i = 0; i < operators.length; i++)
				result = apply(operators[i], result, operands[i].eval(bindings));
			return result;
		}

		static double apply(char operator, double left, double right) {
			switch (operator) {
			case '+':
				return left + right;
			case '-':
				return left - right;
			case '*':
				return left * right;
			case '/':
				return left / right;
			case '%':
				return left % right;
			default:
				throw new IllegalStateException("Unsupported operator: '" + operator + "'");
			}
		}
	}

	/** Gives 1 or 0 like the functions gt, gte, lt, lte and eq. */
	static final class Comparison extends Node {
		private final String operator;
		private final Node left;
		private final Node right;

		Comparison(String operator, Node left, Node right) {
			this.operator = operator;
			this.left = left;
			this.right = right;
		}

		@Override
		double eval(PolynomialBindings bindings) {
			return apply(operator, left.eval(bindings), right.eval(bindings));
		}

		static double apply(String operator, double left, double right) {
			return test(operator, left, right) ? 1.0 : 0.0;
		}

		private static boolean test(String operator, double left, double right) {
			switch (operator) {
			case ">":
				return left > right;
			case ">=":
				return left >= right;
			case "<":
				return left < right;
			case "<=":
				return left <= right;
			case "=":
				return EqFunction.areEqual(left, right);
			case "!=":
				return !EqFunction.areEqual(left, right);
			default:
				throw new IllegalStateException("Unsupported operator: '" + operator + "'");
			}
		}
	}

	static final class Variable extends Node {
		private final String name;
		private final int position;
		private final String input;

		Variable(String name, int position, String input) {
			this.name = name;
			this.position = position;
			this.input = input;
		}

		@Override
		double eval(PolynomialBindings bindings) {
			char first = name.charAt(0);
			// a getter takes priority when there is one, otherwise it is a common variable
			if (first == '$' || first == '@') {
				ToDoubleFunction<String> getter = bindings.findGetter(first);
				if (getter == null)
					getter = PolynomialEvaluator.globalGetter(first);
				if (getter != null)
					return getter.applyAsDouble(name);
			}
			Double value = bindings.findVariable(name);
			if (value == null)
				value = PolynomialEvaluator.globalVariables().get(name);
			if (value == null)
				throw new IllegalArgumentException(
						"Unknown variable: '" + name + "' at position " + position + " in '" + input + "'");
			return value;
		}
	}

	static final class Call extends Node {
		private final String name;
		private final Node[] arguments;
		private final int position;
		private final String input;

		Call(String name, Node[] arguments, int position, String input) {
			this.name = name;
			this.arguments = arguments;
			this.position = position;
			this.input = input;
		}

		@Override
		double eval(PolynomialBindings bindings) {
			double[] values = new double[arguments.length];
			for (int i = 0; i < arguments.length; i++)
				values[i] = arguments[i].eval(bindings);
			PolynomialFunction fn = bindings.findFunction(name);
			if (fn == null)
				fn = PolynomialEvaluator.globalFunctions().get(name);
			if (fn == null)
				throw new IllegalArgumentException(
						"Unknown function: '" + name + "' at position " + position + " in '" + input + "'");
			return fn.apply(values);
		}
	}

}
