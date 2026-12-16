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

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.openrewrite.DocumentExample;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.java.JavaParser;
import org.openrewrite.test.RecipeQualityValidation;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import static org.openrewrite.java.Assertions.java;

@Execution(ExecutionMode.SAME_THREAD)
class JodaLocalDateToJavaTimeTest implements RewriteTest {
    @Override
    public void defaults(RecipeSpec spec) {
        spec
          .recipe(new NoJodaTime(null))
          .parser(JavaParser.fromJavaVersion().classpathFromResources(new InMemoryExecutionContext(), "joda-time-2", "threeten-extra-1"));
    }

    @DocumentExample
    @Test
    void migrateLocalDate() {
        // language=java
        rewriteRun(
          // ChangeType renames the types in a call's Joda-Time method but keeps the method, such as plusDays(int)
          spec -> spec.recipeQualityValidation(RecipeQualityValidation.builder().parserTypedTrees(false).build()),
          java(
            """
              import org.joda.time.DateTimeZone;
              import org.joda.time.LocalDate;
              import org.joda.time.LocalTime;

              class A {
                  public void foo() {
                      new LocalDate();
                      new LocalDate(DateTimeZone.UTC);
                      new LocalDate(2024, 10, 25);
                      new LocalDate(1234567890L);
                      new LocalDate(1234567890L, DateTimeZone.UTC);
                      LocalDate.now().getDayOfWeek();
                      LocalDate.now().getMonthOfYear();
                      LocalDate.now().withMonthOfYear(6);
                      LocalDate.now().plusDays(1);
                      LocalDate.now().toDateTimeAtStartOfDay();
                      LocalDate.now().toDateTimeAtStartOfDay(DateTimeZone.UTC);
                      LocalDate.now().toLocalDateTime(new LocalTime(10, 30));
                  }
              }
              """,
            """
              import java.time.*;

              class A {
                  public void foo() {
                      LocalDate.now();
                      LocalDate.now(ZoneOffset.UTC);
                      LocalDate.of(2024, 10, 25);
                      Instant.ofEpochMilli(1234567890L).atZone(ZoneId.systemDefault()).toLocalDate();
                      Instant.ofEpochMilli(1234567890L).atZone(ZoneOffset.UTC).toLocalDate();
                      LocalDate.now().getDayOfWeek().getValue();
                      LocalDate.now().getMonthValue();
                      LocalDate.now().withMonth(6);
                      LocalDate.now().plusDays(1);
                      LocalDate.now().atStartOfDay(ZoneId.systemDefault());
                      LocalDate.now().atStartOfDay(ZoneOffset.UTC);
                      LocalDate.now().atTime(LocalTime.of(10, 30));
                  }
              }
              """
          )
        );
    }

    @Test
    void withDayOfWeek() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.LocalDate;

              class A {
                  LocalDate withWeekday(LocalDate date, int day) {
                      return date.withDayOfWeek(day);
                  }
              }
              """,
            """
              import java.time.LocalDate;
              import java.time.temporal.ChronoField;

              class A {
                  LocalDate withWeekday(LocalDate date, int day) {
                      return date.with(ChronoField.DAY_OF_WEEK, day);
                  }
              }
              """
          )
        );
    }

    @Test
    void withNamedWeekday() {
        rewriteRun(
          //language=java
          java(
            """
              import static org.joda.time.DateTimeConstants.SUNDAY;

              import org.joda.time.DateTimeConstants;
              import org.joda.time.LocalDate;

              class A {
                  LocalDate start(LocalDate date) {
                      return date.withDayOfWeek(DateTimeConstants.MONDAY);
                  }

                  LocalDate end(LocalDate date) {
                      return date.withDayOfWeek(SUNDAY);
                  }
              }
              """,
            """
              import java.time.DayOfWeek;
              import java.time.LocalDate;

              class A {
                  LocalDate start(LocalDate date) {
                      return date.with(DayOfWeek.MONDAY);
                  }

                  LocalDate end(LocalDate date) {
                      return date.with(DayOfWeek.SUNDAY);
                  }
              }
              """
          )
        );
    }

    @Test
    void keepUnrelatedWithDayOfWeekMethod() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.LocalDate;

              class A {
                  int withDayOfWeek(int day) {
                      return LocalDate.now().getDayOfWeek() + day;
                  }

                  int call(int day) {
                      return this.withDayOfWeek(day);
                  }
              }
              """,
            """
              import java.time.LocalDate;

              class A {
                  int withDayOfWeek(int day) {
                      return LocalDate.now().getDayOfWeek().getValue() + day;
                  }

                  int call(int day) {
                      return this.withDayOfWeek(day);
                  }
              }
              """
          )
        );
    }

    @Test
    void localDateToDate() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.LocalDate;

              import java.util.Date;

              class A {
                  Date date(LocalDate d) {
                      return d.toDate();
                  }

                  LocalDate fromDate(Date d) {
                      return new LocalDate(d);
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.LocalDate;
              import java.time.ZoneId;
              import java.util.Date;

              class A {
                  Date date(LocalDate d) {
                      return Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant());
                  }

                  LocalDate fromDate(Date d) {
                      return Instant.ofEpochMilli(d.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
                  }
              }
              """
          )
        );
    }

    @Nested
    class NoChange implements RewriteTest {

        @Override
        public void defaults(RecipeSpec spec) {
            JodaLocalDateToJavaTimeTest.this.defaults(spec);
        }

        @Test
        void doNotChangeEvaluatedWeekdayQualifier() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.DateTimeConstants;
                  import org.joda.time.LocalDate;

                  class A {
                      static <T> T evaluated(T value) {
                          System.out.println("evaluated");
                          return value;
                      }

                      LocalDate next(LocalDate date) {
                          return date.withDayOfWeek(A.<DateTimeConstants>evaluated(null).MONDAY);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeNamedWeekdayUsedInSwitch() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.DateTimeConstants;
                  import org.joda.time.LocalDate;

                  class A {
                      LocalDate start(LocalDate date) {
                          return date.withDayOfWeek(DateTimeConstants.MONDAY);
                      }

                      boolean isMonday(int weekday) {
                          switch (weekday) {
                              case DateTimeConstants.MONDAY:
                                  return true;
                              default:
                                  return false;
                          }
                      }
                  }
                  """
              )
            );
        }
    }
}
