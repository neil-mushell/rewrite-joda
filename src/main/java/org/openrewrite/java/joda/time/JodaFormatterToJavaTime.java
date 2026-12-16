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
import org.openrewrite.java.ShortenFullyQualifiedTypeReferences;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.Flag;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.JavaSourceFile;
import org.openrewrite.java.tree.TypeUtils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.concurrent.atomic.AtomicReference;

@Value
@EqualsAndHashCode(callSuper = false)
public class JodaFormatterToJavaTime extends Recipe {
    String displayName = "Migrate Joda-Time formatter to Java time";

    String description = "Migrates Joda-Time `DateTimeFormatter`, `DateTimeFormat` and `ISODateTimeFormat` method calls to " +
            "their Java time equivalents. Patterns are translated where Joda-Time and `java.time` read a pattern letter " +
            "differently, and left alone when there is no exact translation.";

    private static final MethodMatcher FOR_PATTERN = new MethodMatcher("org.joda.time.format.DateTimeFormat forPattern(String)");
    private static final MethodMatcher STYLE = new MethodMatcher("org.joda.time.format.DateTimeFormat *()");
    private static final MethodMatcher ISO = new MethodMatcher("org.joda.time.format.ISODateTimeFormat *()");

    private static final MethodMatcher PARSE_DATE_TIME = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseDateTime(String)");
    private static final MethodMatcher DATE_TIME_PARSE = new MethodMatcher("org.joda.time.DateTime parse(String, org.joda.time.format.DateTimeFormatter)");
    private static final MethodMatcher PARSE_MILLIS = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseMillis(String)");
    private static final MethodMatcher PARSE_LOCAL_DATE = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseLocalDate(String)");
    private static final MethodMatcher PARSE_LOCAL_TIME = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseLocalTime(String)");
    private static final MethodMatcher PARSE_LOCAL_DATE_TIME = new MethodMatcher("org.joda.time.format.DateTimeFormatter parseLocalDateTime(String)");
    private static final MethodMatcher PRINT_LONG = new MethodMatcher("org.joda.time.format.DateTimeFormatter print(long)");
    private static final MethodMatcher PRINT_READABLE_INSTANT = new MethodMatcher("org.joda.time.format.DateTimeFormatter print(org.joda.time.ReadableInstant)");
    private static final MethodMatcher PRINT_READABLE_PARTIAL = new MethodMatcher("org.joda.time.format.DateTimeFormatter print(org.joda.time.ReadablePartial)");
    private static final MethodMatcher WITH_ZONE_UTC = new MethodMatcher("org.joda.time.format.DateTimeFormatter withZoneUTC()");

    private static final MethodMatcher TO_STRING_PATTERN = new MethodMatcher("org.joda.time..* toString(String)");
    private static final MethodMatcher TO_STRING_PATTERN_LOCALE = new MethodMatcher("org.joda.time..* toString(String, java.util.Locale)");
    private static final MethodMatcher PARTIAL_TO_STRING_FORMATTER = new MethodMatcher("org.joda.time.base.AbstractPartial toString(org.joda.time.format.DateTimeFormatter)", true);

    private static final Map<String, String> STYLES = new HashMap<>();
    private static final Map<String, String> ISO_FORMATS = new HashMap<>();

