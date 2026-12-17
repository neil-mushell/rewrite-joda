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
import org.openrewrite.java.JavaTemplate;
import org.openrewrite.java.JavaVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.ShortenFullyQualifiedTypeReferences;
import org.openrewrite.java.VariableNameUtils;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.Statement;
import org.openrewrite.java.tree.TypeUtils;

import java.util.List;

@Value
@EqualsAndHashCode(callSuper = false)
public class JodaDateTimeToDateReferencesToJavaTime extends Recipe {
    String displayName = "Migrate Joda-Time `toDate` method references to Java time";

    String description = "Migrates `DateTime::toDate` and `Instant::toDate` method references to `Date.from`. A bound reference still evaluates its receiver when the reference is created.";

    private static final MethodMatcher TO_DATE = new MethodMatcher("org.joda.time.base.AbstractInstant toDate()", true);

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return Preconditions.check(Preconditions.or(new UsesType<>("org.joda.time.DateTime", true),
                new UsesType<>("org.joda.time.Instant", true)), new JavaVisitor<ExecutionContext>() {
            @Override
            public J visitBlock(J.Block block, ExecutionContext ctx) {
                J.Block b = rewriteReturnedReference(block);
                updateCursor(b);
                return super.visitBlock(b, ctx);
            }

            private J.Block rewriteReturnedReference(J.Block b) {
                List<Statement> statements = b.getStatements();
                if (statements.isEmpty() || !(statements.get(statements.size() - 1) instanceof J.Return)) {
                    return b;
                }
                J.Return returned = (J.Return) statements.get(statements.size() - 1);
                Expression result = returned.getExpression();
                J.MethodInvocation call = result instanceof J.MethodInvocation ? (J.MethodInvocation) result : null;
                if (call != null && call.getSelect() == null && call.getTypeParameters() == null && call.getArguments().size() == 1) {
                    result = call.getArguments().get(0);
                }
                if (!(result instanceof J.MemberReference)) {
                    return b;
                }
                J.MemberReference reference = (J.MemberReference) result;
                JavaType.Parameterized supplier = TypeUtils.asParameterized(reference.getType());
                Expression receiver = reference.getContaining();
                if (!TO_DATE.matches(reference.getMethodType()) ||
                        !TypeUtils.isOfClassType(receiver.getType(), "org.joda.time.DateTime") ||
                        !isDateSupplier(supplier)) {
                    return b;
                }

                String instant = VariableNameUtils.generateVariableName("capturedInstant", updateCursor(b),
                        VariableNameUtils.GenerationStrategy.INCREMENT_NUMBER);
                String supplierExpression = "() -> java.util.Date.from(" + instant + ")";
                if (call != null) {
                    supplierExpression = call.getSimpleName() + "((java.util.function.Supplier<java.util.Date>) " + supplierExpression + ")";
                }
                J.Block rewritten = JavaTemplate.builder("java.time.Instant " + instant + " = #{any(java.time.ZonedDateTime)}.toInstant();\n" +
                                "return " + supplierExpression + ";")
                        .contextSensitive()
                        .build()
                        .apply(updateCursor(b), returned.getCoordinates().replace(), receiver);
                List<Statement> rewrittenStatements = rewritten.getStatements();
                doAfterVisit(ShortenFullyQualifiedTypeReferences.modifyOnly(rewrittenStatements.get(statements.size() - 1)));
                doAfterVisit(ShortenFullyQualifiedTypeReferences.modifyOnly(rewrittenStatements.get(statements.size())));
                return rewritten;
            }

            @Override
            public J visitMemberReference(J.MemberReference memberRef, ExecutionContext ctx) {
                J.MemberReference m = (J.MemberReference) super.visitMemberReference(memberRef, ctx);
                Expression receiver = m.getContaining();
                boolean instant = JodaTimeTypes.isInstant(receiver.getType());
                boolean dateTime = TypeUtils.isOfClassType(receiver.getType(), "org.joda.time.DateTime") ||
                        TypeUtils.isOfClassType(receiver.getType(), "java.time.ZonedDateTime");
                if (!TO_DATE.matches(m.getMethodType()) || (!instant && !dateTime)) {
                    return m;
                }
                J.Identifier name = receiver instanceof J.FieldAccess ? ((J.FieldAccess) receiver).getName() :
                        receiver instanceof J.Identifier ? (J.Identifier) receiver : null;
                JavaType.Parameterized function = TypeUtils.asParameterized(m.getType());
                if (name == null || name.getFieldType() != null) {
                    String captured = VariableNameUtils.generateVariableName("capturedInstant", getCursor(),
                            VariableNameUtils.GenerationStrategy.INCREMENT_NUMBER);
                    String capture = instant ? "java.util.Objects.requireNonNull(#{any(java.time.Instant)})" :
                            "#{any(java.time.ZonedDateTime)}.toInstant()";
                    // Keep capture inside the argument expression so surrounding evaluations still run in order.
                    String factory = "((java.util.function.Function<java.time.Instant, java.util.function.Supplier<java.util.Date>>) " +
                            captured + " -> () -> java.util.Date.from(" + captured + ")).apply(" + capture + ")";
                    boolean supplier = isDateSupplier(function);
                    J rewritten = JavaTemplate.builder(supplier ? factory : factory + "::get")
                            .bindType("java.util.function.Supplier<java.util.Date>")
                            .build()
                            .apply(updateCursor(m), m.getCoordinates().replace(), receiver);
                    if (!supplier) {
                        rewritten = ((J.MemberReference) rewritten).withType(m.getType());
                    }
                    doAfterVisit(ShortenFullyQualifiedTypeReferences.modifyOnly(rewritten));
                    return rewritten;
                }
                String jodaReceiver = instant ? "org.joda.time.Instant" : "org.joda.time.DateTime";
                if (function == null || !TypeUtils.isOfClassType(function, "java.util.function.Function") || function.getTypeParameters().size() != 2 ||
                        !TypeUtils.isOfClassType(function.getTypeParameters().get(0), jodaReceiver) ||
                        !TypeUtils.isOfClassType(function.getTypeParameters().get(1), "java.util.Date")) {
                    return m;
                }

                if (instant) {
                    J rewritten = JavaTemplate.builder("java.util.Date::from")
                            .bindType("java.util.function.Function<java.time.Instant, java.util.Date>")
                            .build()
                            .apply(updateCursor(m), m.getCoordinates().replace());
                    doAfterVisit(ShortenFullyQualifiedTypeReferences.modifyOnly(rewritten));
                    return rewritten;
                }
                String date = VariableNameUtils.generateVariableName("dateTime", getCursor(),
                        VariableNameUtils.GenerationStrategy.INCREMENT_NUMBER);
                maybeAddImport("java.time.ZonedDateTime");
                J rewritten = JavaTemplate.builder("(ZonedDateTime " + date + ") -> java.util.Date.from(" + date + ".toInstant())")
                        .imports("java.time.ZonedDateTime")
                        .bindType("java.util.function.Function<java.time.ZonedDateTime, java.util.Date>")
                        .build()
                        .apply(updateCursor(m), m.getCoordinates().replace());
                doAfterVisit(ShortenFullyQualifiedTypeReferences.modifyOnly(rewritten));
                return rewritten;
            }
        });
    }

    private static boolean isDateSupplier(JavaType.@Nullable Parameterized supplier) {
        return supplier != null && TypeUtils.isOfClassType(supplier, "java.util.function.Supplier") &&
               supplier.getTypeParameters().size() == 1 &&
               TypeUtils.isOfClassType(supplier.getTypeParameters().get(0), "java.util.Date");
    }
}
