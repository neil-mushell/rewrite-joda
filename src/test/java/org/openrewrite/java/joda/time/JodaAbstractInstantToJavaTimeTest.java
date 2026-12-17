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
import org.openrewrite.java.joda.time.table.JodaTimeMigrationBlockers;
import org.openrewrite.test.RecipeQualityValidation;
import org.openrewrite.test.RecipeQualityValidation.ParserTypes;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openrewrite.java.Assertions.java;

@Execution(ExecutionMode.SAME_THREAD)
class JodaAbstractInstantToJavaTimeTest implements RewriteTest {
    @Override
    public void defaults(RecipeSpec spec) {
        spec
          .recipe(new NoJodaTime(null))
          .parser(JavaParser.fromJavaVersion().classpathFromResources(new InMemoryExecutionContext(), "joda-time-2", "threeten-extra-1"));
    }

    @DocumentExample
    @Test
    void migrateAbstractInstant() {
        // language=java
        rewriteRun(
          // ChangeType renames the types in a call's Joda-Time method but keeps the method, such as plusDays(int)
          spec -> spec.recipeQualityValidation(RecipeQualityValidation.builder().parserTypedTrees(false).build()),
          java(
            """
              import org.joda.time.DateTime;
              import org.joda.time.Duration;
              import org.joda.time.Instant;
              import org.joda.time.format.DateTimeFormat;

              class A {
                  public void foo() {
                      new DateTime().equals(DateTime.now());
                      new DateTime().getZone();
                      new DateTime().isAfter(1234567890L);
                      new Instant().isAfter(1234567890L);
                      new DateTime().isAfter(DateTime.now().minusDays(1));
                      new Instant().isAfter(Instant.now().minus(Duration.standardDays(1)));
                      new DateTime().isBefore(1234567890L);
                      new Instant().isBefore(1234567890L);
                      new DateTime().isBefore(DateTime.now().plusDays(1));
                      new Instant().isBefore(Instant.now().plus(Duration.standardDays(1)));
                      new DateTime().isBeforeNow();
                      new Instant().isAfterNow();
                      new DateTime().isEqual(1234567890L);
                      new DateTime().isEqual(DateTime.now().plusDays(1));
                      new DateTime().toDate();
                      new DateTime().toInstant();
                      new DateTime().toString();
                      new DateTime().toString(DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss"));
                  }
              }
              """,
            """
              import java.time.Clock;
              import java.time.Duration;
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatter;
              import java.time.temporal.ChronoUnit;
              import java.util.Comparator;
              import java.util.Date;
              
              class A {
                  public void foo() {
                      ZonedDateTime.now().equals(ZonedDateTime.now());
                      ZonedDateTime.now().getZone();
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(ZonedDateTime.now(), Instant.ofEpochMilli(1234567890L));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(Instant.now(), Instant.ofEpochMilli(1234567890L));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(ZonedDateTime.now(), ZonedDateTime.now().minusDays(1));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(Instant.now(), Instant.now().minus(Duration.ofDays(1)));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(ZonedDateTime.now(), Instant.ofEpochMilli(1234567890L));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(Instant.now(), Instant.ofEpochMilli(1234567890L));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(ZonedDateTime.now(), ZonedDateTime.now().plusDays(1));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(Instant.now(), Instant.now().plus(Duration.ofDays(1)));
                      ZonedDateTime.now().toInstant().truncatedTo(ChronoUnit.MILLIS).isBefore(Instant.ofEpochMilli(Clock.systemUTC().millis()));
                      Instant.now().truncatedTo(ChronoUnit.MILLIS).isAfter(Instant.ofEpochMilli(Clock.systemUTC().millis()));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(ZonedDateTime.now(), Instant.ofEpochMilli(1234567890L));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(ZonedDateTime.now(), ZonedDateTime.now().plusDays(1));
                      Date.from(ZonedDateTime.now().toInstant());
                      ZonedDateTime.now().toInstant();
                      ZonedDateTime.now().toString();
                      ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
                  }
              }
              """
          )
        );
    }

