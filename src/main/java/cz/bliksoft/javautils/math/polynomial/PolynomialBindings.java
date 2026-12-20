package cz.bliksoft.javautils.math.polynomial;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * Local variables, functions and variable getters for evaluating a
 * {@link CompiledPolynomial}. Entries defined here take priority over the
 * global registries of {@link PolynomialEvaluator}.
 * <p>
 * Instances are not synchronized. Use one instance per evaluation, or do not
 * modify an instance that is shared by more threads.
 */
public class PolynomialBindings {

	private final Map<String, PolynomialFunction> functions = new HashMap<>();
	private final Map<String, Double> variables = new HashMap<>();
	private ToDoubleFunction<String> dollarGetter;
	private ToDoubleFunction<String> atGetter;

	/**
	 * Defines a local variable.
	 *
	 * @param name  case-sensitive variable name
	 * @param value the variable value
	 * @return this instance
	 */
	public PolynomialBindings variable(String name, double value) {
		variables.put(name, value);
		return this;
	}

	/**
	 * Defines a local function.
	 *
	 * @param name case-sensitive function name
	 * @param fn   the function implementation
	 * @return this instance
	 */
	public PolynomialBindings function(String name, PolynomialFunction fn) {
		functions.put(name, fn);
		return this;
	}

	/**
	 * Defines a getter for variables whose name starts with the given prefix. The
	 * getter is called with the full name, including the prefix.
	 *
	 * @param prefix {@code '$'} or {@code '@'}
	 * @param getter the getter function; throw {@link IllegalArgumentException} for
	 *               unknown names
	 * @return this instance
	 * @throws IllegalArgumentException if prefix is not {@code '$'} or {@code '@'}
	 */
	public PolynomialBindings getter(char prefix, ToDoubleFunction<String> getter) {
		if (prefix == '$')
			dollarGetter = getter;
		else if (prefix == '@')
			atGetter = getter;
		else
			throw new IllegalArgumentException("Unsupported variable prefix: '" + prefix + "' (use '$' or '@')");
		return this;
	}

	PolynomialFunction findFunction(String name) {
		return functions.get(name);
	}

	Double findVariable(String name) {
		return variables.get(name);
	}

	ToDoubleFunction<String> findGetter(char prefix) {
		return prefix == '$' ? dollarGetter : atGetter;
	}

}