    static {
        STYLES.put("shortDate", "ofLocalizedDate(FormatStyle.SHORT)");
        STYLES.put("mediumDate", "ofLocalizedDate(FormatStyle.MEDIUM)");
        STYLES.put("longDate", "ofLocalizedDate(FormatStyle.LONG)");
        STYLES.put("fullDate", "ofLocalizedDate(FormatStyle.FULL)");
        STYLES.put("shortTime", "ofLocalizedTime(FormatStyle.SHORT)");
        STYLES.put("mediumTime", "ofLocalizedTime(FormatStyle.MEDIUM)");
        STYLES.put("longTime", "ofLocalizedTime(FormatStyle.LONG)");
        STYLES.put("fullTime", "ofLocalizedTime(FormatStyle.FULL)");
        STYLES.put("shortDateTime", "ofLocalizedDateTime(FormatStyle.SHORT, FormatStyle.SHORT)");
        STYLES.put("mediumDateTime", "ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.MEDIUM)");
        STYLES.put("longDateTime", "ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.LONG)");
        STYLES.put("fullDateTime", "ofLocalizedDateTime(FormatStyle.FULL, FormatStyle.FULL)");

        // Joda-Time always prints the milliseconds of `dateTime()`, where `ISO_OFFSET_DATE_TIME` drops trailing zeros
        ISO_FORMATS.put("date", "DateTimeFormatter.ISO_LOCAL_DATE");
        ISO_FORMATS.put("basicDate", "DateTimeFormatter.ofPattern(\"yyyyMMdd\")");
        ISO_FORMATS.put("dateTime", "DateTimeFormatter.ofPattern(\"yyyy-MM-dd'T'HH:mm:ss.SSSXXX\")");
        ISO_FORMATS.put("dateTimeNoMillis", "DateTimeFormatter.ofPattern(\"yyyy-MM-dd'T'HH:mm:ssXXX\")");
        ISO_FORMATS.put("dateHourMinute", "DateTimeFormatter.ofPattern(\"yyyy-MM-dd'T'HH:mm\")");
        ISO_FORMATS.put("dateHourMinuteSecond", "DateTimeFormatter.ofPattern(\"yyyy-MM-dd'T'HH:mm:ss\")");
        ISO_FORMATS.put("dateHourMinuteSecondMillis", "DateTimeFormatter.ofPattern(\"yyyy-MM-dd'T'HH:mm:ss.SSS\")");
        ISO_FORMATS.put("hourMinute", "DateTimeFormatter.ofPattern(\"HH:mm\")");
        ISO_FORMATS.put("hourMinuteSecond", "DateTimeFormatter.ofPattern(\"HH:mm:ss\")");
        ISO_FORMATS.put("yearMonth", "DateTimeFormatter.ofPattern(\"yyyy-MM\")");

    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return getVisitor(variable -> null);
    }