    @Test
    void compareDateTimesAndInstantsByEpochMillis() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;
              import org.joda.time.Instant;

              class A {
                  boolean compare(DateTime date, Instant instant) {
                      return !date.isAfter(date.toInstant()) && instant.isBefore(DateTime.now())
                          && date.isEqual(new Instant(0));
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Comparator;

              class A {
                  boolean compare(ZonedDateTime date, Instant instant) {
                      return !(Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(date, date.toInstant()) > 0) && (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(instant, ZonedDateTime.now()) < 0)
                          && (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(date, Instant.ofEpochMilli(0)) == 0);
                  }
              }
              """
          )
        );
    }

    @Test
    void evaluateArgumentBeforeDereferencingNullReceiver() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;
              import org.joda.time.Instant;

              class A {
                  int calls;

                  boolean compare() {
                      DateTime date = null;
                      return date.isAfter(load().toInstant());
                  }

                  Instant load() {
                      calls++;
                      return new Instant(0);
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Comparator;

              class A {
                  int calls;

                  boolean compare() {
                      ZonedDateTime date = null;
                      return (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(date, load()) > 0);
                  }

                  Instant load() {
                      calls++;
                      return Instant.ofEpochMilli(0);
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateSameTypeComparisonsAtMillisecondPrecision() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Objects;
              import org.joda.time.Instant;

              class A {
                  boolean compare(Instant left, Instant right) {
                      return left.isBefore(Objects.requireNonNull(right))
                          || left.isAfter(Objects.requireNonNull(right))
                          || left.isEqual(new Instant(0));
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.util.Comparator;
              import java.util.Objects;

              class A {
                  boolean compare(Instant left, Instant right) {
                      return (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(left, Objects.requireNonNull(right)) < 0)
                          || (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(left, Objects.requireNonNull(right)) > 0)
                          || (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(left, Instant.ofEpochMilli(0)) == 0);
                  }
              }
              """
          )
        );
    }

    @Test
    void compareWithCurrentMillisecond() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;

              class A {
                  boolean isNotNow(DateTime date) {
                      return !date.isEqualNow();
                  }
              }
              """,
            """
              import java.time.Clock;
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.time.temporal.ChronoUnit;

              class A {
                  boolean isNotNow(ZonedDateTime date) {
                      return !date.toInstant().truncatedTo(ChronoUnit.MILLIS).equals(Instant.ofEpochMilli(Clock.systemUTC().millis()));
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateComparisonsWhoseResultsAreDiscarded() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.function.Consumer;
              import org.joda.time.DateTime;

              class A {
                  void comparisons(DateTime date) {
                      date.isEqualNow();
                      date.isAfter(date.toInstant());
                  }

                  Consumer<DateTime> equality() {
                      return date -> date.isEqualNow();
                  }

                  Consumer<DateTime> ordering() {
                      return date -> date.isBefore(date.toInstant());
                  }
              }
              """,
            """
              import java.time.Clock;
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.time.temporal.ChronoUnit;
              import java.util.Comparator;
              import java.util.function.Consumer;

              class A {
                  void comparisons(ZonedDateTime date) {
                      date.toInstant().truncatedTo(ChronoUnit.MILLIS).equals(Instant.ofEpochMilli(Clock.systemUTC().millis()));
                      Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(date, date.toInstant());
                  }

                  Consumer<ZonedDateTime> equality() {
                      return date -> date.toInstant().truncatedTo(ChronoUnit.MILLIS).equals(Instant.ofEpochMilli(Clock.systemUTC().millis()));
                  }

                  Consumer<ZonedDateTime> ordering() {
                      return date -> Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(date, date.toInstant());
                  }
              }
              """
          )
        );
    }

    @Test
    void keepComparisonOperatorWhereResultIsUsed() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.function.Predicate;
              import org.joda.time.DateTime;

              class A {
                  Predicate<DateTime> future = date -> date.isAfter(DateTime.now());

                  void loop(DateTime start) {
                      for (DateTime date = start; date.isBefore(DateTime.now()); ) {
                      }
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Comparator;
              import java.util.function.Predicate;

              class A {
                  Predicate<ZonedDateTime> future = date -> (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(date, ZonedDateTime.now()) > 0);

                  void loop(ZonedDateTime start) {
                      for (ZonedDateTime date = start; (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(date, ZonedDateTime.now()) < 0); ) {
                      }
                  }
              }
              """
          )
        );
    }

    @Test
    void preserveMillisecondComparisonsInLambdasWithInheritedFunctionalMethods() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.function.Consumer;
              import java.util.function.Predicate;
              import java.util.function.ToIntFunction;
              import org.joda.time.DateTime;

              class A {
                  interface Order extends ToIntFunction<DateTime> {}
                  interface Before extends Predicate<DateTime> {}
                  interface Check extends Consumer<DateTime> {}

                  Order order(DateTime left) {
                      return right -> left.compareTo(right);
                  }

                  Before before() {
                      return left -> left.isBefore(DateTime.now());
                  }

                  Check check() {
                      return left -> left.isBefore(DateTime.now());
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Comparator;
              import java.util.function.Consumer;
              import java.util.function.Predicate;
              import java.util.function.ToIntFunction;

              class A {
                  interface Order extends ToIntFunction<ZonedDateTime> {}
                  interface Before extends Predicate<ZonedDateTime> {}
                  interface Check extends Consumer<ZonedDateTime> {}

                  Order order(ZonedDateTime left) {
                      return right -> Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(left, right);
                  }

                  Before before() {
                      return left -> (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(left, ZonedDateTime.now()) < 0);
                  }

                  Check check() {
                      return left -> Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(left, ZonedDateTime.now());
                  }
              }
              """
          )
        );
    }

    @Test
    void keepBooleanInvocationWhenFunctionalMethodIsUnclear() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.function.Predicate;
              import org.joda.time.DateTime;

              class A {
                  interface Before extends Predicate<DateTime> {
                      boolean equals(Object other);
                  }

                  Before before() {
                      return date -> date.isBefore(DateTime.now());
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Comparator;
              import java.util.Objects;
              import java.util.function.Predicate;

              class A {
                  interface Before extends Predicate<ZonedDateTime> {
                      boolean equals(Object other);
                  }

                  Before before() {
                      return date -> Objects.equals(Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(date, ZonedDateTime.now()) < 0, true);
                  }
              }
              """
          )
        );
    }

    @Test
    void keepComparisonTypesQualifiedWhenShadowed() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;

              class A {
                  static class Clock {}
                  static class Comparator {}
                  static class Objects {}

                  void compare(DateTime date) {
                      date.isEqual(DateTime.now());
                      date.isAfterNow();
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.time.temporal.ChronoUnit;

              class A {
                  static class Clock {}
                  static class Comparator {}
                  static class Objects {}

                  void compare(ZonedDateTime date) {
                      java.util.Comparator.comparing(Instant::from, java.util.Comparator.comparingLong(Instant::toEpochMilli)).compare(date, ZonedDateTime.now());
                      date.toInstant().truncatedTo(ChronoUnit.MILLIS).isAfter(Instant.ofEpochMilli(java.time.Clock.systemUTC().millis()));
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateUnboundDateTimeReferenceInPredicate() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.List;
              import org.joda.time.DateTime;

              class A {
                  boolean anyInFuture(List<DateTime> dates) {
                      return dates.stream().anyMatch(DateTime::isAfterNow);
                  }
              }
              """,
            """
              import java.time.Clock;
              import java.time.ZonedDateTime;
              import java.util.List;

              class A {
                  boolean anyInFuture(List<ZonedDateTime> dates) {
                      return dates.stream().anyMatch((ZonedDateTime dateTime) -> dateTime.toInstant().toEpochMilli() > Clock.systemUTC().millis());
                  }
              }
              """
          )
        );
    }

    @Test
    void compareToUsesMillisecondOrdering() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Comparator;
              import java.util.function.ToIntFunction;
              import org.joda.time.DateTime;
              import org.joda.time.Instant;

              class A {
                  int compareDates(DateTime left, DateTime right) {
                      return left.compareTo(right);
                  }

                  int compareMixed(Instant left, DateTime right) {
                      return left.compareTo(right);
                  }

                  Comparator<DateTime> compareDates() {
                      return DateTime::compareTo;
                  }

                  ToIntFunction<Instant> compareInstant(Instant left) {
                      return left::compareTo;
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.time.temporal.TemporalAccessor;
              import java.util.Comparator;
              import java.util.Objects;
              import java.util.function.Function;
              import java.util.function.ToIntFunction;

              class A {
                  int compareDates(ZonedDateTime left, ZonedDateTime right) {
                      return Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(left, right);
                  }

                  int compareMixed(Instant left, ZonedDateTime right) {
                      return Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(left, right);
                  }

                  Comparator<ZonedDateTime> compareDates() {
                      return Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli))::compare;
                  }

                  ToIntFunction<Instant> compareInstant(Instant left) {
                      return ((Function<Instant, ToIntFunction<TemporalAccessor>>) dateTime -> other -> Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(dateTime, other)).apply(Objects.requireNonNull(left))::applyAsInt;
                  }
              }
              """
          )
        );
    }

    @Test
    void migratePrimitiveComparisonReferences() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.function.BiPredicate;
              import java.util.function.LongPredicate;
              import org.joda.time.DateTime;
              import org.joda.time.Instant;

              class A {
                  LongPredicate before(Instant instant) {
                      return instant::isBefore;
                  }

                  BiPredicate<DateTime, Long> equal() {
                      return DateTime::isEqual;
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Objects;
              import java.util.function.BiPredicate;
              import java.util.function.Function;
              import java.util.function.LongPredicate;

              class A {
                  LongPredicate before(Instant instant) {
                      return ((Function<Instant, LongPredicate>) dateTime -> millis -> dateTime.toEpochMilli() < millis).apply(Objects.requireNonNull(instant))::test;
                  }

                  BiPredicate<ZonedDateTime, Long> equal() {
                      return ((BiPredicate<ZonedDateTime, Long>) (dateTime, millis) -> dateTime.toInstant().toEpochMilli() == millis)::test;
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateBoundAndUnboundClockReferences() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.function.BooleanSupplier;
              import java.util.function.Predicate;
              import org.joda.time.DateTime;
              import org.joda.time.Instant;

              class A {
                  Predicate<DateTime> before() {
                      return DateTime::isBeforeNow;
                  }

                  Predicate<Instant> after() {
                      return Instant::isAfterNow;
                  }

                  BooleanSupplier same(DateTime date) {
                      return date::isEqualNow;
                  }
              }
              """,
            """
              import java.time.Clock;
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Objects;
              import java.util.function.BooleanSupplier;
              import java.util.function.Function;
              import java.util.function.Predicate;

              class A {
                  Predicate<ZonedDateTime> before() {
                      return (ZonedDateTime dateTime) -> dateTime.toInstant().toEpochMilli() < Clock.systemUTC().millis();
                  }

                  Predicate<Instant> after() {
                      return (Instant dateTime) -> dateTime.toEpochMilli() > Clock.systemUTC().millis();
                  }

                  BooleanSupplier same(ZonedDateTime date) {
                      return ((Function<ZonedDateTime, BooleanSupplier>) dateTime -> () -> dateTime.toInstant().toEpochMilli() == Clock.systemUTC().millis()).apply(Objects.requireNonNull(date))::getAsBoolean;
                  }
              }
              """
          )
        );
    }

    @Test
    void compareWithMillisWithoutInventingAZone() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;

              class A {
                  boolean after(DateTime d, long millis) {
                      return d.isAfter(millis);
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZonedDateTime;
              import java.util.Comparator;

              class A {
                  boolean after(ZonedDateTime d, long millis) {
                      return (Comparator.comparing(Instant::from, Comparator.comparingLong(Instant::toEpochMilli)).compare(d, Instant.ofEpochMilli(millis)) > 0);
                  }
              }
              """
          )
        );
    }

    @Test
    void getMillisThroughReadableTypes() {
        // language=java
        rewriteRun(
          java(
            """
              import org.joda.time.ReadableDateTime;
              import org.joda.time.ReadableInstant;

              class A {
                  long dateTime(ReadableDateTime dateTime) {
                      return dateTime.getMillis();
                  }

                  long instant(ReadableInstant instant) {
                      return instant.getMillis();
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;

              class A {
                  long dateTime(ZonedDateTime dateTime) {
                      return dateTime.toInstant().toEpochMilli();
                  }

                  long instant(ZonedDateTime instant) {
                      return instant.toInstant().toEpochMilli();
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateUnboundDateTimeGetMillisReference() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Optional;
              import java.util.function.ToLongFunction;
              import org.joda.time.DateTime;

              class A {
                  ToLongFunction<DateTime> epoch = DateTime::getMillis;

                  ToLongFunction<DateTime> epoch() {
                      return DateTime::getMillis;
                  }

                  Optional<Long> from(Optional<DateTime> dateTime) {
                      return dateTime.map(DateTime::getMillis);
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.util.Optional;
              import java.util.function.ToLongFunction;

              class A {
                  ToLongFunction<ZonedDateTime> epoch = dateTime -> dateTime.toInstant().toEpochMilli();

                  ToLongFunction<ZonedDateTime> epoch() {
                      return dateTime -> dateTime.toInstant().toEpochMilli();
                  }

                  Optional<Long> from(Optional<ZonedDateTime> dateTime) {
                      return dateTime.map(dateTime1 -> dateTime1.toInstant().toEpochMilli());
                  }
              }
              """
          )
        );
    }

    @Test
    void unboundGetMillisKeepsPrimitiveOverload() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.function.Function;
              import java.util.function.ToLongFunction;
              import org.joda.time.DateTime;

              class A {
                  private static int classify(ToLongFunction<DateTime> callback) {
                      return 1;
                  }

                  private static int classify(Function<DateTime, Long> callback) {
                      return 2;
                  }

                  int select() {
                      return classify(DateTime::getMillis);
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.util.function.Function;
              import java.util.function.ToLongFunction;

              class A {
                  private static int classify(ToLongFunction<ZonedDateTime> callback) {
                      return 1;
                  }

                  private static int classify(Function<ZonedDateTime, Long> callback) {
                      return 2;
                  }

                  int select() {
                      return classify((ZonedDateTime dateTime) -> dateTime.toInstant().toEpochMilli());
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateUnboundGetMillisReferenceInStream() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.List;
              import org.joda.time.DateTime;

              class A {
                  long[] epochs(List<DateTime> dateTimes) {
                      return dateTimes.stream().mapToLong(DateTime::getMillis).toArray();
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.util.List;

              class A {
                  long[] epochs(List<ZonedDateTime> dateTimes) {
                      return dateTimes.stream().mapToLong(dateTime -> dateTime.toInstant().toEpochMilli()).toArray();
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateUnboundGetMillisReferenceInComparator() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Comparator;
              import org.joda.time.DateTime;

              class A {
                  Comparator<DateTime> byEpoch = Comparator.comparing(DateTime::getMillis);
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.util.Comparator;

              class A {
                  Comparator<ZonedDateTime> byEpoch = Comparator.comparing((ZonedDateTime dateTime) -> dateTime.toInstant().toEpochMilli());
              }
              """
          )
        );
    }

    @Test
    void unboundGetMillisKeepsParameterTypeInferredByGenericMethod() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Comparator;
              import java.util.List;
              import org.joda.time.DateTime;

              class A {
                  void sort(List<DateTime> dateTimes) {
                      dateTimes.sort(Comparator.comparingLong(DateTime::getMillis).reversed());
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.util.Comparator;
              import java.util.List;

              class A {
                  void sort(List<ZonedDateTime> dateTimes) {
                      dateTimes.sort(Comparator.comparingLong((ZonedDateTime dateTime) -> dateTime.toInstant().toEpochMilli()).reversed());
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
            JodaAbstractInstantToJavaTimeTest.this.defaults(spec);
        }

        @Test
        void mixedComparisonWithNullableArgument() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.DateTime;
                  import org.joda.time.Instant;

                  class A {
                      boolean compare(DateTime date, Instant instant) {
                          return date.isBefore(instant);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void sameTypeComparisonsWithNullableArguments() {
            rewriteRun(
              spec -> spec.dataTable(JodaTimeMigrationBlockers.Row.class, rows ->
                assertThat(rows).extracting(JodaTimeMigrationBlockers.Row::getReason).containsExactlyInAnyOrder(
                  "Calls Joda-Time's `isAfter(ReadableInstant)` with an argument that may be null, which Joda-Time treats as the current instant",
                  "Calls Joda-Time's `isBefore(ReadableInstant)` with an argument that may be null, which Joda-Time treats as the current instant",
                  "Calls Joda-Time's `isEqual(ReadableInstant)` with an argument that may be null, which Joda-Time treats as the current instant")),
              java(
                //language=java
                """
                  import org.joda.time.DateTime;
                  import org.joda.time.Instant;

                  class A {
                      boolean compareDates(DateTime left, DateTime right) {
                          return left.isAfter(right) || left.isEqual(null);
                      }

                      boolean compareInstants(Instant left, Instant right) {
                          return left.isBefore((right));
                      }
                  }
                  """
              )
            );
        }

        @Test
        void comparisonReferencesWithNullableArguments() {
            rewriteRun(
              //language=java
              java(
                """
                  import java.util.function.Predicate;
                  import org.joda.time.Instant;

                  class Bound {
                      Predicate<Instant> before(Instant left) {
                          return left::isBefore;
                      }
                  }
                  """
              ),
              //language=java
              java(
                """
                  import java.util.function.BiPredicate;
                  import org.joda.time.DateTime;

                  class Unbound {
                      BiPredicate<DateTime, DateTime> after = DateTime::isAfter;
                  }
                  """
              )
            );
        }

        @Test
        void comparisonUsingFixedJodaClock() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.DateTime;
                  import org.joda.time.DateTimeUtils;

                  class A {
                      boolean isNow(DateTime date) {
                          DateTimeUtils.setCurrentMillisFixed(0L);
                          try {
                              return date.isEqualNow();
                          } finally {
                              DateTimeUtils.setCurrentMillisSystem();
                          }
                      }
                  }
                  """
              )
            );
        }

        @Test
        void readableInstantThatReceivesAnInstant() {
            // `ReadableInstant` becomes `ZonedDateTime`, like the `DateTime` values that usually flow through it
            // language=java
            rewriteRun(
              // ChangeType renames the types in a call's Joda-Time method but keeps the method, such as plusDays(int)
              spec -> spec.recipeQualityValidation(RecipeQualityValidation.builder()
                .parserTypedTrees(ParserTypes.Erasure).build()),
              java(
                """
                  import org.joda.time.Instant;
                  import org.joda.time.ReadableInstant;

                  class A {
                      public void foo(ReadableInstant ri) {
                          ri.toString();
                      }
                      public void bar() {
                          foo(new Instant());
                      }
                  }
                  """
              )
            );
        }

        @Test
        void boundDateTimeGetMillisReference() {
            rewriteRun(
              //language=java
              java(
                """
                  import java.util.function.LongSupplier;
                  import org.joda.time.DateTime;

                  class A {
                      LongSupplier epoch(DateTime dateTime) {
                          return dateTime::getMillis;
                      }
                  }
                  """
              )
            );
        }
    }
}
