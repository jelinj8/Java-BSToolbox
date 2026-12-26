package cz.bliksoft.javautils.math.polynomial;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import cz.bliksoft.javautils.math.polynomial.CompiledPolynomial.Call;
import cz.bliksoft.javautils.math.polynomial.CompiledPolynomial.Chain;
import cz.bliksoft.javautils.math.polynomial.CompiledPolynomial.Comparison;
import cz.bliksoft.javautils.math.polynomial.CompiledPolynomial.Constant;
import cz.bliksoft.javautils.math.polynomial.CompiledPolynomial.Negation;
import cz.bliksoft.javautils.math.polynomial.CompiledPolynomial.Node;
import cz.bliksoft.javautils.math.polynomial.CompiledPolynomial.Power;
import cz.bliksoft.javautils.math.polynomial.CompiledPolynomial.Variable;

/**
 * Recursive-descent parser of {@link PolynomialEvaluator} expressions.
 */
class PolynomialParser {

	/** Longer ones first. */
	private static final String[] COMPARISONS = { ">=", "<=", "!=", "==", ">", "<", "=" };

	private final String input;
	private final boolean identifiersAllowed;
	private int pos;
	private final Set<String> variables = new LinkedHashSet<>();
	private final Map<String, Set<Integer>> functions = new LinkedHashMap<>();

	PolynomialParser(String input, boolean identifiersAllowed) {
		this.input = input;
		this.identifiersAllowed = identifiersAllowed;
	}

	CompiledPolynomial parse() {
		Node root = parseExpression();
		skipWhitespace();
		if (pos < input.length())
			throw new IllegalArgumentException(
					"Unexpected character at position " + pos + ": '" + input.charAt(pos) + "'");
		return new CompiledPolynomial(input, root, variables, functions);
	}

	private Node parseExpression() {
		Node left = parseChain(false);
		String operator = parseComparisonOperator();
		if (operator == null)
			return left;
		Node right = parseChain(false);
		int next = pos;
		if (parseComparisonOperator() != null)
			throw new IllegalArgumentException("Comparisons cannot be chained, use parentheses at position " + next);
		if (left instanceof Constant && right instanceof Constant)
			return new Constant(Comparison.apply(operator, ((Constant) left).value, ((Constant) right).value));
		return new Comparison(operator, left, right);
	}

	/**
	 * @return the operator without its synonyms, {@code null} when there is none
	 */
	private String parseComparisonOperator() {
		skipWhitespace();
		for (String operator : COMPARISONS) {
			if (input.startsWith(operator, pos)) {
				pos += operator.length();
				return "==".equals(operator) ? "=" : operator;
			}
		}
		return null;
	}

	private Node parseChain(boolean multiplicative) {
		Node first = multiplicative ? parsePower() : parseChain(true);
		StringBuilder operators = null;
		List<Node> operands = null;
		while (true) {
			skipWhitespace();
			if (pos >= input.length())
				break;
			char c = input.charAt(pos);
			if (!(multiplicative ? c == '*' || c == '/' || c == '%' : c == '+' || c == '-'))
				break;
			pos++;
			Node operand = multiplicative ? parsePower() : parseChain(true);
			if (operators == null && first instanceof Constant && operand instanceof Constant) {
				first = new Constant(Chain.apply(c, ((Constant) first).value, ((Constant) operand).value));
				continue;
			}
			if (operators == null) {
				operators = new StringBuilder();
				operands = new ArrayList<>();
			}
			operators.append(c);
			operands.add(operand);
		}
		if (operators == null)
			return first;
		return new Chain(first, operators.toString().toCharArray(), operands.toArray(new Node[0]));
	}

	private Node parsePower() {
		Node base = parseUnary();
		skipWhitespace();
		if (pos < input.length() && input.charAt(pos) == '^') {
			pos++;
			Node exponent = parsePower(); // right-associative
			if (base instanceof Constant && exponent instanceof Constant)
				return new Constant(Math.pow(((Constant) base).value, ((Constant) exponent).value));
			return new Power(base, exponent);
		}
		return base;
	}

	private Node parseUnary() {
		skipWhitespace();
		if (pos < input.length() && input.charAt(pos) == '-') {
			pos++;
			Node operand = parseUnary();
			return operand instanceof Constant ? new Constant(-((Constant) operand).value) : new Negation(operand);
		}
		if (pos < input.length() && input.charAt(pos) == '+') {
			pos++;
			return parseUnary();
		}
		return parsePrimary();
	}

	private Node parsePrimary() {
		skipWhitespace();
		if (pos >= input.length())
			throw new IllegalArgumentException("Unexpected end of expression");
		char c = input.charAt(pos);
		if (c == '(') {
			pos++;
			Node val = parseExpression();
			skipWhitespace();
			if (pos >= input.length() || input.charAt(pos) != ')')
				throw new IllegalArgumentException("Expected ')' at position " + pos);
			pos++;
			return val;
		}
		if (Character.isDigit(c) || c == '.')
			return parseNumber();
		if (Character.isLetter(c) || c == '_' || c == '$' || c == '@')
			return parseIdentifierOrCall();
		throw new IllegalArgumentException("Unexpected character at position " + pos + ": '" + c + "'");
	}

	private Node parseNumber() {
		int start = pos;
		while (pos < input.length() && (Character.isDigit(input.charAt(pos)) || input.charAt(pos) == '.'))
			pos++;
		if (pos < input.length() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
			pos++;
			if (pos < input.length() && (input.charAt(pos) == '+' || input.charAt(pos) == '-'))
				pos++;
			while (pos < input.length() && Character.isDigit(input.charAt(pos)))
				pos++;
		}
		try {
			return new Constant(Double.parseDouble(input.substring(start, pos)));
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Invalid number at position " + start);
		}
	}

	private Node parseIdentifierOrCall() {
		if (!identifiersAllowed)
			throw new IllegalArgumentException("Identifiers not supported in fast mode at position " + pos);
		int nameStart = pos;
		String name = parseIdentifier();
		char first = name.charAt(0);

		// $ and @ variables have no function-call syntax
		if (first != '$' && first != '@') {
			skipWhitespace();
			if (pos < input.length() && input.charAt(pos) == '(') {
				pos++;
				Node[] args = parseArguments();
				functions.computeIfAbsent(name, k -> new TreeSet<>()).add(args.length);
				return new Call(name, args, nameStart, input);
			}
		}
		variables.add(name);
		return new Variable(name, nameStart, input);
	}

	private Node[] parseArguments() {
		List<Node> args = new ArrayList<>();
		skipWhitespace();
		if (pos < input.length() && input.charAt(pos) != ')') {
			args.add(parseExpression());
			while (pos < input.length() && input.charAt(pos) == ',') {
				pos++;
				args.add(parseExpression());
			}
		}
		skipWhitespace();
		if (pos >= input.length() || input.charAt(pos) != ')')
			throw new IllegalArgumentException("Expected ')' after function arguments at position " + pos);
		pos++;
		return args.toArray(new Node[0]);
	}

	private String parseIdentifier() {
		int start = pos++; // first char ($, @, letter, _) already validated by parsePrimary
		while (pos < input.length() && (Character.isLetterOrDigit(input.charAt(pos)) || input.charAt(pos) == '_'
				|| input.charAt(pos) == '$' || input.charAt(pos) == '@' || input.charAt(pos) == '.'))
			pos++;
		return input.substring(start, pos);
	}

	private void skipWhitespace() {
		while (pos < input.length() && Character.isWhitespace(input.charAt(pos)))
			pos++;
	}

}
