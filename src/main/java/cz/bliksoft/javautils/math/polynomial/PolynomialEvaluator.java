package cz.bliksoft.javautils.math.polynomial;

import cz.bliksoft.javautils.math.polynomial.functions.AbsFunction;
import cz.bliksoft.javautils.math.polynomial.functions.CeilFunction;
import cz.bliksoft.javautils.math.polynomial.functions.ClampFunction;
import cz.bliksoft.javautils.math.polynomial.functions.CosFunction;
import cz.bliksoft.javautils.math.polynomial.functions.EqFunction;
import cz.bliksoft.javautils.math.polynomial.functions.ExpFunction;
import cz.bliksoft.javautils.math.polynomial.functions.FloorFunction;
import cz.bliksoft.javautils.math.polynomial.functions.GtFunction;
import cz.bliksoft.javautils.math.polynomial.functions.GteFunction;
import cz.bliksoft.javautils.math.polynomial.functions.LerpFunction;
import cz.bliksoft.javautils.math.polynomial.functions.LnFunction;
import cz.bliksoft.javautils.math.polynomial.functions.Log2Function;
import cz.bliksoft.javautils.math.polynomial.functions.LogFunction;
import cz.bliksoft.javautils.math.polynomial.functions.LtFunction;
import cz.bliksoft.javautils.math.polynomial.functions.LteFunction;
import cz.bliksoft.javautils.math.polynomial.functions.MaxFunction;
import cz.bliksoft.javautils.math.polynomial.functions.MeanFunction;
import cz.bliksoft.javautils.math.polynomial.functions.MinFunction;
import cz.bliksoft.javautils.math.polynomial.functions.NegativeFunction;
import cz.bliksoft.javautils.math.polynomial.functions.NotFunction;
import cz.bliksoft.javautils.math.polynomial.functions.PositiveFunction;
import cz.bliksoft.javautils.math.polynomial.functions.PowFunction;
import cz.bliksoft.javautils.math.polynomial.functions.RandomFunction;
import cz.bliksoft.javautils.math.polynomial.functions.RoundFunction;
import cz.bliksoft.javautils.math.polynomial.functions.SignFunction;
import cz.bliksoft.javautils.math.polynomial.functions.SinFunction;
import cz.bliksoft.javautils.math.polynomial.functions.SqrtFunction;
import cz.bliksoft.javautils.math.polynomial.functions.TanFunction;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleFunction;

/**
 * Evaluates arithmetic expressions given as strings.
 * <p>
 * Supports {@code +}, {@code -}, {@code *}, {@code /}, {@code %} (modulo), and
 * {@code ^} (power, right-associative) with standard operator precedence,
 * parentheses, named variables, and function calls with any number of
 * arguments. Numbers may be integer, decimal, or in scientific notation.
 * Comparisons {@code >}, {@code >=}, {@code <}, {@code <=}, {@code =} (or
 * {@code ==}) and {@code !=} have the lowest precedence and give 1 or 0.
 * Whitespace between tokens is ignored.
 * <p>
 * Three entry points are available:
 * <ul>
 * <li>{@link #evalFast(String)} — pure arithmetic; no registry access at
 * all.</li>
 * <li>{@link #eval(String)} — arithmetic plus the global function and variable
 * registries (built-in functions are pre-registered there).</li>
 * <li>{@link #evaluate(String)} — same as {@code eval} but also includes any
 * functions and variables registered on this instance; instance-local entries
 * take priority over global ones.</li>
 * </ul>
 * <p>
 * For an expression evaluated repeatedly, {@link #compile(String)} returns a
 * reusable, thread-safe {@link CompiledPolynomial}. {@code eval} and
 * {@code evaluate} keep a small cache of compiled expressions.
 * <p>
 * The global registries are lazily initialized on the first call to
 * {@code eval}, {@code evaluate}, or any {@code registerGlobal*} method —
 * {@code evalFast} never allocates them. The registries are backed by
 * {@link java.util.concurrent.ConcurrentHashMap} and are safe for concurrent
 * use.
 */
public class PolynomialEvaluator {

	private static volatile Map<String, PolynomialFunction> GLOBAL_FUNCTIONS;
	private static volatile Map<String, Double> GLOBAL_VARIABLES;
	private static volatile ToDoubleFunction<String> GLOBAL_DOLLAR_GETTER;
	private static volatile ToDoubleFunction<String> GLOBAL_AT_GETTER;

