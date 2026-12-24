package com.sten1ee.olli;

import org.junit.Test;
import static org.junit.Assert.*;

public class OlliTest {
    final static String ENDL = "\n";

    final static String inputFib7 =
            "(define fib (lambda (n) (if (<= n 1) 1 (+ (fib (- n 1)) (fib (- n 2))))))" + ENDL
          + "(define describe-fib (lambda (n) (format \"fib(%n) = %n\" n (fib n))))" + ENDL
          + "(describe-fib 7)" + ENDL;

    @Test
    public void  test_fib7() {
        Sexp res = new Olli().eval(inputFib7);
        assertEquals(Olli.Str("fib(7) = 21"), res);
    }

    @Test
    public void  test_define() {
        Olli olli = new Olli();
        Sexp res = olli.eval("(define two (+ 1 1))");
        assertEquals(Olli.Num(2), res);

        res = olli.eval("two");
        assertEquals(Olli.Num(2), res);

        Exception error = assertThrows(EvalError.class, () -> {
            olli.eval("(define two (- 4 1))");
        });
        assertEquals("line 1: define on defined symbol two", error.getMessage());
    }

    @Test
    public void  test_higher_order_functions() {
        Olli olli = new Olli();
        Sexp res = olli.eval("(define map "
                + "(lambda (f l) (if (null? l) () (cons (f (car l)) (map f (cdr l))))))");
        assertTrue(res instanceof Lambda);

        res = olli.eval("(define square (lambda (x) (* x x)))");
        assertTrue(res instanceof Lambda);

        res = olli.eval("(map square '(1 2 3 4 5))");
        assertEquals("(1 4 9 16 25)", res.toString());

        res = olli.eval("(define reduce "
                + "(lambda (f l id) (if (null? l) id (reduce f (cdr l) (f id (car l))))))");
        assertTrue(res instanceof Lambda);

        res = olli.eval("(define one-to-five '(1 2 3 4 5))");
        assertEquals("(1 2 3 4 5)", res.toString());

        res = olli.eval("(reduce + (map square one-to-five) 0)");
        assertEquals(Olli.Num(55), res);
    }

    @Test
    public void test_weird_lvals_and_vals() {
        Olli olli = new Olli();
        Sexp res = olli.eval("(define a (new-env))");
        assertTrue(res instanceof Env);

        assertEquals(Olli.Num(10), olli.eval("(define (a.x) 10)"));
        assertEquals("{x: 10}", olli.eval("a").toString());
        assertEquals(Olli.Num(20), olli.eval("(a define y 20)"));
        assertEquals("{x: 10, y: 20}", olli.eval("a").toString());
        assertEquals(Olli.Num(30), olli.eval("(define (a.z) (+ (a.x) (a.y)))"));
        assertEquals("{x: 10, y: 20, z: 30}", olli.eval("a").toString());
        assertEquals(Olli.Num(40), olli.eval("(a define c 40)"));
        assertEquals("{x: 10, y: 20, z: 30, c: 40}", olli.eval("a").toString());

        assertEquals(Olli.Num(30), olli.eval("(+ (a.x) (a.y))"));
        assertEquals(Olli.Num(30), olli.eval("(a + x y)"));
        assertEquals(Olli.Num(30), olli.eval("(a.(+ x y))"));
    }

    @Test
    public void test_parse_errors_and_line_numbers() {
        Olli olli = new Olli().noOutput().noError();

        // Trailing unrecognized token at EOF
        ParseError trailing = assertThrows(ParseError.class, () -> {
            olli.eval("(+ 1 2) @@@");
        });
        assertEquals("line 1: unrecognized token: @@@", trailing.getMessage());

        // Line number (not character offset) on a later line
        ParseError laterLine = assertThrows(ParseError.class, () -> {
            olli.eval("(+ 1 2)\n(+ 3 4)\n@@@\n");
        });
        assertEquals("line 3: unrecognized token: @@@", laterLine.getMessage());

        // Unclosed list reports the actual line number
        ParseError unclosed = assertThrows(ParseError.class, () -> {
            olli.eval("(+ 1 2)\n(+ 3 4");
        });
        assertEquals("line 2: unexpected EOF while parsing list", unclosed.getMessage());

        // Malformed token starting with a digit vs. valid number at EOF
        ParseError badNum = assertThrows(ParseError.class, () -> {
            olli.eval("123abc");
        });
        assertEquals("line 1: unrecognized token: 123abc", badNum.getMessage());
        assertEquals(Olli.Num(42), olli.eval("42"));
    }

    @Test
    public void test_parse_error_recovery_preserves_next_token() {
        Olli olli = new Olli().noOutput().noError().throwEvalErrors(false);

        // Following valid expression must not be skipped after an unrecognized token
        assertEquals(Olli.Num(3), olli.eval("@@@ (+ 1 2)"));
        assertEquals(Olli.Num(7), olli.eval("(+ 1 2)\n@@@\n(+ 3 4)"));
    }

    @Test
    public void test_hex_and_unicode_escapes() {
        Olli olli = new Olli().noOutput().noError();

        // Valid escapes
        assertEquals(Olli.Str("A"), olli.eval("\"\\x41\""));
        assertEquals(Olli.Str("\u03B1"), olli.eval("\"\\u03B1\""));

        // Truncated escapes
        ParseError shortX = assertThrows(ParseError.class, () -> olli.eval("\"\\x4\""));
        assertEquals("line 1: Malformed \\x escape sequence in Str: \\x4", shortX.getMessage());

        ParseError shortU = assertThrows(ParseError.class, () -> olli.eval("\"\\u12\""));
        assertEquals("line 1: Malformed \\u escape sequence in Str: \\u12", shortU.getMessage());

        // Non-hex digits
        ParseError badX = assertThrows(ParseError.class, () -> olli.eval("\"\\xGG\""));
        assertEquals("line 1: Malformed \\x escape sequence in Str: \\xGG", badX.getMessage());

        ParseError badU = assertThrows(ParseError.class, () -> olli.eval("\"\\u12ZZ\""));
        assertEquals("line 1: Malformed \\u escape sequence in Str: \\u12ZZ", badU.getMessage());

        // Signed values must be rejected (Integer.parseInt would accept them)
        assertThrows(ParseError.class, () -> olli.eval("\"\\x-1\""));
        assertThrows(ParseError.class, () -> olli.eval("\"\\x+a\""));

        // Accurate line number on a later line
        ParseError line2 = assertThrows(ParseError.class, () -> olli.eval("1\n\"\\xZ\""));
        assertEquals("line 2: Malformed \\x escape sequence in Str: \\xZ", line2.getMessage());
    }

    @Test
    public void test_dangling_quote_at_eof() {
        Olli olli = new Olli().noOutput().noError();

        // Valid quotes still work
        assertEquals("a", olli.eval("'a").toString());
        assertEquals("(quote a)", olli.eval("''a").toString());

        // Bare dangling quote at EOF
        ParseError bare = assertThrows(ParseError.class, () -> olli.eval("'"));
        assertEquals("line 1: unexpected EOF after quote", bare.getMessage());

        // Chained dangling quotes at EOF
        ParseError chained = assertThrows(ParseError.class, () -> olli.eval("''"));
        assertEquals("line 1: unexpected EOF after quote", chained.getMessage());

        // Dangling quote on a later line / inside an unclosed list
        ParseError laterLine = assertThrows(ParseError.class, () -> olli.eval("(+ 1 2)\n(list '"));
        assertEquals("line 2: unexpected EOF after quote", laterLine.getMessage());
    }
}
