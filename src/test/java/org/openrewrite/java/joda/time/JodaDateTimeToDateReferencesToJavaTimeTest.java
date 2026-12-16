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
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.java.JavaParser;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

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
                      return dates.stream().findFirst().map((ZonedDateTime dateTime) -> java.util.Date.from(dateTime.toInstant())).orElse(null);
                  }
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
    void doNotChangeBoundDateTimeReferencePassedAsAnArgument() {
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
              """
          )
        );
    }
}
