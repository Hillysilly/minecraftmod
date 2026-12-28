package com.hillysilly.hillysillymod.aiplayer.task;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A script written as code, the way Claude writes it best: {@code while},
 * {@code if} and {@code else}, variables, and calls. This is the text taken
 * apart; {@link CodeTask} plays it.
 *
 * <p>There are two kinds of calls. A <b>check</b> ({@link Senses}) answers at
 * once and goes into conditions. An <b>action</b> takes time and is a
 * statement of its own: a fight move ({@link Moves}) or any order of
 * {@link Steps}. {@code whenever (...) {...}} is the odd one out: it stands
 * apart from the rest and may break in at any tick.
 *
 * <p>It can do nothing the orders can't: there is no way from here to Java.
 */
public final class Code {
    private static final int MAX_LENGTH = 12_000;
    /** How deep blocks and brackets may nest, so that nothing written here can overflow the stack. */
    private static final int MAX_DEPTH = 40;

    // ---- what it is made of --------------------------------------------------

    sealed interface Expr permits Value, Name, Items, Fields, Unary, Binary, Call {
    }

    record Value(@Nullable Object value) implements Expr {
    }

    record Name(String name) implements Expr {
    }

    record Items(List<Expr> items) implements Expr {
    }

    record Fields(Map<String, Expr> fields) implements Expr {
    }

    record Unary(String op, Expr of) implements Expr {
    }

    record Binary(String op, Expr left, Expr right, int line) implements Expr {
    }

    record Call(String name, List<Expr> args, Map<String, Expr> named, int line) implements Expr {
    }

    sealed interface Stmt permits Act, Put, If, Loop, Jump, End {
        int line();
    }

    /** Something that takes time. {@code into} is the variable that hears whether it worked. */
    record Act(@Nullable String into, Call call, int line) implements Stmt {
    }

    record Put(String name, Expr value, int line) implements Stmt {
    }

    record If(Expr when, List<Stmt> then, List<Stmt> otherwise, int line) implements Stmt {
    }

    /** {@code when} is null for repeat, {@code times} for while. */
    record Loop(@Nullable Expr when, @Nullable Expr times, List<Stmt> body, int line) implements Stmt {
    }

    record Jump(boolean out, int line) implements Stmt {
    }

    record End(boolean well, @Nullable Expr why, int line) implements Stmt {
    }

    record Rule(Expr when, List<Stmt> body, int line) {
    }

    final List<Stmt> main = new ArrayList<>();
    final List<Rule> rules = new ArrayList<>();
    /** Every call in it, by name. */
    final Set<String> uses = new HashSet<>();
    /** Names it reads and never sets: what it has to be given to run. */
    final Set<String> needs = new LinkedHashSet<>();

    /** Throws {@link BadStep} saying which line is wrong and why. */
    public static Code parse(String text) {
        if (text.length() > MAX_LENGTH) {
            throw new BadStep("the code is " + text.length() + " characters long; at most " + MAX_LENGTH);
        }
        return new Parser(text).program();
    }

    static BadStep bad(int line, String why) {
        return new BadStep("line " + line + ": " + why);
    }

    // ---- words ---------------------------------------------------------------

    private enum Kind {
        WORD, NUMBER, TEXT, SIGN, END
    }

    private record Token(Kind kind, String text, int line) {
        boolean is(String sign) {
            return (this.kind == Kind.SIGN || this.kind == Kind.WORD) && this.text.equals(sign);
        }
    }