	private static final int CACHE_SIZE = 256;
	private static final int CACHE_MAX_LENGTH = 1000;

	/** Recently used expressions, guarded by its own monitor. */
	private static final Map<String, CompiledPolynomial> CACHE = new LinkedHashMap<String, CompiledPolynomial>(64,
			0.75f, true) {
		private static final long serialVersionUID = 1L;

		@Override
		protected boolean removeEldestEntry(Map.Entry<String, CompiledPolynomial> eldest) {
			return size() > CACHE_SIZE;
		}
	};

	private final PolynomialBindings localBindings = new PolynomialBindings();

	static Map<String, PolynomialFunction> globalFunctions() {
		if (GLOBAL_FUNCTIONS == null) {
			synchronized (PolynomialEvaluator.class) {
				if (GLOBAL_FUNCTIONS == null) {
					Map<String, PolynomialFunction> m = new ConcurrentHashMap<>();
					m.put("floor", new FloorFunction());
					m.put("ceil", new CeilFunction());
					m.put("round", new RoundFunction());
					m.put("sqrt", new SqrtFunction());
					m.put("abs", new AbsFunction());
					m.put("min", new MinFunction());
					m.put("max", new MaxFunction());
					MeanFunction mean = new MeanFunction();
					m.put("mean", mean);
					m.put("avg", mean);
					m.put("log", new LogFunction());
					m.put("ln", new LnFunction());
					m.put("pow", new PowFunction());
					m.put("log2", new Log2Function());
					m.put("exp", new ExpFunction());
					m.put("sign", new SignFunction());
					m.put("clamp", new ClampFunction());
					m.put("lerp", new LerpFunction());
					m.put("sin", new SinFunction());
					m.put("cos", new CosFunction());
					m.put("tan", new TanFunction());
					m.put("positive", new PositiveFunction());
					m.put("negative", new NegativeFunction());
					m.put("gt", new GtFunction());
					m.put("gte", new GteFunction());
					m.put("lt", new LtFunction());
					m.put("lte", new LteFunction());
					m.put("eq", new EqFunction());
					m.put("not", new NotFunction());
					m.put("random", new RandomFunction());
					GLOBAL_FUNCTIONS = m;
				}
			}
		}
		return GLOBAL_FUNCTIONS;
	}

	static Map<String, Double> globalVariables() {
		if (GLOBAL_VARIABLES == null) {
			synchronized (PolynomialEvaluator.class) {
				if (GLOBAL_VARIABLES == null) {
					Map<String, Double> v = new ConcurrentHashMap<>();
					v.put("PI", Math.PI);
					v.put("E", Math.E);
					GLOBAL_VARIABLES = v;
				}
			}
		}
		return GLOBAL_VARIABLES;
	}

	static ToDoubleFunction<String> globalGetter(char prefix) {
		return prefix == '$' ? GLOBAL_DOLLAR_GETTER : GLOBAL_AT_GETTER;
	}

	/**
	 * Parses {@code expression} for repeated evaluation. Only the syntax is
	 * checked: names of variables and functions are resolved by each evaluation,
	 * see {@link CompiledPolynomial#variables()} and
	 * {@link CompiledPolynomial#functions()}.
	 *
	 * @param expression the arithmetic expression
	 * @return immutable and thread-safe compiled expression
	 * @throws IllegalArgumentException if the expression has a syntax error
	 */
	public static CompiledPolynomial compile(String expression) {
		try {
			return new PolynomialParser(expression, true).parse();
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Error compiling '" + expression + "': " + e.getMessage(), e);
		}
	}

	private static double evaluate(String expression, PolynomialBindings bindings) {
		CompiledPolynomial compiled;
		synchronized (CACHE) {
			compiled = CACHE.get(expression);
		}
		if (compiled == null) {
			try {
				compiled = new PolynomialParser(expression, true).parse();
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException("Error evaluating '" + expression + "': " + e.getMessage(), e);
			}
			if (expression.length() <= CACHE_MAX_LENGTH) {
				synchronized (CACHE) {
					CACHE.put(expression, compiled);
				}
			}
		}
		return compiled.evaluate(bindings);
	}

