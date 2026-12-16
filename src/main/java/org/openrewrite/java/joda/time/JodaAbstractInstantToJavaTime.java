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
import org.openrewrite.Cursor;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaTemplate;
import org.openrewrite.java.JavaVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.VariableNameUtils;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.Statement;
import org.openrewrite.java.tree.TypeUtils;

import java.util.ArrayDeque;
import java.util.Deque;

import static java.util.Collections.singletonList;

@Value
@EqualsAndHashCode(callSuper = false)
public class JodaAbstractInstantToJavaTime extends Recipe {
    String displayName = "Migrate Joda-Time `AbstractInstant` to Java time";

    String description = "Migrates Joda-Time `AbstractInstant` method calls to their Java time equivalents, for both " +
            "date times and instants.";

    private static final MethodMatcher DATE_TIME_MINUS = new MethodMatcher("org.joda.time.DateTime minus*(..)");
    private static final MethodMatcher DATE_TIME_NOW = new MethodMatcher("org.joda.time.DateTime now(..)");
    private static final MethodMatcher DATE_TIME_PLUS = new MethodMatcher("org.joda.time.DateTime plus*(..)");
    private static final MethodMatcher GET_MILLIS = new MethodMatcher("org.joda.time.base.BaseDateTime getMillis()");
    private static final MethodMatcher GET_MILLIS_READABLE = new MethodMatcher("org.joda.time.ReadableInstant getMillis()");
    private static final MethodMatcher INSTANT_MINUS = new MethodMatcher("org.joda.time.Instant minus(..)");
    private static final MethodMatcher INSTANT_NOW = new MethodMatcher("org.joda.time.Instant now()");
    private static final MethodMatcher INSTANT_PLUS = new MethodMatcher("org.joda.time.Instant plus(..)");
    private static final MethodMatcher IS_AFTER_INSTANT = new MethodMatcher("org.joda.time.ReadableInstant isAfter(org.joda.time.ReadableInstant)", true);
    private static final MethodMatcher IS_AFTER_LONG = new MethodMatcher("org.joda.time.base.AbstractInstant isAfter(long)", true);
    private static final MethodMatcher IS_AFTER_NOW = new MethodMatcher("org.joda.time.base.AbstractInstant isAfterNow()", true);
    private static final MethodMatcher IS_BEFORE_INSTANT = new MethodMatcher("org.joda.time.ReadableInstant isBefore(org.joda.time.ReadableInstant)", true);
    private static final MethodMatcher IS_BEFORE_LONG = new MethodMatcher("org.joda.time.base.AbstractInstant isBefore(long)", true);
    private static final MethodMatcher IS_BEFORE_NOW = new MethodMatcher("org.joda.time.base.AbstractInstant isBeforeNow()", true);
    private static final MethodMatcher IS_EQUAL_INSTANT = new MethodMatcher("org.joda.time.ReadableInstant isEqual(org.joda.time.ReadableInstant)", true);
    private static final MethodMatcher IS_EQUAL_LONG = new MethodMatcher("org.joda.time.base.AbstractInstant isEqual(long)", true);
    private static final MethodMatcher IS_EQUAL_NOW = new MethodMatcher("org.joda.time.base.AbstractInstant isEqualNow()", true);
    private static final MethodMatcher REQUIRE_NON_NULL = new MethodMatcher("java.util.Objects requireNonNull(..)");
    private static final MethodMatcher TO_DATE = new MethodMatcher("org.joda.time.base.AbstractInstant toDate()", true);
    private static final MethodMatcher TO_DATE_TIME = new MethodMatcher("org.joda.time.base.AbstractInstant toDateTime()", true);
    private static final MethodMatcher TO_DATE_TIME_ISO = new MethodMatcher("org.joda.time.base.AbstractInstant toDateTimeISO()", true);
    private static final MethodMatcher TO_DATE_TIME_ZONE = new MethodMatcher("org.joda.time.base.AbstractInstant toDateTime(org.joda.time.DateTimeZone)", true);
    private static final MethodMatcher TO_INSTANT = new MethodMatcher("org.joda.time.base.AbstractInstant toInstant()", true);
    private static final MethodMatcher TO_STRING_FORMATTER = new MethodMatcher("org.joda.time.base.AbstractInstant toString(org.joda.time.format.DateTimeFormatter)", true);
    private static final MethodMatcher ZONED_DATE_TIME_NOW = new MethodMatcher("java.time.ZonedDateTime now(..)");

