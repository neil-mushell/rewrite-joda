/*
 * Copyright 2024 the original author or authors.
 * <p>
 * Licensed under the Moderne Source Available License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * <p>
 * https://docs.moderne.io/licensing/moderne-source-available-license
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.openrewrite.java.joda.time;

import lombok.EqualsAndHashCode;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.JavaTemplate;
import org.openrewrite.java.JavaVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.VariableNameUtils;
import org.openrewrite.java.search.UsesMethod;
import org.openrewrite.java.service.ImportService;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.Flag;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.TypeUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

import static java.util.Collections.emptyList;

@Value
@EqualsAndHashCode(callSuper = false)
public class JodaFormatterToJavaTime extends Recipe {
    String displayName = "Migrate Joda-Time formatter to Java time";

    String description = "Migrates Joda-Time `DateTimeFormatter`, `DateTimeFormat` and `ISODateTimeFormat` method calls to " +
            "their Java time equivalents. Patterns are translated where Joda-Time and `java.time` read a pattern letter " +
            "differently, and left alone when there is no exact translation.";

    private static final MethodMatcher DATE_TIME_PARSE = new MethodMatcher("org.joda.time.DateTime parse(String, org.joda.time.format.DateTimeFormatter)");
    private static final MethodMatcher FOR_PATTERN = new MethodMatcher("org.joda.time.format.DateTimeFormat forPattern(String)");
    private static final MethodMatcher ISO = new MethodMatcher("org.joda.time.format.ISODateTimeFormat *()");
    private static final MethodMatcher PARSE_DATE_TIME = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseDateTime(String)");
    private static final MethodMatcher PARSE_LOCAL_DATE = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseLocalDate(String)");
    private static final MethodMatcher PARSE_LOCAL_DATE_TIME = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseLocalDateTime(String)");
    private static final MethodMatcher PARSE_LOCAL_TIME = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseLocalTime(String)");
    private static final MethodMatcher PARSE_MILLIS = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseMillis(String)");
    private static final MethodMatcher PARTIAL_TO_STRING_FORMATTER = new MethodMatcher("org.joda.time.base.AbstractPartial toString(org.joda.time.format.DateTimeFormatter)", true);
    private static final MethodMatcher PRINT_LONG = new MethodMatcher("org.joda.time.format.DateTimeFormatter print(long)");
    private static final MethodMatcher PRINT_READABLE_INSTANT = new MethodMatcher("org.joda.time.format.DateTimeFormatter print(org.joda.time.ReadableInstant)");
    private static final MethodMatcher PRINT_READABLE_PARTIAL = new MethodMatcher("org.joda.time.format.DateTimeFormatter print(org.joda.time.ReadablePartial)");
    private static final MethodMatcher STYLE = new MethodMatcher("org.joda.time.format.DateTimeFormat *()");
    private static final MethodMatcher TO_STRING_PATTERN = new MethodMatcher("org.joda.time..* toString(String)");
    private static final MethodMatcher TO_STRING_PATTERN_LOCALE = new MethodMatcher("org.joda.time..* toString(String, java.util.Locale)");
    private static final MethodMatcher WITH_ZONE = new MethodMatcher("org.joda.time.format.DateTimeFormatter withZone(org.joda.time.DateTimeZone)");
    private static final MethodMatcher WITH_ZONE_UTC = new MethodMatcher("org.joda.time.format.DateTimeFormatter withZoneUTC()");

    private static final Map<String, String> DEFAULT_PATTERNS = new HashMap<>();
    private static final Map<String, String> ISO_FORMATS = new HashMap<>();
    private static final Map<String, String> STYLES = new HashMap<>();

    static {
        STYLES.put("shortTime", "ofLocalizedTime(java.time.format.FormatStyle.SHORT)");
        STYLES.put("mediumTime", "ofLocalizedTime(java.time.format.FormatStyle.MEDIUM)");

        // Joda-Time's ISO date-time always prints milliseconds, including trailing zeros.
        ISO_FORMATS.put("basicDate", "uuuuMMdd");
        ISO_FORMATS.put("date", "uuuu-MM-dd");
        ISO_FORMATS.put("dateHourMinute", "uuuu-MM-dd'T'HH:mm");
        ISO_FORMATS.put("dateHourMinuteSecond", "uuuu-MM-dd'T'HH:mm:ss");
        ISO_FORMATS.put("dateHourMinuteSecondMillis", "uuuu-MM-dd'T'HH:mm:ss.SSS");
        ISO_FORMATS.put("dateTime", "uuuu-MM-dd'T'HH:mm:ss.SSSXXXXX");
        ISO_FORMATS.put("dateTimeNoMillis", "uuuu-MM-dd'T'HH:mm:ssXXXXX");
        ISO_FORMATS.put("hourMinute", "HH:mm");
        ISO_FORMATS.put("hourMinuteSecond", "HH:mm:ss");
        ISO_FORMATS.put("yearMonth", "uuuu-MM");

        // what Joda-Time prints for a `null` pattern, in `java.time` pattern letters
        DEFAULT_PATTERNS.put("java.time.ZonedDateTime", "uuuu-MM-dd'T'HH:mm:ss.SSSXXXXX");
        DEFAULT_PATTERNS.put("java.time.LocalDateTime", "uuuu-MM-dd'T'HH:mm:ss.SSS");
        DEFAULT_PATTERNS.put("java.time.LocalDate", "uuuu-MM-dd");
        DEFAULT_PATTERNS.put("java.time.LocalTime", "HH:mm:ss.SSS");
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return getVisitor(variable -> null);
    }

    TreeVisitor<?, ExecutionContext> getVisitor(Function<JavaType.Variable, @Nullable String> externalPatterns) {
        return Preconditions.check(Preconditions.or(
                new UsesMethod<>("org.joda.time.format..* *(..)"),
                new UsesMethod<>(DATE_TIME_PARSE),
                new UsesMethod<>(TO_STRING_PATTERN),
                new UsesMethod<>(TO_STRING_PATTERN_LOCALE),
                new UsesMethod<>(PARTIAL_TO_STRING_FORMATTER)
        ), new JavaVisitor<ExecutionContext>() {
            @Override
            public J visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                J.MethodInvocation m = (J.MethodInvocation) super.visitMethodInvocation(method, ctx);

                if (FOR_PATTERN.matches(method)) {
                    Expression pattern = m.getArguments().get(0);
                    String original = knownPattern(pattern);
                    if (original == null) {
                        return m;
                    }
                    String translated = translatePattern(original);
                    if (translated == null) {
                        return m;
                    }
                    boolean retainPattern = !(pattern instanceof J.Literal) && translated.equals(original);
                    String formatter = printFormatter(translated, retainPattern, null);
                    if (formatter == null) {
                        return m;
                    }
                    if (!retainPattern) {
                        maybeRemovePatternImports(pattern);
                    }
                    return applyTemplate(m, formatter, retainPattern ? new Object[]{pattern} : new Object[0]);
                }
                String style = STYLE.matches(method) ? STYLES.get(m.getSimpleName()) : null;
                if (style != null) {
                    return applyTemplate(m, "java.time.format.DateTimeFormatter." + style + ".withLocale(java.util.Locale.getDefault())");
                }
                String isoPattern = ISO.matches(method) ? ISO_FORMATS.get(m.getSimpleName()) : null;
                if (isoPattern != null) {
                    maybeRemoveImport("org.joda.time.format.ISODateTimeFormat");
                    String formatter = printFormatter(isoPattern, false, "java.util.Locale.ROOT");
                    return formatter == null ? m : applyTemplate(m, formatter);
                }

                boolean staticParse = DATE_TIME_PARSE.matches(method);
                boolean parseMillis = PARSE_MILLIS.matches(method);
                if (staticParse || parseMillis || PARSE_DATE_TIME.matches(method)) {
                    return parseZoned(m, method.getArguments().get(0),
                            staticParse ? m.getArguments().get(1) : m.getSelect(),
                            staticParse ? method.getArguments().get(1) : method.getSelect(),
                            parseMillis ? ".toInstant().toEpochMilli()" : "");
                }
                if (PARSE_LOCAL_DATE.matches(method) || PARSE_LOCAL_TIME.matches(method) || PARSE_LOCAL_DATE_TIME.matches(method)) {
                    Expression originalFormatter = method.getSelect();
                    String type = PARSE_LOCAL_DATE.matches(method) ? "LocalDate" : PARSE_LOCAL_TIME.matches(method) ? "LocalTime" : "LocalDateTime";
                    if (!canParseLiteral(method.getArguments().get(0), formatterPattern(originalFormatter), type)) {
                        return m;
                    }
                    return applyTemplate(m, "java.time." + type + ".parse(#{any(java.lang.String)}, #{any(java.time.format.DateTimeFormatter)})",
                            m.getArguments().get(0), m.getSelect());
                }

                if (PRINT_LONG.matches(method)) {
                    return print(m, "java.time.ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(#{any(long)}), java.time.ZoneId.systemDefault())");
                }
                if (PRINT_READABLE_INSTANT.matches(method)) {
                    Expression instant = m.getArguments().get(0);
                    boolean knownNonNull = Expression.unwrap(method.getArguments().get(0)) instanceof J.NewClass;
                    if (JodaTimeTypes.isInstant(instant.getType())) {
                        String value = "#{any(java.time.Instant)}";
                        if (knownNonNull) {
                            return print(m, value + ".atZone(java.time.ZoneOffset.UTC)");
                        }
                        String instantValue = VariableNameUtils.generateVariableName("instantValue", getCursor(),
                                VariableNameUtils.GenerationStrategy.INCREMENT_NUMBER);
                        return print(m, "java.util.Optional.ofNullable(" + value + ").map(" + instantValue + " -> " +
                                instantValue + ".atZone(java.time.ZoneOffset.UTC)).orElseGet(java.time.ZonedDateTime::now)");
                    }
                    if (JodaTimeTypes.isDateTime(instant.getType())) {
                        String value = "#{any(java.time.ZonedDateTime)}";
                        return print(m, knownNonNull ? value :
                                "java.util.Optional.ofNullable(" + value + ").orElseGet(java.time.ZonedDateTime::now)");
                    }
                    return m;
                }
                if (PRINT_READABLE_PARTIAL.matches(method)) {
                    String partialType = javaType(m.getArguments().get(0));
                    String pattern = formatterPattern(method.getSelect());
                    if (partialType == null || pattern == null || !hasSupportedPrintFields(pattern, partialType)) {
                        return m;
                    }
                    String value = "#{any(" + partialType + ")}";
                    return print(m, Expression.unwrap(method.getArguments().get(0)) instanceof J.NewClass ? value :
                            "java.util.Optional.ofNullable(" + value + ").orElseThrow(() -> new IllegalArgumentException(\"The partial must not be null\"))");
                }
                if (hasUtcZone(method)) {
                    if (WITH_ZONE.matches(method)) {
                        maybeRemoveImport("org.joda.time.DateTimeZone");
                        maybeRemoveImport("org.joda.time.DateTimeZone.UTC");
                    }
                    return applyTemplate(m, "#{any(java.time.format.DateTimeFormatter)}.withZone(java.time.ZoneOffset.UTC)", m.getSelect());
                }

                if (TO_STRING_PATTERN.matches(method) || TO_STRING_PATTERN_LOCALE.matches(method)) {
                    String receiverType = javaType(m.getSelect());
                    boolean withLocale = m.getArguments().size() == 2;
                    Expression pattern = m.getArguments().get(0);
                    boolean defaultPattern = isNullLiteral(pattern);
                    String original = defaultPattern ? null : knownPattern(pattern);
                    String translated = defaultPattern ? DEFAULT_PATTERNS.get(receiverType) :
                            original == null ? null : translatePattern(original);
                    if (receiverType == null || translated == null || !hasSupportedPrintFields(translated, receiverType)) {
                        return m;
                    }
                    boolean retainPattern = !(pattern instanceof J.Literal) && translated.equals(original);
                    String locale = defaultPattern ? "java.util.Locale.ROOT" : null;
                    if (withLocale) {
                        if (isLocaleConstant(m.getArguments().get(1))) {
                            locale = "#{any(java.util.Locale)}";
                        } else {
                            // A numeric ISO pattern is locale independent, but the locale argument still has to be evaluated.
                            locale = "java.util.Optional.ofNullable(#{any(java.util.Locale)})" +
                                    (defaultPattern ? ".orElse(java.util.Locale.ROOT)" : ".orElseGet(java.util.Locale::getDefault)");
                        }
                    }
                    String formatter = printFormatter(translated, retainPattern, locale);
                    if (formatter == null) {
                        return m;
                    }
                    if (!retainPattern) {
                        maybeRemovePatternImports(pattern);
                    }
                    String receiver = "java.time.Instant".equals(receiverType) ?
                            "#{any(java.time.Instant)}.atZone(java.time.ZoneOffset.UTC)" : "#{any(" + receiverType + ")}";
                    return applyTemplate(m, receiver + ".format(" + formatter + ")",
                            Stream.of(m.getSelect(), retainPattern ? pattern : null, withLocale ? m.getArguments().get(1) : null)
                                    .filter(Objects::nonNull).toArray());
                }
                if (PARTIAL_TO_STRING_FORMATTER.matches(method)) {
                    String partialType = javaType(m.getSelect());
                    String pattern = formatterPattern(method.getArguments().get(0));
                    if (partialType == null || pattern == null || !hasSupportedPrintFields(pattern, partialType)) {
                        return m;
                    }
                    return JavaTemplate.apply("#{any(" + partialType + ")}.format(#{any(java.time.format.DateTimeFormatter)})",
                            getCursor(), m.getCoordinates().replace(), m.getSelect(), m.getArguments().get(0));
                }
                return m;
            }

            private J applyTemplate(J.MethodInvocation method, String template, Object... arguments) {
                J rewritten = JavaTemplate.apply(template, getCursor(), method.getCoordinates().replace(), arguments);
                doAfterVisit(service(ImportService.class).shortenFullyQualifiedTypeReferencesIn(rewritten));
                return rewritten;
            }

            private J print(J.MethodInvocation method, String value) {
                return applyTemplate(method, "#{any(java.time.format.DateTimeFormatter)}.format(" + value + ")",
                        method.getSelect(), method.getArguments().get(0));
            }

            private void maybeRemovePatternImports(Expression pattern) {
                Expression expression = Expression.unwrap(pattern);
                if (expression instanceof J.Binary) {
                    J.Binary concatenation = (J.Binary) expression;
                    maybeRemovePatternImports(concatenation.getLeft());
                    maybeRemovePatternImports(concatenation.getRight());
                    return;
                }
                JavaType.Variable constant = variable(expression);
                if (constant != null && isStaticFinalPattern(constant)) {
                    JavaType.FullyQualified owner = TypeUtils.asFullyQualified(constant.getOwner());
                    if (owner != null) {
                        maybeRemoveImport(owner.getFullyQualifiedName());
                        maybeRemoveImport(owner.getFullyQualifiedName() + "." + constant.getName());
                    }
                }
            }

            private @Nullable String formatterPattern(@Nullable Expression formatter) {
                Expression expression = Expression.unwrap(formatter);
                if (!(expression instanceof J.MethodInvocation)) {
                    return null;
                }
                J.MethodInvocation call = (J.MethodInvocation) expression;
                if (FOR_PATTERN.matches(call)) {
                    String pattern = knownPattern(call.getArguments().get(0));
                    return pattern == null ? null : translatePattern(pattern);
                }
                return ISO.matches(call) ? ISO_FORMATS.get(call.getSimpleName()) : null;
            }

            private J parseZoned(J.MethodInvocation method, Expression text, @Nullable Expression formatter,
                                 @Nullable Expression originalFormatter, String suffix) {
                Expression original = Expression.unwrap(originalFormatter);
                if (formatter == null || !(original instanceof J.MethodInvocation)) {
                    return method;
                }
                J.MethodInvocation withZone = (J.MethodInvocation) original;
                if (!hasUtcZone(withZone)) {
                    return method;
                }
                String pattern = formatterPattern(withZone.getSelect());
                boolean dateOnly = "uuuu-MM-dd".equals(pattern);
                if (!canParseLiteral(text, pattern, dateOnly ? "LocalDate" : "LocalDateTime")) {
                    return method;
                }
                String parse = dateOnly ?
                        "java.time.LocalDate.parse(#{any(java.lang.String)}, #{any(java.time.format.DateTimeFormatter)}).atStartOfDay(java.time.ZoneOffset.UTC)" :
                        "java.time.ZonedDateTime.parse(#{any(java.lang.String)}, #{any(java.time.format.DateTimeFormatter)})";
                return applyTemplate(method, parse + suffix, text, formatter);
            }

            // Even with a known pattern, runtime input can be accepted by one parser and rejected by the other.
            // Their failure types also differ, so only migrate literals whose parse can be verified.
            private boolean canParseLiteral(Expression text, @Nullable String pattern, String type) {
                Expression literal = Expression.unwrap(text);
                if (!(literal instanceof J.Literal) || pattern == null) {
                    return false;
                }
                Object value = ((J.Literal) literal).getValue();
                if (!(value instanceof String)) {
                    return false;
                }
                String input = (String) value;
                try {
                    switch (type) {
                        case "LocalDate":
                            return "uuuu-MM-dd".equals(pattern) && input.length() == 10 &&
                                    LocalDate.parse(input).toString().equals(input);
                        case "LocalTime":
                            return ("HH:mm".equals(pattern) || "HH:mm:ss".equals(pattern)) &&
                                    DateTimeFormatter.ofPattern(pattern).withResolverStyle(ResolverStyle.STRICT)
                                            .format(LocalTime.parse(input)).equals(input);
                        case "LocalDateTime":
                            if (!"uuuu-MM-dd HH:mm".equals(pattern) && !"uuuu-MM-dd'T'HH:mm".equals(pattern) &&
                                    !"uuuu-MM-dd HH:mm:ss".equals(pattern) && !"uuuu-MM-dd'T'HH:mm:ss".equals(pattern) &&
                                    !"uuuu-MM-dd HH:mm:ss.SSS".equals(pattern) && !"uuuu-MM-dd'T'HH:mm:ss.SSS".equals(pattern)) {
                                return false;
                            }
                            DateTimeFormatter dateTime = DateTimeFormatter.ofPattern(pattern).withResolverStyle(ResolverStyle.STRICT);
                            return dateTime.format(LocalDateTime.parse(input, dateTime)).equals(input) &&
                                    input.charAt(0) >= '0' && input.charAt(0) <= '9';
                        default:
                            return false;
                    }
                } catch (DateTimeParseException ignored) {
                    return false;
                }
            }

            private @Nullable String knownPattern(Expression expression) {
                return knownPattern(expression, new ArrayDeque<>());
            }

            private @Nullable String knownPattern(@Nullable Expression pattern, Deque<JavaType.Variable> resolving) {
                Expression expression = Expression.unwrap(pattern);
                if (expression instanceof J.Literal) {
                    Object value = ((J.Literal) expression).getValue();
                    return value instanceof String ? (String) value : null;
                }
                if (expression instanceof J.Binary && ((J.Binary) expression).getOperator() == J.Binary.Type.Addition) {
                    J.Binary concatenation = (J.Binary) expression;
                    String left = knownPattern(concatenation.getLeft(), resolving);
                    String right = knownPattern(concatenation.getRight(), resolving);
                    return left == null || right == null ? null : left + right;
                }
                JavaType.Variable variable = variable(expression);
                if (variable == null || resolving.contains(variable)) {
                    return null;
                }
                if (expression instanceof J.FieldAccess) {
                    JavaType.FullyQualified owner = TypeUtils.asFullyQualified(variable.getOwner());
                    if (!variable.hasFlags(Flag.Static, Flag.Final) || owner == null ||
                            JodaDateTimeConstantsToJavaTime.staticField(expression, owner.getFullyQualifiedName()) == null) {
                        return null;
                    }
                }
                List<J.VariableDeclarations.NamedVariable> declared = new ArrayList<>();
                for (J.VariableDeclarations.NamedVariable v : declarationsNamed(variable.getName())) {
                    if (variable.equals(v.getVariableType())) {
                        declared.add(v);
                    }
                }
                if (declared.isEmpty()) {
                    return isStaticFinalPattern(variable) ? externalPatterns.apply(variable) : null;
                }
                Expression initializer = stableInitializer(variable, declared);
                if (initializer == null) {
                    return null;
                }
                resolving.push(variable);
                try {
                    return knownPattern(initializer, resolving);
                } finally {
                    resolving.pop();
                }
            }

            private @Nullable Expression stableInitializer(JavaType.Variable variable, List<J.VariableDeclarations.NamedVariable> declared) {
                if (declared.size() != 1 || written.contains(variable)) {
                    return null;
                }
                if (!variable.hasFlags(Flag.Final) && !(variable.getOwner() instanceof JavaType.Method)) {
                    // a private static field keeps its initializer when only read by a later static field of its class
                    J.VariableDeclarations.NamedVariable enclosing = getCursor().firstEnclosing(J.VariableDeclarations.NamedVariable.class);
                    JavaType.Variable consumer = enclosing == null ? null : enclosing.getVariableType();
                    if (!variable.hasFlags(Flag.Private, Flag.Static) || consumer == null || !consumer.hasFlags(Flag.Static) ||
                            !TypeUtils.isOfType(variable.getOwner(), consumer.getOwner()) ||
                            declarationOrder.get(declared.get(0)) > declarationOrder.getOrDefault(enclosing, -1)) {
                        return null;
                    }
                }
                return declared.get(0).getInitializer();
            }

            /// The declarations by name, in source order, and the variables written to, of the compilation unit last
            /// resolved against, so that resolving the patterns of many formatters walks it once. `JavaType.Variable`
            /// overrides `equals` but not `hashCode`, so variables are compared rather than used as keys.
            private J.@Nullable CompilationUnit indexed;
            private final Map<String, List<J.VariableDeclarations.NamedVariable>> declarations = new HashMap<>();
            private final Map<J.VariableDeclarations.NamedVariable, Integer> declarationOrder = new IdentityHashMap<>();
            private final List<JavaType.@Nullable Variable> written = new ArrayList<>();

            private List<J.VariableDeclarations.NamedVariable> declarationsNamed(String name) {
                J.CompilationUnit cu = getCursor().firstEnclosing(J.CompilationUnit.class);
                if (cu == null) {
                    return emptyList();
                }
                if (indexed != cu) {
                    indexed = cu;
                    declarations.clear();
                    declarationOrder.clear();
                    written.clear();
                    new JavaIsoVisitor<Integer>() {
                        @Override
                        public J.VariableDeclarations.NamedVariable visitVariable(J.VariableDeclarations.NamedVariable v, Integer p) {
                            declarations.computeIfAbsent(v.getSimpleName(), k -> new ArrayList<>()).add(v);
                            declarationOrder.put(v, declarationOrder.size());
                            return super.visitVariable(v, p);
                        }

                        @Override
                        public J.Assignment visitAssignment(J.Assignment assignment, Integer p) {
                            written.add(variable(assignment.getVariable()));
                            return super.visitAssignment(assignment, p);
                        }

                        @Override
                        public J.AssignmentOperation visitAssignmentOperation(J.AssignmentOperation assignment, Integer p) {
                            written.add(variable(assignment.getVariable()));
                            return super.visitAssignmentOperation(assignment, p);
                        }
                    }.visit(cu, 0);
                }
                return declarations.getOrDefault(name, emptyList());
            }
        });
    }

    static boolean isStaticFinalPattern(JavaType.@Nullable Variable variable) {
        return variable != null && variable.hasFlags(Flag.Static, Flag.Final) &&
                TypeUtils.asFullyQualified(variable.getOwner()) != null && TypeUtils.isString(variable.getType());
    }

    private static boolean isNullLiteral(Expression expression) {
        Expression unwrapped = Expression.unwrap(expression);
        return unwrapped instanceof J.TypeCast ? isNullLiteral(((J.TypeCast) unwrapped).getExpression()) :
                J.Literal.isLiteralValue(unwrapped, null);
    }

    private static JavaType.@Nullable Variable variable(@Nullable Expression expression) {
        Expression unwrapped = Expression.unwrap(expression);
        if (unwrapped instanceof J.Identifier) {
            return ((J.Identifier) unwrapped).getFieldType();
        }
        return unwrapped instanceof J.FieldAccess ? ((J.FieldAccess) unwrapped).getName().getFieldType() : null;
    }

    private static boolean isLocaleConstant(Expression expression) {
        JavaType.Variable constant = JodaDateTimeConstantsToJavaTime.staticField(expression, "java.util.Locale");
        return constant != null && constant.hasFlags(Flag.Static, Flag.Final) &&
                TypeUtils.isOfClassType(constant.getType(), "java.util.Locale");
    }

    private static boolean hasUtcZone(J.MethodInvocation method) {
        if (WITH_ZONE_UTC.matches(method)) {
            return true;
        }
        if (!WITH_ZONE.matches(method)) {
            return false;
        }
        JavaType.Variable zone = JodaDateTimeConstantsToJavaTime.staticField(
                Expression.unwrap(method.getArguments().get(0)), "org.joda.time.DateTimeZone");
        return zone != null && "UTC".equals(zone.getName());
    }

    private static @Nullable String javaType(@Nullable Expression expression) {
        return expression == null ? null : JodaTimeTypes.javaTimeType(expression.getType());
    }

    private static boolean hasLetter(String pattern, String letters) {
        boolean quoted = false;
        for (char c : pattern.toCharArray()) {
            if (c == '\'') {
                quoted = !quoted;
            } else if (!quoted && letters.indexOf(c) >= 0) {
                return true;
            }
        }
        return false;
    }

    // Joda-Time uses replacement characters or empty text for fields a partial lacks.
    private static boolean hasSupportedPrintFields(String pattern, String receiverType) {
        switch (receiverType) {
            case "java.time.LocalDate":
                return !hasLetter(pattern, "aHhKkmsSXxZ");
            case "java.time.LocalTime":
                return !hasLetter(pattern, "GuyEDMdXxZ");
            case "java.time.LocalDateTime":
                return !hasLetter(pattern, "XxZ");
            default:
                return true;
        }
    }

    private static String patternArgument(String translated, boolean retainPattern) {
        return retainPattern ? "#{any(java.lang.String)}" : "\"" +
                translated.replace("\\", "\\\\").replace("\"", "\\\"")
                        .replace("\b", "\\b").replace("\t", "\\t").replace("\n", "\\n")
                        .replace("\f", "\\f").replace("\r", "\\r") + "\"";
    }

    /// Translates patterns whose formatting semantics are supported by the Java formatter.
    static @Nullable String translatePattern(String pattern) {
        if (pattern.isEmpty()) {
            return null;
        }
        StringBuilder translated = new StringBuilder();
        int i = 0;
        while (i < pattern.length()) {
            char c = pattern.charAt(i);
            if (isPatternLetter(c)) {
                int end = i + 1;
                while (end < pattern.length() && pattern.charAt(end) == c) {
                    end++;
                }
                String letters = translateLetters(c, end - i);
                if (letters == null) {
                    return null;
                }
                translated.append(letters);
                i = end;
                continue;
            }

            // Combine adjacent literal characters so adjacent quotes cannot become an escaped apostrophe.
            StringBuilder literal = new StringBuilder();
            boolean quoted = false;
            while (i < pattern.length() && (quoted || !isPatternLetter(pattern.charAt(i)))) {
                char value = pattern.charAt(i++);
                if (value != '\'') {
                    literal.append(value);
                } else if (i < pattern.length() && pattern.charAt(i) == '\'') {
                    literal.append('\'');
                    i++;
                } else {
                    quoted = !quoted;
                }
            }
            if (quoted) {
                return null;
            }
            appendLiteral(translated, literal);
        }
        return translated.length() == 0 ? null : translated.toString();
    }

    private static boolean isPatternLetter(char value) {
        return (value >= 'a' && value <= 'z') || (value >= 'A' && value <= 'Z');
    }

    private static void appendLiteral(StringBuilder pattern, StringBuilder literal) {
        String text = literal.toString();
        if (!text.chars().anyMatch(c -> isPatternLetter((char) c) || "[]{}#".indexOf(c) >= 0)) {
            pattern.append(text.replace("'", "''"));
            return;
        }
        int first = 0;
        while (first < text.length() && text.charAt(first) == '\'') {
            pattern.append("''");
            first++;
        }
        int last = text.length();
        while (last > first && text.charAt(last - 1) == '\'') {
            last--;
        }
        pattern.append('\'').append(text.substring(first, last).replace("'", "''")).append('\'');
        for (int i = last; i < text.length(); i++) {
            pattern.append("''");
        }
    }

    private static @Nullable String printFormatter(String pattern, boolean retainPattern, @Nullable String locale) {
        String effectiveLocale = locale == null ? "java.util.Locale.getDefault()" : locale;
        if (!hasLetter(pattern, "uy")) {
            return "java.time.format.DateTimeFormatter.ofPattern(" + patternArgument(pattern, retainPattern) + ", " + effectiveLocale + ")";
        }
        StringBuilder formatter = new StringBuilder("new java.time.format.DateTimeFormatterBuilder()");
        boolean quoted = false;
        int segment = 0;
        for (int i = 0; i < pattern.length(); i++) {
            char letter = pattern.charAt(i);
            if (letter == '\'') {
                quoted = !quoted;
            } else if (!quoted && (letter == 'u' || letter == 'y')) {
                int end = i + 1;
                while (end < pattern.length() && pattern.charAt(end) == letter) {
                    end++;
                }
                int width = end - i;
                if (width > 19) {
                    return null;
                }
                if (width != 2) {
                    appendPattern(formatter, pattern.substring(segment, i));
                    String field = letter == 'u' ? "YEAR" : "YEAR_OF_ERA";
                    String sign = letter == 'u' ? "NORMAL" : "NOT_NEGATIVE";
                    formatter.append(".appendValue(java.time.temporal.ChronoField.").append(field).append(", ").append(width)
                            .append(", ").append(Math.max(width, 9)).append(", java.time.format.SignStyle.").append(sign).append(')');
                    segment = end;
                }
                i = end - 1;
            }
        }
        appendPattern(formatter, pattern.substring(segment));
        return formatter.append(".toFormatter(").append(effectiveLocale).append(")").toString();
    }

    private static void appendPattern(StringBuilder formatter, String pattern) {
        if (!pattern.isEmpty()) {
            formatter.append(".appendPattern(").append(patternArgument(pattern, false)).append(')');
        }
    }

    private static @Nullable String translateLetters(char letter, int count) {
        switch (letter) {
            case 'Y':
                return repeat(count == 2 ? 'u' : 'y', count);
            case 'y':
                return repeat('u', count);
            case 'S':
                return count <= 3 ? repeat(letter, count) : null;
            case 'G':
                return "G";
            case 'M':
            case 'E':
                return repeat(letter, Math.min(count, 4));
            case 'a':
                return "a";
            case 'd':
            case 'H':
            case 'h':
            case 'm':
            case 's':
            case 'K':
            case 'k':
                return count <= 2 ? repeat(letter, count) : null;
            case 'D':
                return count <= 3 ? repeat(letter, count) : null;
            case 'Z':
                return count == 1 ? "Z" : count == 2 ? "xxx" : null;
            default:
                return null;
        }
    }

    private static String repeat(char letter, int count) {
        StringBuilder repeated = new StringBuilder();
        for (int i = 0; i < count; i++) {
            repeated.append(letter);
        }
        return repeated.toString();
    }
}
