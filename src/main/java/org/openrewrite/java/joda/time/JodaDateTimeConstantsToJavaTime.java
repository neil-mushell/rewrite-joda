/*
 * Copyright 2026 the original author or authors.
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
import org.openrewrite.java.JavaTemplate;
import org.openrewrite.java.JavaVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.TypeUtils;

import java.time.DayOfWeek;

@Value
@EqualsAndHashCode(callSuper = false)
public class JodaDateTimeConstantsToJavaTime extends Recipe {
    String displayName = "Migrate Joda-Time weekday constants to `DayOfWeek`";

    String description = "Replaces `DateTimeConstants` weekdays with `java.time.DayOfWeek` where they set or compare a day of the week, " +
                         "as in `date.with(ChronoField.DAY_OF_WEEK, DateTimeConstants.MONDAY)` and `date.getDayOfWeek().getValue() == DateTimeConstants.SATURDAY`.";

    private static final String DATE_TIME_CONSTANTS = "org.joda.time.DateTimeConstants";
    private static final String CHRONO_FIELD = "java.time.temporal.ChronoField";
    private static final MethodMatcher WITH_FIELD = new MethodMatcher("java.time.temporal.Temporal with(java.time.temporal.TemporalField, long)", true);
    private static final MethodMatcher DAY_OF_WEEK_VALUE = new MethodMatcher("java.time.DayOfWeek getValue()");
    private static final MethodMatcher GET_DAY_OF_WEEK = new MethodMatcher("java.time.* getDayOfWeek()");

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return Preconditions.check(new UsesType<>(DATE_TIME_CONSTANTS, true), new JavaVisitor<ExecutionContext>() {
            @Override
            public J visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
                J.MethodInvocation m = (J.MethodInvocation) super.visitMethodInvocation(method, ctx);
                if (!WITH_FIELD.matches(m) || m.getSelect() == null || m.getMethodType() == null || !isDayOfWeekField(m.getArguments().get(0))) {
                    return m;
                }
                String weekday = weekday(m.getArguments().get(1));
                if (weekday == null) {
                    return m;
                }
                maybeRemoveImport(CHRONO_FIELD);
                return replace(m, "#{any(" + m.getMethodType().getDeclaringType().getFullyQualifiedName() + ")}.with(DayOfWeek." + weekday + ")", weekday, m.getSelect());
            }

            @Override
            public J visitBinary(J.Binary binary, ExecutionContext ctx) {
                J.Binary b = (J.Binary) super.visitBinary(binary, ctx);
                if (b.getOperator() != J.Binary.Type.Equal && b.getOperator() != J.Binary.Type.NotEqual) {
                    return b;
                }
                boolean valueOnLeft = DAY_OF_WEEK_VALUE.matches(b.getLeft());
                Expression value = valueOnLeft ? b.getLeft() : b.getRight();
                String weekday = weekday(valueOnLeft ? b.getRight() : b.getLeft());
                if (!DAY_OF_WEEK_VALUE.matches(value) || weekday == null) {
                    return b;
                }
                Expression dayOfWeek = ((J.MethodInvocation) value).getSelect();
                if (dayOfWeek == null || !GET_DAY_OF_WEEK.matches(dayOfWeek)) {
                    return b;
                }
                String operator = b.getOperator() == J.Binary.Type.Equal ? " == " : " != ";
                return replace(b, "#{any(java.time.DayOfWeek)}" + operator + "DayOfWeek." + weekday, weekday, dayOfWeek);
            }

            private J replace(Expression expression, String code, String weekday, Object... parameters) {
                maybeRemoveImport(DATE_TIME_CONSTANTS);
                maybeRemoveImport(DATE_TIME_CONSTANTS + "." + weekday);
                maybeAddImport("java.time.DayOfWeek");
                return JavaTemplate.builder(code).imports("java.time.DayOfWeek").build()
                        .apply(getCursor(), expression.getCoordinates().replace(), parameters);
            }
        });
    }

    private static boolean isDayOfWeekField(Expression expression) {
        JavaType.Variable field = staticField(expression, CHRONO_FIELD);
        return field != null && "DAY_OF_WEEK".equals(field.getName());
    }

    private static @Nullable String weekday(Expression expression) {
        JavaType.Variable field = staticField(expression, DATE_TIME_CONSTANTS);
        if (field != null) {
            for (DayOfWeek weekday : DayOfWeek.values()) {
                if (weekday.name().equals(field.getName())) {
                    return weekday.name();
                }
            }
        }
        return null;
    }

    /// A static field reference whose qualifier, if present, names a type.
    private static JavaType.@Nullable Variable staticField(Expression expression, String owner) {
        J.Identifier name = null;
        if (expression instanceof J.Identifier) {
            name = (J.Identifier) expression;
        } else if (expression instanceof J.FieldAccess) {
            J.FieldAccess access = (J.FieldAccess) expression;
            Expression qualifier = access.getTarget();
            J.Identifier typeName = qualifier instanceof J.Identifier ? (J.Identifier) qualifier :
                    qualifier instanceof J.FieldAccess ? ((J.FieldAccess) qualifier).getName() : null;
            if (typeName != null && typeName.getFieldType() == null && TypeUtils.isOfClassType(qualifier.getType(), owner)) {
                name = access.getName();
            }
        }
        JavaType.Variable field = name == null ? null : name.getFieldType();
        return field != null && TypeUtils.isOfClassType(field.getOwner(), owner) ? field : null;
    }
}