    static boolean isReadableInstantComparison(JavaType.@Nullable Method method) {
        return IS_AFTER_INSTANT.matches(method) || IS_BEFORE_INSTANT.matches(method) || IS_EQUAL_INSTANT.matches(method);
    }

    static boolean isKnownNonNull(Expression expression) {
        if (expression instanceof J.Parentheses && ((J.Parentheses<?>) expression).getTree() instanceof Expression) {
            return isKnownNonNull((Expression) ((J.Parentheses<?>) expression).getTree());
        }
        if (expression instanceof J.TypeCast) {
            return isKnownNonNull(((J.TypeCast) expression).getExpression());
        }
        return expression instanceof J.NewClass || DATE_TIME_NOW.matches(expression) || INSTANT_NOW.matches(expression) ||
               DATE_TIME_PLUS.matches(expression) || DATE_TIME_MINUS.matches(expression) ||
               INSTANT_PLUS.matches(expression) || INSTANT_MINUS.matches(expression) || REQUIRE_NON_NULL.matches(expression) ||
               ZONED_DATE_TIME_NOW.matches(expression) || TO_INSTANT.matches(expression) && expression instanceof J.MethodInvocation &&
               isConcreteJodaInstant(((J.MethodInvocation) expression).getSelect());
    }

    private static boolean isConcreteJodaInstant(@Nullable Expression expression) {
        return expression != null && (TypeUtils.isOfClassType(expression.getType(), "org.joda.time.DateTime") ||
                                      TypeUtils.isOfClassType(expression.getType(), "org.joda.time.Instant"));
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return Preconditions.check(new UsesType<>("org.joda.time.*", true), new JavaVisitor<ExecutionContext>() {
            @Override
            public J visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                J.MethodInvocation m = (J.MethodInvocation) super.visitMethodInvocation(method, ctx);
                Expression select = m.getSelect();
                boolean isInstant = select != null && JodaTimeTypes.isInstant(select.getType());
                boolean isDateTime = select != null && JodaTimeTypes.isDateTime(select.getType());
                if (!isInstant && !isDateTime) {
                    return m;
                }
                String receiver = isInstant ? "#{any(java.time.Instant)}" : "#{any(java.time.ZonedDateTime)}";
                String instant = isInstant ? receiver : receiver + ".toInstant()";
                if (IS_AFTER_LONG.matches(method)) {
                    return replace(m, instant + ".isAfter(Instant.ofEpochMilli(#{any(long)}))", select, m.getArguments().get(0));
                }
                if (IS_BEFORE_LONG.matches(method)) {
                    return replace(m, instant + ".isBefore(Instant.ofEpochMilli(#{any(long)}))", select, m.getArguments().get(0));
                }
                if (IS_EQUAL_LONG.matches(method)) {
                    return replace(m, instant + ".equals(Instant.ofEpochMilli(#{any(long)}))", select, m.getArguments().get(0));
                }
                String comparison = IS_AFTER_INSTANT.matches(method) ? " > " :
                        IS_BEFORE_INSTANT.matches(method) ? " < " : IS_EQUAL_INSTANT.matches(method) ? " == " : null;
                if (comparison != null) {
                    Expression original = method.getArguments().get(0);
                    boolean argumentIsInstant = JodaTimeTypes.isInstant(original.getType());
                    boolean argumentIsDateTime = JodaTimeTypes.isDateTime(original.getType());
                    if ((argumentIsInstant || argumentIsDateTime) && isKnownNonNull(original)) {
                        String argument = argumentIsInstant ? "#{any(java.time.Instant)}" : "#{any(java.time.ZonedDateTime)}";
                        if (isInstant == argumentIsInstant) {
                            String name = isInstant && IS_EQUAL_INSTANT.matches(method) ? "equals" : m.getSimpleName();
                            return replace(m, receiver + "." + name + "(" + argument + ")", select, m.getArguments().get(0));
                        }
                        // compare evaluates both arguments before converting either operand to epoch milliseconds.
                        maybeAddImport("java.time.Instant");
                        maybeAddImport("java.util.Comparator");
                        String compare = "Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli))" +
                                ".compare(" + receiver + ", " + argument + ")";
                        Object parent = getCursor().getParentTreeCursor().getValue();
                        String code = "(" + compare + comparison + "0)";
                        if (parent instanceof J.Lambda || parent instanceof J.ForLoop.Control ||
                                parent instanceof Statement && !(parent instanceof Expression) && !(parent instanceof J.Return)) {
                            int sign = IS_AFTER_INSTANT.matches(method) ? 1 : IS_BEFORE_INSTANT.matches(method) ? -1 : 0;
                            code = "java.lang.Integer.valueOf(java.lang.Integer.signum(" + compare + ")).equals(" + sign + ")";
                        }
                        return JavaTemplate.builder(code)
                                .imports("java.time.Instant", "java.util.Comparator")
                                .build()
                                .apply(getCursor(), m.getCoordinates().replace(), select, m.getArguments().get(0));
                    }
                }
                if (IS_AFTER_NOW.matches(method)) {
                    return replace(m, receiver + ".isAfter(" + (isInstant ? "Instant" : "ZonedDateTime") + ".now())", select);
                }
                if (IS_BEFORE_NOW.matches(method)) {
                    return replace(m, receiver + ".isBefore(" + (isInstant ? "Instant" : "ZonedDateTime") + ".now())", select);
                }
                if (IS_EQUAL_NOW.matches(method)) {
                    maybeAddImport("java.time.Instant");
                    maybeAddImport("java.time.temporal.ChronoUnit");
                    return JavaTemplate.builder(instant + ".truncatedTo(ChronoUnit.MILLIS).equals(Instant.ofEpochMilli(System.currentTimeMillis()))")
                            .imports("java.time.Instant", "java.time.temporal.ChronoUnit")
                            .build()
                            .apply(getCursor(), m.getCoordinates().replace(), select);
                }
                if (TO_DATE.matches(method)) {
                    return replace(m, "Date.from(" + instant + ")", select);
                }
                if (TO_STRING_FORMATTER.matches(method)) {
                    // Joda-Time prints an `Instant` in UTC, unless the formatter has a zone
                    return replace(m, receiver + (isInstant ? ".atZone(ZoneOffset.UTC)" : "") + ".format(#{any(java.time.format.DateTimeFormatter)})",
                            select, m.getArguments().get(0));
                }
                if (TO_INSTANT.matches(method)) {
                    return replace(m, instant, select);
                }
                if (TO_DATE_TIME.matches(method) || TO_DATE_TIME_ISO.matches(method)) {
                    return replace(m, isInstant ? receiver + ".atZone(ZoneId.systemDefault())" : receiver, select);
                }
                if (TO_DATE_TIME_ZONE.matches(method)) {
                    return replace(m, receiver + (isInstant ? ".atZone" : ".withZoneSameInstant") + "(#{any(java.time.ZoneId)})",
                            select, m.getArguments().get(0));
                }
                if (GET_MILLIS.matches(method) || GET_MILLIS_READABLE.matches(method)) {
                    return replace(m, instant + ".toEpochMilli()", select);
                }
                return m;
            }

            @Override
            public J visitMemberReference(J.MemberReference memberRef, ExecutionContext ctx) {
                J.MemberReference m = (J.MemberReference) super.visitMemberReference(memberRef, ctx);
                Expression receiver = m.getContaining();
                J.Identifier name = receiver instanceof J.FieldAccess ? ((J.FieldAccess) receiver).getName() :
                        receiver instanceof J.Identifier ? (J.Identifier) receiver : null;
                JavaType.Parameterized function = TypeUtils.asParameterized(m.getType());
                if (name == null || name.getFieldType() != null || function == null ||
                        !TypeUtils.isOfClassType(receiver.getType(), "org.joda.time.DateTime") ||
                        function.getTypeParameters().isEmpty() ||
                        !TypeUtils.isOfClassType(function.getTypeParameters().get(0), "org.joda.time.DateTime")) {
                    return m;
                }

                if (GET_MILLIS.matches(m.getMethodType())) {
                    return migrateEpochMillisReference(m, function, memberRef);
                }
                if (!IS_AFTER_NOW.matches(m.getMethodType()) ||
                        !TypeUtils.isOfClassType(function, "java.util.function.Predicate") || function.getTypeParameters().size() != 1) {
                    return m;
                }
                String dateTime = VariableNameUtils.generateVariableName("dateTime", getCursor(),
                        VariableNameUtils.GenerationStrategy.INCREMENT_NUMBER);
                maybeAddImport("java.time.ZonedDateTime");
                return JavaTemplate.builder("(ZonedDateTime " + dateTime + ") -> " + dateTime + ".toInstant().toEpochMilli() > System.currentTimeMillis()")
                        .imports("java.time.ZonedDateTime")
                        .bindType("java.util.function.Predicate<java.time.ZonedDateTime>")
                        .build()
                        .apply(updateCursor(m), m.getCoordinates().replace());
            }

            private J migrateEpochMillisReference(J.MemberReference m, JavaType.Parameterized function, J.MemberReference memberRef) {
                String targetType;
                if (TypeUtils.isOfClassType(function, "java.util.function.ToLongFunction")) {
                    targetType = "java.util.function.ToLongFunction<java.time.ZonedDateTime>";
                } else if (TypeUtils.isOfClassType(function, "java.util.function.Function") &&
                        function.getTypeParameters().size() == 2 &&
                        TypeUtils.isOfClassType(function.getTypeParameters().get(1), "java.lang.Long")) {
                    targetType = "java.util.function.Function<java.time.ZonedDateTime, java.lang.Long>";
                } else {
                    return m;
                }

                String dateTime = VariableNameUtils.generateVariableName("dateTime", getCursor(),
                        VariableNameUtils.GenerationStrategy.INCREMENT_NUMBER);
                String parameter = isTargetTypeKnownWithoutLambda(memberRef) ? dateTime : "(ZonedDateTime " + dateTime + ")";
                maybeAddImport("java.time.ZonedDateTime");
                return JavaTemplate.builder(parameter + " -> " + dateTime + ".toInstant().toEpochMilli()")
                        .imports("java.time.ZonedDateTime")
                        .bindType(targetType)
                        .build()
                        .apply(updateCursor(m), m.getCoordinates().replace());
            }

            // Java only picks between overloads by a lambda's return type, or infers a method type variable from
            // a lambda's parameters, when the lambda declares its parameter types. Anywhere else the target type
            // is fixed by the context and the parameter type can be left out.
            private boolean isTargetTypeKnownWithoutLambda(J.MemberReference memberRef) {
                Cursor parentCursor = getCursor().getParentTreeCursor();
                Object parent = parentCursor.getValue();
                if (parent instanceof J.Return) {
                    return parentCursor.dropParentUntil(p -> p instanceof J.MethodDeclaration || p instanceof J.Lambda)
                            .getValue() instanceof J.MethodDeclaration;
                }
                if (parent instanceof J.VariableDeclarations.NamedVariable || parent instanceof J.Assignment) {
                    return true;
                }
                if (!(parent instanceof J.MethodInvocation)) {
                    return false;
                }
                J.MethodInvocation invocation = (J.MethodInvocation) parent;
                JavaType.Method invoked = invocation.getMethodType();
                int index = invocation.getArguments().indexOf(memberRef);
                if (invoked == null || index < 0) {
                    return false;
                }
                JavaType.Method declaration = null;
                Deque<JavaType.FullyQualified> types = new ArrayDeque<>(singletonList(invoked.getDeclaringType()));
                while (!types.isEmpty()) {
                    JavaType.FullyQualified type = types.pop();
                    for (JavaType.Method method : type.getMethods()) {
                        if (method.getName().equals(invoked.getName())) {
                            if (declaration != null) {
                                return false;
                            }
                            declaration = method;
                        }
                    }
                    if (type.getSupertype() != null) {
                        types.push(type.getSupertype());
                    }
                    types.addAll(type.getInterfaces());
                }
                if (declaration == null || index >= declaration.getParameterTypes().size()) {
                    return false;
                }
                JavaType.Parameterized parameter = TypeUtils.asParameterized(declaration.getParameterTypes().get(index));
                if (parameter == null || parameter.getTypeParameters().isEmpty()) {
                    return false;
                }
                JavaType input = parameter.getTypeParameters().get(0);
                if (input instanceof JavaType.GenericTypeVariable && "?".equals(((JavaType.GenericTypeVariable) input).getName()) &&
                        ((JavaType.GenericTypeVariable) input).getBounds().size() == 1) {
                    input = ((JavaType.GenericTypeVariable) input).getBounds().get(0);
                }
                return !(input instanceof JavaType.GenericTypeVariable &&
                        declaration.getDeclaredFormalTypeNames().contains(((JavaType.GenericTypeVariable) input).getName()));
            }

            private J replace(J.MethodInvocation m, String code, Object... parameters) {
                String[] imports = {"java.time.Instant", "java.time.ZonedDateTime", "java.time.ZoneId", "java.time.ZoneOffset", "java.util.Date"};
                for (String type : imports) {
                    maybeAddImport(type);
                }
                return JavaTemplate.builder(code).imports(imports).build()
                        .apply(getCursor(), m.getCoordinates().replace(), parameters);
            }
        });
    }
}
