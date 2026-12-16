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

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.openrewrite.DocumentExample;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.java.JavaParser;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import static org.openrewrite.java.Assertions.java;

@Execution(ExecutionMode.SAME_THREAD)
class JodaDateTimeConstantsToJavaTimeTest implements RewriteTest {
    @Override
    public void defaults(RecipeSpec spec) {
        spec
          .recipe(new NoJodaTime(null))
          .parser(JavaParser.fromJavaVersion().classpathFromResources(new InMemoryExecutionContext(), "joda-time-2", "threeten-extra-1"));
    }

    @DocumentExample
    @Test
    void compareDayOfWeekWithNamedWeekday() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;
              import org.joda.time.DateTimeConstants;
              import org.joda.time.LocalDate;

              class A {
                  boolean isSaturday(LocalDate date) {
                      return date.getDayOfWeek() == DateTimeConstants.SATURDAY;
                  }

                  boolean isNotSunday(DateTime dateTime) {
                      return DateTimeConstants.SUNDAY != dateTime.getDayOfWeek();
                  }
              }
              """,
            """
              import java.time.DayOfWeek;
              import java.time.LocalDate;
              import java.time.ZonedDateTime;

              class A {
                  boolean isSaturday(LocalDate date) {
                      return date.getDayOfWeek() == DayOfWeek.SATURDAY;
                  }

                  boolean isNotSunday(ZonedDateTime dateTime) {
                      return dateTime.getDayOfWeek() != DayOfWeek.SUNDAY;
                  }
              }
              """
          )
        );
    }

    @Test
    void dateTimeWithNamedWeekday() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;
              import org.joda.time.DateTimeConstants;

              class A {
                  DateTime start(DateTime dateTime) {
                      return dateTime.withDayOfWeek(DateTimeConstants.MONDAY);
                  }
              }
              """,
            """
              import java.time.DayOfWeek;
              import java.time.ZonedDateTime;

              class A {
                  ZonedDateTime start(ZonedDateTime dateTime) {
                      return dateTime.with(DayOfWeek.MONDAY);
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
            JodaDateTimeConstantsToJavaTimeTest.this.defaults(spec);
        }

        @Test
        void doNotChangeEvaluatedChronoFieldQualifier() {
            rewriteRun(
              //language=java
              java(
                """
                  import java.time.LocalDate;
                  import java.time.temporal.ChronoField;
                  import org.joda.time.DateTimeConstants;

                  class A {
                      ChronoField field() {
                          throw new IllegalStateException();
                      }

                      LocalDate start(LocalDate date) {
                          return date.with(field().DAY_OF_WEEK, DateTimeConstants.MONDAY);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeComparisonWithNullableDayOfWeek() {
            rewriteRun(
              //language=java
              java(
                """
                  import java.time.DayOfWeek;
                  import org.joda.time.DateTimeConstants;

                  class A {
                      boolean isMonday(DayOfWeek day) {
                          return day.getValue() == DateTimeConstants.MONDAY;
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeOrderedWeekdayComparison() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.DateTimeConstants;
                  import org.joda.time.LocalDate;

                  class A {
                      boolean isWeekend(LocalDate date) {
                          return date.getDayOfWeek() >= DateTimeConstants.SATURDAY;
                      }
                  }
                  """
              )
            );
        }
    }
}