    TreeVisitor<?, ExecutionContext> getVisitor(Function<JavaType.Variable, @Nullable String> externalPatterns) {
        return Preconditions.check(new UsesType<>("org.joda.time..*", true), new JavaVisitor<ExecutionContext>() {
            @Override
            public J visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                J.MethodInvocation m = (J.MethodInvocation) super.visitMethodInvocation(method, ctx);

                if (FOR_PATTERN.matches(method)) {
                    Expression pattern = m.getArguments().get(0);
                    String original = knownPattern(pattern);
                    String translated = original == null ? null : translatePattern(original);
                    if (translated == null) {
                        return m;
                    }
                    boolean retainPattern = !(pattern instanceof J.Literal) && translated.equals(original);
                    maybeAddImport("java.time.format.DateTimeFormatter");
                    JavaTemplate template = JavaTemplate.builder("DateTimeFormatter.ofPattern(" + patternArgument(translated, retainPattern) + ")")
                            .imports("java.time.format.DateTimeFormatter").build();
                    return retainPattern ?
                            template.apply(getCursor(), m.getCoordinates().replace(), pattern) :
                            template.apply(getCursor(), m.getCoordinates().replace());
                }
                if (STYLE.matches(method) && STYLES.containsKey(m.getSimpleName())) {
                    maybeAddImport("java.time.format.DateTimeFormatter");
                    maybeAddImport("java.time.format.FormatStyle");
                    return JavaTemplate.builder("DateTimeFormatter." + STYLES.get(m.getSimpleName()))
                            .imports("java.time.format.DateTimeFormatter", "java.time.format.FormatStyle").build()
                            .apply(getCursor(), m.getCoordinates().replace());
                }
                if (ISO.matches(method) && ISO_FORMATS.containsKey(m.getSimpleName())) {
                    maybeRemoveImport("org.joda.time.format.ISODateTimeFormat");
                    maybeAddImport("java.time.format.DateTimeFormatter");
                    return JavaTemplate.builder(ISO_FORMATS.get(m.getSimpleName()))
                            .imports("java.time.format.DateTimeFormatter").build()
                            .apply(getCursor(), m.getCoordinates().replace());
                }

                // Joda-Time fills in the formatter's zone, or the default zone, when the text has none
                if (PARSE_DATE_TIME.matches(method) || PARSE_MILLIS.matches(method)) {
                    return parseZoned(m, m.getArguments().get(0), m.getSelect(), PARSE_MILLIS.matches(method) ? ".toInstant().toEpochMilli()" : "");
                }
                if (DATE_TIME_PARSE.matches(method)) {
                    return parseZoned(m, m.getArguments().get(0), m.getArguments().get(1), "");
                }
                if (PARSE_LOCAL_DATE.matches(method) || PARSE_LOCAL_TIME.matches(method) || PARSE_LOCAL_DATE_TIME.matches(method)) {
                    String type = PARSE_LOCAL_DATE.matches(method) ? "LocalDate" : PARSE_LOCAL_TIME.matches(method) ? "LocalTime" : "LocalDateTime";
                    maybeAddImport("java.time." + type);
                    return JavaTemplate.builder(type + ".parse(#{any(java.lang.String)}, #{any(java.time.format.DateTimeFormatter)})")
                            .imports("java.time." + type).build()
                            .apply(getCursor(), m.getCoordinates().replace(), m.getArguments().get(0), m.getSelect());
                }

                if (PRINT_LONG.matches(method)) {
                    maybeAddImport("java.time.ZonedDateTime");
                    maybeAddImport("java.time.Instant");
                    maybeAddImport("java.time.ZoneId");
                    return JavaTemplate
                            .builder("ZonedDateTime.ofInstant(Instant.ofEpochMilli(#{any(long)}), ZoneId.systemDefault()).format(#{any(java.time.format.DateTimeFormatter)})")
                            .imports("java.time.ZonedDateTime", "java.time.Instant", "java.time.ZoneId").build()
                            .apply(getCursor(), m.getCoordinates().replace(),
                                    m.getArguments().get(0), m.getSelect());
                }
                if (PRINT_READABLE_INSTANT.matches(method)) {
                    Expression instant = m.getArguments().get(0);
                    if (JodaTimeTypes.isInstant(instant.getType())) {
                        // Joda-Time prints an `Instant` in UTC, unless the formatter has a zone
                        maybeAddImport("java.time.ZoneOffset");
                        return JavaTemplate.builder("#{any(java.time.Instant)}.atZone(ZoneOffset.UTC).format(#{any(java.time.format.DateTimeFormatter)})")
                                .imports("java.time.ZoneOffset").build()
                                .apply(getCursor(), m.getCoordinates().replace(), instant, m.getSelect());
                    }
                    if (isZonedDateTime(instant)) {
                        return JavaTemplate.apply("#{any(java.time.ZonedDateTime)}.format(#{any(java.time.format.DateTimeFormatter)})",
                                getCursor(), m.getCoordinates().replace(), instant, m.getSelect());
                    }
                    return m;
                }
                if (PRINT_READABLE_PARTIAL.matches(method) && javaType(m.getArguments().get(0)) != null) {
                    return JavaTemplate.apply("#{any(java.time.format.DateTimeFormatter)}.format(#{any(" + javaType(m.getArguments().get(0)) + ")})",
                            getCursor(), m.getCoordinates().replace(), m.getSelect(), m.getArguments().get(0));
                }
                if (WITH_ZONE_UTC.matches(method)) {
                    maybeAddImport("java.time.ZoneOffset");
                    return JavaTemplate
                            .builder("#{any(java.time.format.DateTimeFormatter)}.withZone(ZoneOffset.UTC)")
                            .imports("java.time.ZoneOffset").build()
                            .apply(getCursor(), m.getCoordinates().replace(), m.getSelect());
                }

                if (TO_STRING_PATTERN.matches(method) || TO_STRING_PATTERN_LOCALE.matches(method)) {
                    String receiverType = javaType(m.getSelect());
                    boolean withLocale = m.getArguments().size() == 2;
                    Expression pattern = m.getArguments().get(0);
                    if (!withLocale && receiverType != null && isNullLiteral(pattern)) {
                        return formatDefault(m, receiverType);
                    }
                    String original = knownPattern(pattern);
                    String translated = original == null ? null : translatePattern(original, true);
                    if (receiverType == null || translated == null) {
                        return m;
                    }
                    boolean retainPattern = !(pattern instanceof J.Literal) && translated.equals(original);
                    String locale = null;
                    if (withLocale) {
                        locale = isLocaleConstant(m.getArguments().get(1)) ? "#{any(java.util.Locale)}" :
                                "java.util.Optional.ofNullable(#{any(java.util.Locale)}).orElseGet(java.util.Locale::getDefault)";
                    }
                    String formatter = printFormatter(translated, retainPattern, locale);
                    if (formatter == null) {
                        return m;
                    }
                    String receiver = "java.time.Instant".equals(receiverType) ?
                            "#{any(java.time.Instant)}.atZone(java.time.ZoneOffset.UTC)" : "#{any(" + receiverType + ")}";
                    JavaTemplate template = JavaTemplate.builder(receiver + ".format(" + formatter + ")").build();
                    J rewritten;
                    if (retainPattern) {
                        rewritten = withLocale ?
                                template.apply(getCursor(), m.getCoordinates().replace(), m.getSelect(), pattern, m.getArguments().get(1)) :
                                template.apply(getCursor(), m.getCoordinates().replace(), m.getSelect(), pattern);
                    } else {
                        rewritten = withLocale ?
                                template.apply(getCursor(), m.getCoordinates().replace(), m.getSelect(), m.getArguments().get(1)) :
                                template.apply(getCursor(), m.getCoordinates().replace(), m.getSelect());
                    }
                    doAfterVisit(ShortenFullyQualifiedTypeReferences.modifyOnly(rewritten));
                    return rewritten;
                }
                if (PARTIAL_TO_STRING_FORMATTER.matches(method) && javaType(m.getSelect()) != null) {
                    return JavaTemplate.apply("#{any(" + javaType(m.getSelect()) + ")}.format(#{any(java.time.format.DateTimeFormatter)})",
                            getCursor(), m.getCoordinates().replace(), m.getSelect(), m.getArguments().get(0));
                }
                return m;
            }

            private J formatDefault(J.MethodInvocation method, String receiverType) {
                String prefix = "new java.time.format.DateTimeFormatterBuilder()";
                String date = ".appendValue(java.time.temporal.ChronoField.YEAR, 4, 9, java.time.format.SignStyle.NORMAL)";
                String formatter;
                switch (receiverType) {
                    case "java.time.ZonedDateTime":
                        formatter = prefix + date + ".appendPattern(\"-MM-dd'T'HH:mm:ss.SSS\").appendOffset(\"+HH:MM:ss\", \"Z\")";
                        break;
                    case "java.time.LocalDateTime":
                        formatter = prefix + date + ".appendPattern(\"-MM-dd'T'HH:mm:ss.SSS\")";
                        break;
                    case "java.time.LocalDate":
                        formatter = prefix + date + ".appendPattern(\"-MM-dd\")";
                        break;
                    case "java.time.LocalTime":
                        formatter = prefix + ".appendPattern(\"HH:mm:ss.SSS\")";
                        break;
                    default:
                        return method;
                }
                J rewritten = JavaTemplate.builder("#{any(" + receiverType + ")}.format(" + formatter + ".toFormatter())")
                        .build()
                        .apply(getCursor(), method.getCoordinates().replace(), method.getSelect());
                doAfterVisit(ShortenFullyQualifiedTypeReferences.modifyOnly(rewritten));
                return rewritten;
            }

            /// Joda-Time fills in the fields that the text does not have: the zone of the formatter or the default zone,
            /// and the start of the day. `java.time` only parses what is there, so the parse is only migrated when the
            /// pattern of the formatter is known.
            private J parseZoned(J.MethodInvocation m, Expression text, @Nullable Expression formatter, String suffix) {
                String pattern = formatter == null ? null : patternOf(formatter);
                if (formatter == null || pattern == null || !hasLetter(pattern, "yYu") || !hasLetter(pattern, "ML") || !hasLetter(pattern, "dD")) {
                    return m;
                }
                boolean zoned = hasZone(formatter);
                maybeAddImport("java.time.ZonedDateTime");
                if (!hasLetter(pattern, "HhKkmsS")) {
                    if (zoned && !JodaDateTimeToJavaTime.isSimple(formatter)) {
                        return m;
                    }
                    maybeAddImport("java.time.LocalDate");
                    maybeAddImport("java.time.ZoneId");
                    return JavaTemplate.builder("LocalDate.parse(#{any(java.lang.String)}, #{any(java.time.format.DateTimeFormatter)}).atStartOfDay(" +
                                    (zoned ? "#{any(java.time.format.DateTimeFormatter)}.getZone()" : "ZoneId.systemDefault()") + ")" + suffix)
                            .imports("java.time.LocalDate", "java.time.ZoneId").build()
                            .apply(getCursor(), m.getCoordinates().replace(), zoned ? new Object[]{text, formatter, formatter} : new Object[]{text, formatter});
                }
                if (zoned) {
                    return JavaTemplate.builder("ZonedDateTime.parse(#{any(java.lang.String)}, #{any(java.time.format.DateTimeFormatter)})" + suffix)
                            .imports("java.time.ZonedDateTime").build()
                            .apply(getCursor(), m.getCoordinates().replace(), text, formatter);
                }
                maybeAddImport("java.time.ZoneId");
                return JavaTemplate.builder("ZonedDateTime.parse(#{any(java.lang.String)}, #{any(java.time.format.DateTimeFormatter)}.withZone(ZoneId.systemDefault()))" + suffix)
                        .imports("java.time.ZonedDateTime", "java.time.ZoneId").build()
                        .apply(getCursor(), m.getCoordinates().replace(), text, formatter);
            }

            private @Nullable String patternOf(Expression formatter) {
                if (formatter instanceof J.MethodInvocation) {
                    J.MethodInvocation invocation = (J.MethodInvocation) formatter;
                    String name = invocation.getSimpleName();
                    if (("forPattern".equals(name) || "ofPattern".equals(name)) && !invocation.getArguments().isEmpty()) {
                        return knownPattern(invocation.getArguments().get(0));
                    }
                    if (ISO.matches(invocation) && ISO_FORMATS.containsKey(name)) {
                        String code = ISO_FORMATS.get(name);
                        return code.contains("\"") ? code.substring(code.indexOf('"') + 1, code.lastIndexOf('"')) :
                                code.endsWith("ISO_LOCAL_DATE") ? "yyyy-MM-dd" : null;
                    }
                    if (("withZone".equals(name) || "withZoneUTC".equals(name) || "withLocale".equals(name)) && invocation.getSelect() != null) {
                        return patternOf(invocation.getSelect());
                    }
                    return null;
                }
                if (formatter instanceof J.FieldAccess && "ISO_LOCAL_DATE".equals(((J.FieldAccess) formatter).getSimpleName())) {
                    return "yyyy-MM-dd";
                }
                Expression initializer = initializer(formatter);
                return initializer == null ? null : patternOf(initializer);
            }

            private boolean hasZone(Expression formatter) {
                if (formatter instanceof J.MethodInvocation) {
                    J.MethodInvocation invocation = (J.MethodInvocation) formatter;
                    String name = invocation.getSimpleName();
                    return "withZone".equals(name) || "withZoneUTC".equals(name) ||
                            invocation.getSelect() != null && TypeUtils.isOfType(invocation.getType(), invocation.getSelect().getType()) &&
                                    hasZone(invocation.getSelect());
                }
                Expression initializer = initializer(formatter);
                return initializer != null && hasZone(initializer);
            }

            private @Nullable String knownPattern(Expression expression) {
                return knownPattern(expression, new HashSet<>());
            }

            private @Nullable String knownPattern(@Nullable Expression expression, Set<JavaType.Variable> resolving) {
                if (expression instanceof J.Literal) {
                    Object value = ((J.Literal) expression).getValue();
                    return value instanceof String ? (String) value : null;
                }
                if (expression instanceof J.Parentheses && ((J.Parentheses<?>) expression).getTree() instanceof Expression) {
                    return knownPattern((Expression) ((J.Parentheses<?>) expression).getTree(), resolving);
                }
                if (expression instanceof J.Binary && ((J.Binary) expression).getOperator() == J.Binary.Type.Addition) {
                    J.Binary concatenation = (J.Binary) expression;
                    String left = knownPattern(concatenation.getLeft(), resolving);
                    String right = knownPattern(concatenation.getRight(), resolving);
                    return left == null || right == null ? null : left + right;
                }
                JavaType.Variable variable = variable(expression);
                if (variable == null || !resolving.add(variable)) {
                    return null;
                }
                try {
                    if (expression instanceof J.FieldAccess) {
                        Expression target = ((J.FieldAccess) expression).getTarget();
                        if (!variable.hasFlags(Flag.Static, Flag.Final) || !(target instanceof J.Identifier) ||
                                ((J.Identifier) target).getFieldType() != null ||
                                !TypeUtils.isOfType(target.getType(), variable.getOwner())) {
                            return null;
                        }
                    }
                    Expression local = stableInitializer(variable);
                    return local == null ? isStaticFinalPattern(variable) ? externalPatterns.apply(variable) : null :
                            knownPattern(local, resolving);
                } finally {
                    resolving.remove(variable);
                }
            }

            private @Nullable Expression stableInitializer(JavaType.Variable variable) {
                J.CompilationUnit cu = getCursor().firstEnclosing(J.CompilationUnit.class);
                boolean privateStatic = variable.hasFlags(Flag.Private, Flag.Static);
                boolean requiresEarlierInitializer = privateStatic && !variable.hasFlags(Flag.Final);
                J.VariableDeclarations.NamedVariable enclosing = getCursor().firstEnclosing(J.VariableDeclarations.NamedVariable.class);
                JavaType.Variable consumer = enclosing == null ? null : enclosing.getVariableType();
                if (cu == null || !privateStatic && !variable.hasFlags(Flag.Final) && !(variable.getOwner() instanceof JavaType.Method) ||
                        requiresEarlierInitializer && (consumer == null || !consumer.hasFlags(Flag.Static) ||
                                !TypeUtils.isOfType(variable.getOwner(), consumer.getOwner()))) {
                    return null;
                }
                AtomicReference<@Nullable Expression> found = new AtomicReference<>();
                int[] declarations = {0};
                boolean[] written = {false};
                boolean[] initializedBeforeUse = {false};
                new JavaIsoVisitor<Integer>() {
                    @Override
                    public J.VariableDeclarations.NamedVariable visitVariable(J.VariableDeclarations.NamedVariable v, Integer p) {
                        if (variable.equals(v.getVariableType())) {
                            declarations[0]++;
                            found.set(v.getInitializer());
                        }
                        if (requiresEarlierInitializer && v == enclosing) {
                            initializedBeforeUse[0] = declarations[0] == 1;
                        }
                        return super.visitVariable(v, p);
                    }

                    @Override
                    public J.Assignment visitAssignment(J.Assignment assignment, Integer p) {
                        written[0] |= variable.equals(variable(assignment.getVariable()));
                        return super.visitAssignment(assignment, p);
                    }

                    @Override
                    public J.AssignmentOperation visitAssignmentOperation(J.AssignmentOperation assignment, Integer p) {
                        written[0] |= variable.equals(variable(assignment.getVariable()));
                        return super.visitAssignmentOperation(assignment, p);
                    }
                }.visit(cu, 0);
                return declarations[0] == 1 && !written[0] && (!requiresEarlierInitializer || initializedBeforeUse[0]) ?
                        found.get() : null;
            }

            private boolean isNullLiteral(Expression expression) {
                if (expression instanceof J.Parentheses && ((J.Parentheses<?>) expression).getTree() instanceof Expression) {
                    return isNullLiteral((Expression) ((J.Parentheses<?>) expression).getTree());
                }
                if (expression instanceof J.TypeCast) {
                    return isNullLiteral(((J.TypeCast) expression).getExpression());
                }
                return expression instanceof J.Literal && ((J.Literal) expression).getValue() == null;
            }

            private JavaType.@Nullable Variable variable(@Nullable Expression expression) {
                if (expression instanceof J.Parentheses && ((J.Parentheses<?>) expression).getTree() instanceof Expression) {
                    return variable((Expression) ((J.Parentheses<?>) expression).getTree());
                }
                if (expression instanceof J.Identifier) {
                    return ((J.Identifier) expression).getFieldType();
                }
                return expression instanceof J.FieldAccess ? ((J.FieldAccess) expression).getName().getFieldType() : null;
            }

            private @Nullable Expression initializer(Expression expression) {
                if (!(expression instanceof J.Identifier) || ((J.Identifier) expression).getFieldType() == null) {
                    return null;
                }
                JavaType.Variable variable = ((J.Identifier) expression).getFieldType();
                J.CompilationUnit cu = getCursor().firstEnclosing(J.CompilationUnit.class);
                if (cu == null) {
                    return null;
                }
                AtomicReference<@Nullable Expression> found = new AtomicReference<>();
                new JavaIsoVisitor<Integer>() {
                    @Override
                    public J.VariableDeclarations.NamedVariable visitVariable(J.VariableDeclarations.NamedVariable v, Integer p) {
                        if (v.getVariableType() != null && v.getSimpleName().equals(variable.getName()) &&
                                String.valueOf(v.getVariableType().getOwner()).equals(String.valueOf(variable.getOwner()))) {
                            found.set(v.getInitializer());
                        }
                        return v;
                    }
                }.visit(cu, 0);
                return found.get();
            }
        });
    }

    static boolean isStaticFinalPattern(JavaType.@Nullable Variable variable) {
        return variable != null && variable.hasFlags(Flag.Static, Flag.Final) &&
                variable.getOwner() instanceof JavaType.FullyQualified && TypeUtils.isString(variable.getType());
    }

    static String patternKey(JavaType.Variable variable) {
        return ((JavaType.FullyQualified) variable.getOwner()).getFullyQualifiedName() + "#" + variable.getName();
    }

    static boolean mayUseExternalPattern(JavaSourceFile source, Set<String> declaredTypes) {
        if (!source.getTypesInUse().hasMethodUse(FOR_PATTERN) &&
                !source.getTypesInUse().hasMethodUse(TO_STRING_PATTERN) &&
                !source.getTypesInUse().hasMethodUse(TO_STRING_PATTERN_LOCALE)) {
            return false;
        }
        for (JavaType.Variable variable : source.getTypesInUse().getVariables()) {
            if (isStaticFinalPattern(variable) &&
                    !declaredTypes.contains(((JavaType.FullyQualified) variable.getOwner()).getFullyQualifiedName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLocaleConstant(Expression expression) {
        JavaType.Variable variable = expression instanceof J.Identifier ? ((J.Identifier) expression).getFieldType() :
                expression instanceof J.FieldAccess ? ((J.FieldAccess) expression).getName().getFieldType() : null;
        return variable != null && variable.hasFlags(Flag.Static, Flag.Final) &&
                TypeUtils.isOfClassType(variable.getOwner(), "java.util.Locale") &&
                TypeUtils.isOfClassType(variable.getType(), "java.util.Locale");
    }

    private static boolean isZonedDateTime(Expression expression) {
        return JodaTimeTypes.isDateTime(expression.getType());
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

    private static String patternArgument(String translated, boolean retainPattern) {
        return retainPattern ? "#{any(java.lang.String)}" : "\"" + escape(translated) + "\"";
    }

    private static String escape(String pattern) {
        return pattern.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /// Translates a Joda-Time pattern to one that means the same to `java.time`, or returns `null` when it can not
    /// be expressed exactly, such as the week-based fields whose `java.time` letters depend on the locale.
    static @Nullable String translatePattern(String pattern) {
        return translatePattern(pattern, false);
    }

    private static @Nullable String translatePattern(String pattern, boolean forPrinting) {
        StringBuilder translated = new StringBuilder();
        int i = 0;
        while (i < pattern.length()) {
            char c = pattern.charAt(i);
            if (c == '\'') {
                int end = i + 1;
                while (end < pattern.length() && pattern.charAt(end) != '\'') {
                    end++;
                }
                if (end >= pattern.length()) {
                    return null;
                }
                translated.append(pattern, i, end + 1);
                i = end + 1;
            } else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                int end = i;
                while (end < pattern.length() && pattern.charAt(end) == c) {
                    end++;
                }
                String letters = forPrinting && c == 'y' ? repeat('u', end - i) : translateLetters(c, end - i);
                if (letters == null) {
                    return null;
                }
                translated.append(letters);
                i = end;
            } else {
                // reserved for optional sections and future use in `java.time`, but literals in Joda-Time
                translated.append("[]{}#".indexOf(c) >= 0 ? "'" + c + "'" : String.valueOf(c));
                i++;
            }
        }
        return translated.toString();
    }

    private static @Nullable String printFormatter(String pattern, boolean retainPattern, @Nullable String locale) {
        if (!hasLetter(pattern, "u")) {
            return "java.time.format.DateTimeFormatter.ofPattern(" + patternArgument(pattern, retainPattern) +
                    (locale == null ? "" : ", " + locale) + ")";
        }
        StringBuilder formatter = new StringBuilder("new java.time.format.DateTimeFormatterBuilder()");
        boolean quoted = false;
        int segment = 0;
        for (int i = 0; i < pattern.length(); i++) {
            char letter = pattern.charAt(i);
            if (letter == '\'') {
                quoted = !quoted;
            } else if (!quoted && letter == 'u') {
                int end = i + 1;
                while (end < pattern.length() && pattern.charAt(end) == 'u') {
                    end++;
                }
                int width = end - i;
                if (width > 19) {
                    return null;
                }
                if (width != 2) {
                    appendPattern(formatter, pattern.substring(segment, i));
                    formatter.append(".appendValue(java.time.temporal.ChronoField.YEAR, ").append(width)
                            .append(", ").append(Math.max(width, 9)).append(", java.time.format.SignStyle.NORMAL)");
                    segment = end;
                }
                i = end - 1;
            }
        }
        appendPattern(formatter, pattern.substring(segment));
        return formatter.append(".toFormatter(").append(locale == null ? "" : locale).append(")").toString();
    }

    private static void appendPattern(StringBuilder formatter, String pattern) {
        if (!pattern.isEmpty()) {
            formatter.append(".appendPattern(").append(patternArgument(pattern, false)).append(')');
        }
    }

    private static @Nullable String translateLetters(char letter, int count) {
        switch (letter) {
            case 'Y':
                // year of era in Joda-Time, week-based year in `java.time`
                return repeat('y', count);
            case 'y':
            case 'S':
            case 'G':
                return repeat(letter, count);
            case 'M':
            case 'E':
            case 'z':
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
                return count == 1 ? "Z" : count == 2 ? "xxx" : "VV";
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