    private static List<Token> words(String text) {
        List<Token> tokens = new ArrayList<>();
        int line = 1;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '\n') {
                line++;
                i++;
            } else if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '#' || text.startsWith("//", i)) {
                while (i < text.length() && text.charAt(i) != '\n') {
                    i++;
                }
            } else if (text.startsWith("/*", i)) {
                int end = text.indexOf("*/", i + 2);
                if (end < 0) {
                    throw bad(line, "this comment never ends");
                }
                line += (int) text.substring(i, end).chars().filter(at -> at == '\n').count();
                i = end + 2;
            } else if (Character.isLetter(c) || c == '_' || c == '$') {
                int from = i;
                while (i < text.length() && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_'
                    || text.charAt(i) == '$')) {
                    i++;
                }
                tokens.add(new Token(Kind.WORD, text.substring(from, i).replace("$", ""), line));
            } else if (Character.isDigit(c) || c == '.' && i + 1 < text.length() && Character.isDigit(text.charAt(i + 1))) {
                int from = i;
                while (i < text.length() && (Character.isDigit(text.charAt(i)) || text.charAt(i) == '.')) {
                    i++;
                }
                try {
                    Double.parseDouble(text.substring(from, i));
                } catch (NumberFormatException e) {
                    throw bad(line, text.substring(from, i) + " is not a number");
                }
                tokens.add(new Token(Kind.NUMBER, text.substring(from, i), line));
            } else if (c == '"' || c == '\'' || c == '`') {
                StringBuilder out = new StringBuilder();
                int began = line;
                i++;
                while (i < text.length() && text.charAt(i) != c && text.charAt(i) != '\n') {
                    if (text.charAt(i) == '\\' && i + 1 < text.length()) {
                        i++;
                    }
                    out.append(text.charAt(i++));
                }
                if (i >= text.length() || text.charAt(i) != c) {
                    throw bad(began, "this text has no closing " + c);
                }
                i++;
                tokens.add(new Token(Kind.TEXT, out.toString(), began));
            } else {
                String sign = i + 2 < text.length() && List.of("===", "!==").contains(text.substring(i, i + 3))
                    ? text.substring(i, i + 3)
                    : i + 1 < text.length() && List.of("==", "!=", "<=", ">=", "&&", "||", "+=", "-=", "++", "--")
                        .contains(text.substring(i, i + 2)) ? text.substring(i, i + 2) : String.valueOf(c);
                if (sign.length() == 1 && "(){}[],;:=<>!+-*/%".indexOf(c) < 0) {
                    throw bad(line, "\"" + c + "\" means nothing here");
                }
                i += sign.length();
                tokens.add(new Token(Kind.SIGN, sign.length() == 3 ? sign.substring(0, 2) : sign, line));
            }
        }
        tokens.add(new Token(Kind.END, "the end", line));
        return tokens;
    }

    // ---- grammar ---------------------------------------------------------------

    private static final class Parser {
        private static final Set<String> KEYWORDS = Set.of("while", "if", "else", "repeat", "whenever", "break",
            "continue", "return", "let", "var", "const", "true", "false", "null", "and", "or", "not", "for", "function",
            "done", "fail");

        private final Code code = new Code();
        private final List<Token> tokens;
        private final Set<String> set = new HashSet<>();
        private int at;
        private int loops;
        private int depth;

        Parser(String text) {
            this.tokens = words(text);
        }

        private Token peek() {
            return this.tokens.get(this.at);
        }

        private Token take() {
            Token token = this.tokens.get(this.at);
            if (token.kind != Kind.END) {
                this.at++;
            }
            return token;
        }

        private boolean skip(String sign) {
            if (this.peek().is(sign)) {
                this.at++;
                return true;
            }
            return false;
        }

        private void need(String sign, String where) {
            if (!this.skip(sign)) {
                throw bad(this.peek().line, "\"" + sign + "\" is missing " + where + ", before \"" + this.peek().text
                    + "\"");
            }
        }

        Code program() {
            while (this.peek().kind != Kind.END) {
                if (this.peek().is("whenever")) {
                    int line = this.take().line;
                    Expr when = this.expr();
                    this.code.rules.add(new Rule(when, this.block(), line));
                    this.skip(";");
                } else {
                    this.statement(this.code.main);
                }
            }
            if (this.code.main.isEmpty()) {
                throw new BadStep("there is nothing to do in it besides whenever; end with something like "
                    + "while (exists(\"zombie\")) { ... }");
            }
            this.code.needs.removeAll(this.set);
            return this.code;
        }

        private List<Stmt> block() {
            if (++this.depth > MAX_DEPTH) {
                throw bad(this.peek().line, "blocks nested too deep");
            }
            List<Stmt> body = new ArrayList<>();
            if (this.peek().is(":")) {
                throw bad(this.peek().line, "blocks go in { }");
            }
            if (this.skip("{")) {
                while (!this.peek().is("}")) {
                    if (this.peek().kind == Kind.END) {
                        throw bad(this.peek().line, "a \"}\" is missing at the end");
                    }
                    this.statement(body);
                }
                this.take();
            } else {
                this.statement(body);
            }
            this.depth--;
            return body;
        }

        private void statement(List<Stmt> into) {
            Token first = this.take();
            int line = first.line;
            if (first.is(";")) {
                return;
            }
            if (first.is("{")) {
                this.at--;
                into.addAll(this.block());
                return;
            }
            if (first.kind != Kind.WORD) {
                throw bad(line, "a statement can't start with \"" + first.text + "\"");
            }
            switch (first.text) {
                case "if" -> into.add(this.when(line));
                case "while" -> {
                    Expr when = this.expr();
                    this.loops++;
                    into.add(new Loop(when, null, this.block(), line));
                    this.loops--;
                }
                case "repeat" -> {
                    Expr times = this.expr();
                    this.loops++;
                    into.add(new Loop(null, times, this.block(), line));
                    this.loops--;
                }
                case "break", "continue" -> {
                    if (this.loops == 0) {
                        throw bad(line, first.text + " only means something inside while or repeat");
                    }
                    into.add(new Jump(first.text.equals("break"), line));
                }
                case "return" -> into.add(new End(true, null, line));
                case "done", "fail" -> {
                    this.need("(", "after " + first.text);
                    Expr why = this.peek().is(")") ? null : this.expr();
                    this.need(")", "after the reason");
                    into.add(new End(first.text.equals("done"), why, line));
                }
                case "whenever" -> throw bad(line, "whenever can't be inside anything else: put it at the top");
                case "for" -> throw bad(line, "there is no for; use while (...) or repeat (n)");
                case "function" -> throw bad(line, "there are no functions; save another script and use "
                    + "run_script(name: \"...\")");
                case "let", "var", "const" -> this.assign(into, this.take(), line);
                default -> {
                    if (this.peek().is("(")) {
                        Call call = this.call(first);
                        if (!action(call.name)) {
                            throw bad(line, call.name + " only looks, so on its own it does nothing; use it in an if or "
                                + "while");
                        }
                        into.add(new Act(null, call, line));
                    } else {
                        this.assign(into, first, line);
                    }
                }
            }
            this.skip(";");
        }

        private Stmt when(int line) {
            Expr when = this.expr();
            List<Stmt> then = this.block();
            List<Stmt> otherwise = new ArrayList<>();
            if (this.skip("else")) {
                if (this.peek().is("if")) {
                    if (++this.depth > MAX_DEPTH) {
                        throw bad(this.peek().line, "too many else ifs in a row");
                    }
                    otherwise.add(this.when(this.take().line));
                    this.depth--;
                } else {
                    otherwise = this.block();
                }
            }
            return new If(when, then, otherwise, line);
        }

        private void assign(List<Stmt> into, Token name, int line) {
            if (name.kind != Kind.WORD || KEYWORDS.contains(name.text)) {
                throw bad(line, "\"" + name.text + "\" can't be the name of a variable");
            }
            this.set.add(name.text);
            Token sign = this.take();
            if (sign.is("++") || sign.is("--")) {
                into.add(new Put(name.text, new Binary(sign.text.substring(1), new Name(name.text), new Value(1.0), line),
                    line));
                return;
            }
            if (sign.is("+=") || sign.is("-=")) {
                into.add(new Put(name.text, new Binary(sign.text.substring(0, 1), new Name(name.text), this.expr(), line),
                    line));
                return;
            }
            if (!sign.is("=")) {
                throw bad(line, "after \"" + name.text + "\" comes ( for a call or = for a variable, not \"" + sign.text
                    + "\"");
            }
            // The one place besides a statement of its own where something that takes time may stand.
            if (this.peek().kind == Kind.WORD && this.tokens.get(this.at + 1).is("(") && action(this.peek().text)) {
                into.add(new Act(name.text, this.call(this.take()), line));
                return;
            }
            into.add(new Put(name.text, this.expr(), line));
        }

        // ---- expressions ---------------------------------------------------------

        private static final List<List<String>> LEVELS = List.of(List.of("||", "or"), List.of("&&", "and"),
            List.of("==", "!=", "<", ">", "<=", ">="), List.of("+", "-"), List.of("*", "/", "%"));

        private Expr expr() {
            if (++this.depth > MAX_DEPTH) {
                throw bad(this.peek().line, "brackets nested too deep");
            }
            Expr expr = this.binary(0);
            this.depth--;
            return expr;
        }

        private Expr binary(int level) {
            if (level == LEVELS.size()) {
                return this.unary();
            }
            Expr left = this.binary(level + 1);
            int terms = 0;
            while (this.peek().kind != Kind.TEXT && LEVELS.get(level).contains(this.peek().text)) {
                Token op = this.take();
                if (++terms > 200) {
                    throw bad(op.line, "that is too long; use variables for the parts of it");
                }
                String sign = op.text.equals("or") ? "||" : op.text.equals("and") ? "&&" : op.text;
                left = new Binary(sign, left, this.binary(level + 1), op.line);
            }
            if (this.peek().is("=")) {
                throw bad(this.peek().line, "to compare, write == instead of =");
            }
            return left;
        }

        private Expr unary() {
            int not = 0;
            while (this.peek().is("!") || this.peek().is("not")) {
                this.take();
                not++;
            }
            Expr of = this.skip("-") ? new Unary("-", this.single()) : this.single();
            return not == 0 ? of : not % 2 == 1 ? new Unary("!", of) : new Unary("!", new Unary("!", of));
        }

        private Expr single() {
            Token token = this.take();
            if (token.kind == Kind.NUMBER) {
                return new Value(Double.parseDouble(token.text));
            }
            if (token.kind == Kind.TEXT) {
                return new Value(token.text);
            }
            if (token.is("(")) {
                Expr inside = this.expr();
                this.need(")", "to close the bracket");
                return inside;
            }
            if (token.is("[")) {
                List<Expr> items = new ArrayList<>();
                while (!this.skip("]")) {
                    items.add(this.expr());
                    if (!this.peek().is("]")) {
                        this.need(",", "in the list");
                    }
                }
                return new Items(items);
            }
            if (token.is("{")) {
                return new Fields(this.fields("}"));
            }
            if (token.kind == Kind.WORD) {
                switch (token.text) {
                    case "true" -> {
                        return new Value(true);
                    }
                    case "false" -> {
                        return new Value(false);
                    }
                    case "null" -> {
                        return new Value(null);
                    }
                    default -> {
                    }
                }
                if (this.peek().is("(") && !KEYWORDS.contains(token.text)) {
                    Call call = this.call(token);
                    if (action(call.name)) {
                        throw bad(token.line, call.name + " takes time, so it is a statement of its own: "
                            + "let ok = " + call.name + "(...); and then if (ok) { ... }");
                    }
                    return call;
                }
                if (!KEYWORDS.contains(token.text)) {
                    this.code.needs.add(token.text);
                    return new Name(token.text);
                }
            }
            throw bad(token.line, "a value is missing before \"" + token.text + "\"");
        }

        /** {@code name: value, name = value}, up to the closing sign. */
        private Map<String, Expr> fields(String close) {
            Map<String, Expr> fields = new java.util.LinkedHashMap<>();
            while (!this.skip(close)) {
                Token key = this.take();
                if (key.kind != Kind.WORD && key.kind != Kind.TEXT || !this.skip(":") && !this.skip("=")) {
                    throw bad(key.line, "expected name: value, not \"" + key.text + "\"");
                }
                fields.put(key.text, this.expr());
                if (!this.peek().is(close)) {
                    this.need(",", "between the arguments");
                }
            }
            return fields;
        }

        private Call call(Token name) {
            this.need("(", "after " + name.text);
            List<Expr> args = new ArrayList<>();
            Map<String, Expr> named = new java.util.LinkedHashMap<>();
            while (!this.skip(")")) {
                Token next = this.tokens.get(Math.min(this.at + 1, this.tokens.size() - 1));
                if (this.peek().kind == Kind.WORD && (next.is(":") || next.is("="))) {
                    String key = this.take().text;
                    this.take();
                    named.put(key, this.expr());
                } else if (this.peek().is("{") && args.isEmpty()) {
                    this.take();
                    named.putAll(this.fields("}"));
                } else {
                    if (!named.isEmpty()) {
                        throw bad(this.peek().line, "arguments without a name come first");
                    }
                    args.add(this.expr());
                }
                if (!this.peek().is(")")) {
                    this.need(",", "between the arguments of " + name.text);
                }
            }
            this.check(name, args.size(), named.keySet());
            this.code.uses.add(name.text);
            return new Call(name.text, args, named, name.line);
        }

        /** Says what is wrong with a call now, while whoever wrote it can still put it right. */
        private void check(Token name, int args, Set<String> named) {
            List<String> parameters = Moves.PARAMETERS.get(name.text);
            if (parameters != null || Steps.ALL.contains(name.text)) {
                List<String> places = parameters != null ? parameters : Moves.PLACES.getOrDefault(name.text, List.of());
                if (args > places.size()) {
                    throw bad(name.line, name.text + (places.isEmpty() ? " needs names for its arguments, as in "
                        + name.text + "(name: value)" : " takes at most " + places.size() + " without a name: "
                        + String.join(", ", places)));
                }
                for (String key : named) {
                    if (parameters != null && !parameters.contains(key)) {
                        throw bad(name.line, name.text + " takes " + (parameters.isEmpty() ? "nothing"
                            : String.join(", ", parameters)) + ", not " + key);
                    }
                }
                return;
            }
            Senses.Check check = Senses.CHECKS.get(name.text);
            if (check == null) {
                throw bad(name.line, "there is no " + name.text + "(). Checks: "
                    + String.join(", ", Senses.CHECKS.keySet().stream().sorted().toList()) + ". Fight moves: "
                    + String.join(", ", Moves.PARAMETERS.keySet().stream().sorted().toList())
                    + ". And every order in script_help.");
            }
            if (!named.isEmpty() || args < check.least() || args > check.most()) {
                throw bad(name.line, "it is " + check.usage());
            }
        }
    }

    /** Whether a call by this name takes time. */
    static boolean action(String name) {
        return Moves.PARAMETERS.containsKey(name) || Steps.ALL.contains(name);
    }
}