	/**
	 * Registers a function in the global registry, making it available to all
	 * subsequent {@link #eval} and {@link #evaluate} calls.
	 *
	 * @param name case-sensitive function name as it appears in expressions
	 * @param fn   the function implementation
	 */
	public static void registerGlobalFunction(String name, PolynomialFunction fn) {
		globalFunctions().put(name, fn);
	}

	/**
	 * Registers a variable in the global registry, making it available to all
	 * subsequent {@link #eval} and {@link #evaluate} calls.
	 *
	 * @param name  case-sensitive variable name as it appears in expressions
	 * @param value the variable value
	 */
	public static void registerGlobalVariable(String name, double value) {
		globalVariables().put(name, value);
	}

	/**
	 * Registers a function in this instance's local registry. Local functions
	 * override any global function with the same name for calls to
	 * {@link #evaluate}.
	 *
	 * @param name case-sensitive function name
	 * @param fn   the function implementation
	 */
	public void registerFunction(String name, PolynomialFunction fn) {
		localBindings.function(name, fn);
	}

	/**
	 * Registers a variable in this instance's local registry. Local variables
	 * override any global variable with the same name for calls to
	 * {@link #evaluate}.
	 *
	 * @param name  case-sensitive variable name
	 * @param value the variable value
	 */
	public void registerVariable(String name, double value) {
		localBindings.variable(name, value);
	}

	/**
	 * Registers a dynamic variable getter in the global registry for variables
	 * whose name starts with the given prefix. The getter is called with the full
	 * variable name (including the leading prefix character) and returns its value.
	 * Replaces any previously registered global getter for that prefix.
	 *
	 * @param prefix {@code '$'} or {@code '@'}
	 * @param getter the getter function; throw {@link IllegalArgumentException} for
	 *               unknown names
	 * @throws IllegalArgumentException if prefix is not {@code '$'} or {@code '@'}
	 */
	public static void registerGlobalVariableGetter(char prefix, ToDoubleFunction<String> getter) {
		if (prefix == '$')
			GLOBAL_DOLLAR_GETTER = getter;
		else if (prefix == '@')
			GLOBAL_AT_GETTER = getter;
		else
			throw new IllegalArgumentException("Unsupported variable prefix: '" + prefix + "' (use '$' or '@')");
	}

	/**
	 * Registers an instance-local dynamic variable getter for variables whose name
	 * starts with the given prefix. Instance-local getters take priority over
	 * global getters for calls to {@link #evaluate}.
	 *
	 * @param prefix {@code '$'} or {@code '@'}
	 * @param getter the getter function; throw {@link IllegalArgumentException} for
	 *               unknown names
	 * @throws IllegalArgumentException if prefix is not {@code '$'} or {@code '@'}
	 */
	public void registerVariableGetter(char prefix, ToDoubleFunction<String> getter) {
		localBindings.getter(prefix, getter);
	}

	/**
	 * Evaluates {@code expression} using the global function and variable
	 * registries. Throws {@link IllegalArgumentException} on any parse or
	 * evaluation error.
	 *
	 * @param expression the arithmetic expression to evaluate
	 * @return the result as a {@code double}
	 */
	public static double eval(String expression) {
		return evaluate(expression, null);
	}

	/**
	 * Evaluates {@code expression} as pure arithmetic — no function calls or
	 * variable lookups are supported and the global registries are never accessed.
	 * Use this when the expression is known to contain only numbers and operators
	 * and startup overhead must be minimized.
	 *
	 * @param expression the arithmetic expression to evaluate
	 * @return the result as a {@code double}
	 * @throws IllegalArgumentException if the expression contains an identifier
	 */
	public static double evalFast(String expression) {
		CompiledPolynomial compiled;
		try {
			compiled = new PolynomialParser(expression, false).parse();
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Error evaluating '" + expression + "': " + e.getMessage(), e);
		}
		return compiled.evaluate();
	}

	/**
	 * Evaluates {@code expression} using the global registries combined with the
	 * functions and variables registered on this instance. Instance-local entries
	 * take priority over global entries with the same name.
	 *
	 * @param expression the arithmetic expression to evaluate
	 * @return the result as a {@code double}
	 */
	public double evaluate(String expression) {
		return evaluate(expression, localBindings);
	}

}
