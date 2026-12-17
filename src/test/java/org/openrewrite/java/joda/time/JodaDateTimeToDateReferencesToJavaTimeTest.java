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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.openrewrite.DocumentExample;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.java.JavaParser;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openrewrite.java.Assertions.java;

@Execution(ExecutionMode.SAME_THREAD)
class JodaDateTimeToDateReferencesToJavaTimeTest implements RewriteTest {
    @Override
    public void defaults(RecipeSpec spec) {
        spec
          .recipe(new NoJodaTime(null))
          .parser(JavaParser.fromJavaVersion().classpathFromResources(new InMemoryExecutionContext(), "joda-time-2", "threeten-extra-1"));
    }

    @Test
    void migrateBoundReferenceWithCustomFunctionalInterface() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Date;
              import org.joda.time.DateTime;

              class A {
                  interface Factory {
                      Date make();
                  }

                  Factory save(DateTime date) {
                      return date::toDate;
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Date;
              import java.util.function.Function;
              import java.util.function.Supplier;

              class A {
                  interface Factory {
                      Date make();
                  }

                  Factory save(ZonedDateTime date) {
                      return ((Function<Instant, Supplier<Date>>) capturedInstant -> () -> Date.from(capturedInstant)).apply(date.toInstant())::get;
                  }
              }
              """
          )
        );
    }

    @DocumentExample
    @Test
    void migrateUnboundDateTimeToDateReference() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Date;
              import java.util.List;
              import org.joda.time.DateTime;

              class A {
                  Date first(List<DateTime> dates) {
                      return dates.stream().findFirst().map(DateTime::toDate).orElse(null);
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.util.Date;
              import java.util.List;

              class A {
                  Date first(List<ZonedDateTime> dates) {
                      return dates.stream().findFirst().map((ZonedDateTime dateTime) -> Date.from(dateTime.toInstant())).orElse(null);
                  }
              }
              """
          )
        );
    }

    @Test
    void retainQualifiedUtilDateWithSqlDateImport() {
        rewriteRun(
          //language=java
          java(
            """
              import java.sql.Date;
              import java.util.function.Function;
              import org.joda.time.Instant;

              class A {
                  Date sqlDate;
                  Function<Instant, java.util.Date> convert = Instant::toDate;
              }
              """,
            """
              import java.sql.Date;
              import java.time.Instant;
              import java.util.function.Function;

              class A {
                  Date sqlDate;
                  Function<Instant, java.util.Date> convert = java.util.Date::from;
              }
              """
          )
        );
    }

    @Test
    void migrateReturnedBoundDateTimeReference() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Date;
              import java.util.function.Supplier;
              import org.joda.time.DateTime;

              class A {
                  int calls;

                  Supplier<Date> supplier(DateTime capturedInstant) {
                      return lookup(capturedInstant)::toDate;
                  }

                  DateTime lookup(DateTime date) {
                      calls++;
                      return date;
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Date;
              import java.util.function.Supplier;

              class A {
                  int calls;

                  Supplier<Date> supplier(ZonedDateTime capturedInstant) {
                      Instant capturedInstant1 = lookup(capturedInstant).toInstant();
                      return () -> Date.from(capturedInstant1);
                  }

                  ZonedDateTime lookup(ZonedDateTime date) {
                      calls++;
                      return date;
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateBoundDateTimeReferencePassedAsOnlyArgument() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Date;
              import java.util.function.Supplier;
              import org.joda.time.DateTime;

              class A {
                  Supplier<Date> supplier(DateTime date) {
                      return keep(date::toDate);
                  }

                  Supplier<Date> keep(Supplier<Date> supplier) {
                      return supplier;
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Date;
              import java.util.function.Supplier;

              class A {
                  Supplier<Date> supplier(ZonedDateTime date) {
                      Instant capturedInstant = date.toInstant();
                      return keep((Supplier<Date>) () -> Date.from(capturedInstant));
                  }

                  Supplier<Date> keep(Supplier<Date> supplier) {
                      return supplier;
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateBoundDateTimeReferencesInAssignmentsAndArguments() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Date;
              import java.util.function.Supplier;
              import org.joda.time.DateTime;

              class A {
                  Supplier<Date> supplier(A target, DateTime date) {
                      Supplier<Date> assigned = date::toDate;
                      return target.keep(first(), date::toDate);
                  }

                  int first() {
                      return 1;
                  }

                  Supplier<Date> keep(int first, Supplier<Date> supplier) {
                      return supplier;
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Date;
              import java.util.function.Function;
              import java.util.function.Supplier;

              class A {
                  Supplier<Date> supplier(A target, ZonedDateTime date) {
                      Supplier<Date> assigned = ((Function<Instant, Supplier<Date>>) capturedInstant -> () -> Date.from(capturedInstant)).apply(date.toInstant());
                      return target.keep(first(), ((Function<Instant, Supplier<Date>>) capturedInstant -> () -> Date.from(capturedInstant)).apply(date.toInstant()));
                  }

                  int first() {
                      return 1;
                  }

                  Supplier<Date> keep(int first, Supplier<Date> supplier) {
                      return supplier;
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateBoundAndUnboundInstantReferences() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Date;
              import java.util.function.Function;
              import java.util.function.Supplier;
              import org.joda.time.Instant;

              class A {
                  Function<Instant, Date> convert = Instant::toDate;

                  Supplier<Date> supplier(Instant instant) {
                      return instant::toDate;
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.util.Date;
              import java.util.Objects;
              import java.util.function.Function;
              import java.util.function.Supplier;

              class A {
                  Function<Instant, Date> convert = Date::from;

                  Supplier<Date> supplier(Instant instant) {
                      return ((Function<Instant, Supplier<Date>>) capturedInstant -> () -> Date.from(capturedInstant)).apply(Objects.requireNonNull(instant));
                  }
              }
              """
          )
        );
    }

    @Test
    void preserveBoundArgumentBehaviorAtRuntime(@TempDir Path tempDir) {
        String assertions = """

                  public static void main(String[] args) {
                      A a = new A();
                      Supplier<Date> supplier = a.supplier(a.sample());
                      if (a.receiverCalls != 1 || a.keepCalls != 1 || a.order != 123) {
                          throw new AssertionError("The receiver and the enclosing call must run during supplier creation");
                      }
                      Date first = supplier.get();
                      first.setTime(0);
                      Date second = supplier.get();
                      if (first == second || second.getTime() != -1L || a.receiverCalls != 1) {
                          throw new AssertionError("Each invocation must return a fresh Date for the captured instant");
                      }
                      try {
                          a.supplier(null);
                          throw new AssertionError("A null receiver must fail during supplier creation");
                      } catch (NullPointerException expected) {
                          if (a.receiverCalls != 2 || a.keepCalls != 1 || a.order != 123123) {
                              throw new AssertionError("The enclosing call must not run after a null receiver");
                          }
                      }
                  }
              """.stripTrailing();
        rewriteRun(
          java(
            //language=java
            """
              import java.util.Date;
              import java.util.function.Supplier;
              import org.joda.time.DateTime;

              class A {
                  int receiverCalls;
                  int keepCalls;
                  int order;

                  A target() {
                      order = order * 10 + 1;
                      return this;
                  }

                  int first() {
                      order = order * 10 + 2;
                      return 0;
                  }

                  DateTime lookup(DateTime date) {
                      order = order * 10 + 3;
                      receiverCalls++;
                      return date;
                  }

                  DateTime sample() {
                      return new DateTime(-1L);
                  }

                  Supplier<Date> supplier(DateTime date) {
                      return target().keep(first(), lookup(date)::toDate);
                  }

                  Supplier<Date> keep(int first, Supplier<Date> supplier) {
                      keepCalls++;
                      return supplier;
                  }
              %s
              }
              """.formatted(assertions),
            //language=java
            """
              import java.time.Instant;
              import java.time.ZoneId;
              import java.time.ZonedDateTime;
              import java.util.Date;
              import java.util.function.Function;
              import java.util.function.Supplier;

              class A {
                  int receiverCalls;
                  int keepCalls;
                  int order;

                  A target() {
                      order = order * 10 + 1;
                      return this;
                  }

                  int first() {
                      order = order * 10 + 2;
                      return 0;
                  }

                  ZonedDateTime lookup(ZonedDateTime date) {
                      order = order * 10 + 3;
                      receiverCalls++;
                      return date;
                  }

                  ZonedDateTime sample() {
                      return ZonedDateTime.ofInstant(Instant.ofEpochMilli(-1L), ZoneId.systemDefault());
                  }

                  Supplier<Date> supplier(ZonedDateTime date) {
                      return target().keep(first(), ((Function<Instant, Supplier<Date>>) capturedInstant -> () -> Date.from(capturedInstant)).apply(lookup(date).toInstant()));
                  }

                  Supplier<Date> keep(int first, Supplier<Date> supplier) {
                      keepCalls++;
                      return supplier;
                  }
              %s
              }
              """.formatted(assertions),
            spec -> spec.afterRecipe(source -> {
                Path file = Files.writeString(tempDir.resolve("A.java"), source.printAll());
                Path output = tempDir.resolve("java.log");
                Process java = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), file.toString())
                  .redirectErrorStream(true)
                  .redirectOutput(output.toFile())
                  .start();
                try {
                    assertThat(java.waitFor(Duration.ofSeconds(30))).as("The rewritten program did not finish").isTrue();
                    assertThat(java.exitValue()).as(Files.readString(output)).isZero();
                } finally {
                    java.destroyForcibly();
                }
            })
          )
        );
    }
}
