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
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.java.Assertions.mavenProject;

@Execution(ExecutionMode.SAME_THREAD)
class JodaFormatterToJavaTimeTest implements RewriteTest {
    @Override
    public void defaults(RecipeSpec spec) {
        spec
          .recipe(new NoJodaTime(null))
          .parser(JavaParser.fromJavaVersion().classpathFromResources(new InMemoryExecutionContext(), "joda-time-2", "threeten-extra-1"));
    }

    @DocumentExample
    @Test
    void migrateDateTimeFormat() {
        //language=java
        rewriteRun(
          java(
            """
              import org.joda.time.format.DateTimeFormat;

              class A {
                  public void foo() {
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");
                      DateTimeFormat.shortTime();
                      DateTimeFormat.mediumTime();
                  }
              }
              """,
            """
              import java.time.format.DateTimeFormatter;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.FormatStyle;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class A {
                  public void foo() {
                      new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss.SSSZ").toFormatter(Locale.getDefault());
                      DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault());
                      DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(Locale.getDefault());
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateDateTimeFormatter() {
        // language=java
        rewriteRun(
          java(
            """
              import org.joda.time.format.DateTimeFormat;
              import org.joda.time.DateTime;

              class A {
                  public void foo() {
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss").withZoneUTC().parseDateTime("2024-10-25T15:45:00");
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss").withZoneUTC().parseMillis("2024-10-25T15:45:00");
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss").print(new DateTime());
                  }
              }
              """,
            """
              import java.time.ZoneOffset;
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;
              import java.util.Optional;

              class A {
                  public void foo() {
                      ZonedDateTime.parse("2024-10-25T15:45:00", new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss").toFormatter(Locale.getDefault()).withZone(ZoneOffset.UTC));
                      ZonedDateTime.parse("2024-10-25T15:45:00", new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss").toFormatter(Locale.getDefault()).withZone(ZoneOffset.UTC)).toInstant().toEpochMilli();
                      new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss").toFormatter(Locale.getDefault()).format(Optional.ofNullable(ZonedDateTime.now()).orElseGet(ZonedDateTime::now));
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateClassesWithFqn() {
        //language=java
        rewriteRun(
          java(
            """
              class A {
                  public void foo() {
                      org.joda.time.format.DateTimeFormat.forPattern("HH:mm:ss");
                  }
              }
              """,
            """
              import java.time.format.DateTimeFormatter;
              import java.util.Locale;

              class A {
                  public void foo() {
                      DateTimeFormatter.ofPattern("HH:mm:ss", Locale.getDefault());
                  }
              }
              """
          )
        );
    }

    @Test
    void translatePatterns() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;
              import org.joda.time.format.DateTimeFormat;
              import org.joda.time.format.DateTimeFormatter;

              class A {
                  DateTimeFormatter f() {
                      return DateTimeFormat.forPattern("dd/MM/YYYY HH:mm:ss ZZ []{}#");
                  }

                  String print(DateTime dt) {
                      return dt.toString("YYYY-MM-dd");
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatter;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class A {
                  DateTimeFormatter f() {
                      return new DateTimeFormatterBuilder().appendPattern("dd/MM/").appendValue(ChronoField.YEAR_OF_ERA, 4, 9, SignStyle.NOT_NEGATIVE).appendPattern(" HH:mm:ss xxx' []{}#'").toFormatter(Locale.getDefault());
                  }

                  String print(ZonedDateTime dt) {
                      return dt.format(new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR_OF_ERA, 4, 9, SignStyle.NOT_NEGATIVE).appendPattern("-MM-dd").toFormatter(Locale.getDefault()));
                  }
              }
              """
          )
        );
    }

    @Test
    void formatDateTimeWithConstantPatterns() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;

              class A {
                  static final String DAY = "yyyy-MM-dd";
                  static final String YEAR_OF_ERA = "YYYY-MM-dd";

                  String displayDay(DateTime date) {
                      return date.toString(DAY);
                  }

                  String displayYearOfEra(DateTime date) {
                      return date.toString(YEAR_OF_ERA);
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class A {
                  static final String DAY = "yyyy-MM-dd";
                  static final String YEAR_OF_ERA = "YYYY-MM-dd";

                  String displayDay(ZonedDateTime date) {
                      return date.format(new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd").toFormatter(Locale.getDefault()));
                  }

                  String displayYearOfEra(ZonedDateTime date) {
                      return date.format(new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR_OF_ERA, 4, 9, SignStyle.NOT_NEGATIVE).appendPattern("-MM-dd").toFormatter(Locale.getDefault()));
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateFormatterFactoriesWithKnownPatterns() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.format.DateTimeFormat;
              import org.joda.time.format.DateTimeFormatter;

              class A {
                  static final String YEAR = "YYYY";
                  static final String DAY = "-MM-dd";
                  static final String PATTERN = YEAR + DAY;

                  DateTimeFormatter formatter() {
                      String localPattern = "yyyy-MM-dd";
                      return DateTimeFormat.forPattern(localPattern);
                  }

                  DateTimeFormatter qualified() {
                      return DateTimeFormat.forPattern(A.PATTERN);
                  }
              }
              """,
            """
              import java.time.format.DateTimeFormatter;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class A {
                  static final String YEAR = "YYYY";
                  static final String DAY = "-MM-dd";
                  static final String PATTERN = YEAR + DAY;

                  DateTimeFormatter formatter() {
                      String localPattern = "yyyy-MM-dd";
                      return new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd").toFormatter(Locale.getDefault());
                  }

                  DateTimeFormatter qualified() {
                      return new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR_OF_ERA, 4, 9, SignStyle.NOT_NEGATIVE).appendPattern("-MM-dd").toFormatter(Locale.getDefault());
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateFormattingWithEffectivelyFinalLocalPattern() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;

              class A {
                  String print(DateTime date) {
                      String pattern = "YYYY-MM-dd";
                      return date.toString((pattern));
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class A {
                  String print(ZonedDateTime date) {
                      String pattern = "YYYY-MM-dd";
                      return date.format(new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR_OF_ERA, 4, 9, SignStyle.NOT_NEGATIVE).appendPattern("-MM-dd").toFormatter(Locale.getDefault()));
                  }
              }
              """
          )
        );
    }

    @Test
    void migratePatternDeclaredInAnotherFile() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.format.DateTimeFormat;
              import org.joda.time.format.DateTimeFormatter;

              class Formatters {
                  DateTimeFormatter formatter() {
                      return DateTimeFormat.forPattern(Patterns.DATE);
                  }
              }
              """,
            """
              import java.time.format.DateTimeFormatter;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class Formatters {
                  DateTimeFormatter formatter() {
                      return new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR_OF_ERA, 4, 9, SignStyle.NOT_NEGATIVE).appendPattern("-MM-dd").toFormatter(Locale.getDefault());
                  }
              }
              """
          ),
          //language=java
          java(
            """
              class Patterns {
                  static final String DATE = "YYYY-MM-dd";
              }
              """
          )
        );
    }

    @Test
    void migrateStaticallyImportedInterfaceConstant() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.format.DateTimeFormat;
              import org.joda.time.format.DateTimeFormatter;

              import static p.Patterns.DATE;

              class Formatters {
                  DateTimeFormatter formatter() {
                      return DateTimeFormat.forPattern(DATE);
                  }
              }
              """,
            """
              import java.time.format.DateTimeFormatter;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class Formatters {
                  DateTimeFormatter formatter() {
                      return new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd").toFormatter(Locale.getDefault());
                  }
              }
              """
          ),
          //language=java
          java(
            """
              package p;

              public interface Patterns {
                  String DATE = "yyyy-MM-dd";
              }
              """
          )
        );
    }

    @Test
    void migrateAnUnmodifiedPrivateFieldInALaterStaticInitializer() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.format.DateTimeFormat;
              import org.joda.time.format.DateTimeFormatter;

              class A {
                  private static String pattern = "yyyy-MM-dd";
                  private static final DateTimeFormatter FORMAT = DateTimeFormat.forPattern(pattern);
              }
              """,
            """
              import java.time.format.DateTimeFormatter;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class A {
                  private static String pattern = "yyyy-MM-dd";
                  private static final DateTimeFormatter FORMAT = new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd").toFormatter(Locale.getDefault());
              }
              """
          )
        );
    }

    @Test
    void migrateKnownPatternWithLocale() {
        rewriteRun(
          //language=java
          java(
            """
              import java.util.Locale;
              import org.joda.time.DateTime;

              class A {
                  static final String PATTERN = "MMM d";
                  String print(DateTime value) {
                      return value.toString(PATTERN, Locale.US);
                  }

                  String localized(DateTime value, Locale locale) {
                      return value.toString(PATTERN, locale);
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatter;
              import java.util.Locale;
              import java.util.Optional;

              class A {
                  static final String PATTERN = "MMM d";
                  String print(ZonedDateTime value) {
                      return value.format(DateTimeFormatter.ofPattern(PATTERN, Locale.US));
                  }

                  String localized(ZonedDateTime value, Locale locale) {
                      return value.format(DateTimeFormatter.ofPattern(PATTERN, Optional.ofNullable(locale).orElseGet(Locale::getDefault)));
                  }
              }
              """
          )
        );
    }

    @Test
    void preserveDefaultIsoFormattingForNullPattern() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;

              import java.util.Locale;

              class A {
                  String print(DateTime value) {
                      return value.toString((String) null);
                  }

                  String printWithLocale(DateTime value) {
                      return value.toString(null, locale());
                  }

                  Locale locale() {
                      return Locale.FRANCE;
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;
              import java.util.Optional;

              class A {
                  String print(ZonedDateTime value) {
                      return value.format(new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss.SSSXXXXX").toFormatter(Locale.ROOT));
                  }

                  String printWithLocale(ZonedDateTime value) {
                      return value.format(new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss.SSSXXXXX").toFormatter(Optional.ofNullable(locale()).orElse(Locale.ROOT)));
                  }

                  Locale locale() {
                      return Locale.FRANCE;
                  }
              }
              """
          )
        );
    }

    @Test
    void translatePatternLetters() {
        assertThat(JodaFormatterToJavaTime.translatePattern("dd/MM/YYYY HH:mm:ss ZZ []{}#")).isEqualTo("dd/MM/yyyy HH:mm:ss xxx' []{}#'");
        assertThat(JodaFormatterToJavaTime.translatePattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ")).isEqualTo("uuuu-MM-dd'T'HH:mm:ss.SSSZ");
        assertThat(JodaFormatterToJavaTime.translatePattern("EEEEE, MMMMM d")).isEqualTo("EEEE, MMMM d");
        assertThat(JodaFormatterToJavaTime.translatePattern("HH:mm:sss")).isNull();
        assertThat(JodaFormatterToJavaTime.translatePattern("xxxx-'W'ww-e")).isNull();
        assertThat(JodaFormatterToJavaTime.translatePattern("GGGG yyyy")).isEqualTo("G uuuu");
        assertThat(JodaFormatterToJavaTime.translatePattern("yyyy''MM")).isEqualTo("uuuu''MM");
        assertThat(JodaFormatterToJavaTime.translatePattern("")).isNull();
        assertThat(JodaFormatterToJavaTime.translatePattern("HH:mm:ss.SSSS")).isNull();
        assertThat(JodaFormatterToJavaTime.translatePattern("HH:mm zzzz")).isNull();
    }

    @Test
    void preserveFormatterEvaluationOrderAndNullablePrintArguments() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.Instant;
              import org.joda.time.LocalDate;
              import org.joda.time.format.DateTimeFormat;
              import org.joda.time.format.DateTimeFormatter;

              class A {
                  DateTimeFormatter formatter() {
                      return DateTimeFormat.forPattern("MM");
                  }

                  long millis() {
                      return 0L;
                  }

                  String printMillis() {
                      return formatter().print(millis());
                  }

                  String printInstant(Instant instant) {
                      return formatter().print(instant);
                  }

                  String printPartial(LocalDate date) {
                      return DateTimeFormat.forPattern("MM").print(date);
                  }
              }
              """,
            """
              import java.time.*;
              import java.time.format.DateTimeFormatter;
              import java.util.Locale;
              import java.util.Optional;

              class A {
                  DateTimeFormatter formatter() {
                      return DateTimeFormatter.ofPattern("MM", Locale.getDefault());
                  }

                  long millis() {
                      return 0L;
                  }

                  String printMillis() {
                      return formatter().format(ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis()), ZoneId.systemDefault()));
                  }

                  String printInstant(Instant instant) {
                      return formatter().format(Optional.ofNullable(instant).map(instantValue -> instantValue.atZone(ZoneOffset.UTC)).orElseGet(ZonedDateTime::now));
                  }

                  String printPartial(LocalDate date) {
                      return DateTimeFormatter.ofPattern("MM", Locale.getDefault()).format(Optional.ofNullable(date).orElseThrow(() -> new IllegalArgumentException("The partial must not be null")));
                  }
              }
              """
          )
        );
    }

    @Test
    void isoFormats() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;
              import org.joda.time.format.ISODateTimeFormat;

              class A {
                  String print(DateTime dt) {
                      return ISODateTimeFormat.dateTime().print(dt);
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;
              import java.util.Optional;

              class A {
                  String print(ZonedDateTime dt) {
                      return new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss.SSSXXXXX").toFormatter(Locale.ROOT).format(Optional.ofNullable(dt).orElseGet(ZonedDateTime::now));
                  }
              }
              """
          )
        );
    }

    @Test
    void parseDateOnlyPatternAtStartOfDay() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.DateTime;
              import org.joda.time.DateTimeZone;
              import org.joda.time.format.DateTimeFormat;

              class A {
                  private static final String PATTERN = "yyyy-MM-dd";

                  DateTime parse() {
                      return DateTimeFormat.forPattern(PATTERN).withZone(DateTimeZone.UTC).parseDateTime("2024-02-29");
                  }
              }
              """,
            """
              import java.time.LocalDate;
              import java.time.ZoneOffset;
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class A {
                  private static final String PATTERN = "yyyy-MM-dd";

                  ZonedDateTime parse() {
                      return LocalDate.parse("2024-02-29", new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd").toFormatter(Locale.getDefault()).withZone(ZoneOffset.UTC)).atStartOfDay(ZoneOffset.UTC);
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateCanonicalLocalParserLiterals() {
        rewriteRun(
          //language=java
          java(
            """
              import org.joda.time.LocalDate;
              import org.joda.time.LocalDateTime;
              import org.joda.time.LocalTime;
              import org.joda.time.format.DateTimeFormat;
              import org.joda.time.format.ISODateTimeFormat;

              class A {
                  LocalDate date() {
                      return ISODateTimeFormat.date().parseLocalDate("2024-02-29");
                  }

                  LocalDateTime dateTime() {
                      return ISODateTimeFormat.dateHourMinuteSecond().parseLocalDateTime("2024-02-29T12:34:56");
                  }

                  LocalDateTime minute() {
                      return ISODateTimeFormat.dateHourMinute().parseLocalDateTime("2024-02-29T12:34");
                  }

                  LocalDateTime millis() {
                      return ISODateTimeFormat.dateHourMinuteSecondMillis().parseLocalDateTime("2024-02-29T12:34:56.007");
                  }

                  LocalTime time() {
                      return DateTimeFormat.forPattern("HH:mm").parseLocalTime("12:34");
                  }
              }
              """,
            """
              import java.time.LocalDate;
              import java.time.LocalDateTime;
              import java.time.LocalTime;
              import java.time.format.DateTimeFormatter;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;
              import java.util.Locale;

              class A {
                  LocalDate date() {
                      return LocalDate.parse("2024-02-29", new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd").toFormatter(Locale.ROOT));
                  }

                  LocalDateTime dateTime() {
                      return LocalDateTime.parse("2024-02-29T12:34:56", new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss").toFormatter(Locale.ROOT));
                  }

                  LocalDateTime minute() {
                      return LocalDateTime.parse("2024-02-29T12:34", new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm").toFormatter(Locale.ROOT));
                  }

                  LocalDateTime millis() {
                      return LocalDateTime.parse("2024-02-29T12:34:56.007", new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss.SSS").toFormatter(Locale.ROOT));
                  }

                  LocalTime time() {
                      return LocalTime.parse("12:34", DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()));
                  }
              }
              """
          )
        );
    }

    @Nested
    class NoChange {

        @Test
        void doNotChangePartialsWithMissingPrintFields() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.LocalDate;
                  import org.joda.time.format.DateTimeFormat;

                  class A {
                      String print(LocalDate date) {
                          return date.toString("yyyy-MM-dd HH");
                      }
                  }
                  """
              ),
              //language=java
              java(
                """
                  import org.joda.time.LocalDate;
                  import org.joda.time.format.DateTimeFormat;

                  class B {
                      String print(LocalDate date) {
                          return DateTimeFormat.forPattern("HH").print(date);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeNamedEmptyPattern() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.DateTime;

                  class A {
                      static final String PATTERN = "";

                      String print(DateTime date) {
                          return date.toString(PATTERN);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeInvalidInlineDateAndTime() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.format.DateTimeFormat;
                  import org.joda.time.format.ISODateTimeFormat;

                  class A {
                      void parse() {
                          DateTimeFormat.forPattern("yyyy-MM-dd").withZoneUTC().parseDateTime("2024-02-30");
                          DateTimeFormat.forPattern("HH:mm:ss").parseLocalTime("24:00:00");
                          ISODateTimeFormat.date().parseLocalDate("2024-02-30");
                          ISODateTimeFormat.dateHourMinute().parseLocalDateTime("");
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeLocalizedDateAndZoneStyles() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.format.DateTimeFormat;

                  class A {
                      void print() {
                          DateTimeFormat.shortDate().print(0L);
                          DateTimeFormat.fullTime().print(0L);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void leaveRuntimeParsingThroughFormatterAliasesOnJoda() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.DateTime;
                  import org.joda.time.LocalDate;
                  import org.joda.time.format.DateTimeFormat;
                  import org.joda.time.format.DateTimeFormatter;

                  class A {
                      private static final DateTimeFormatter FORMAT = DateTimeFormat.forPattern("yyyy-MM-dd HH:mm");
                      private static final DateTimeFormatter UTC_FORMAT = DateTimeFormat.forPattern("yyyy-MM-dd HH:mm").withZoneUTC();

                      LocalDate localDate(String s) {
                          return FORMAT.parseLocalDate(s);
                      }

                      DateTime dateTime(String s) {
                          return FORMAT.parseDateTime(s);
                      }

                      DateTime utc(String s) {
                          return UTC_FORMAT.parseDateTime(s);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void leaveNamedDateValidatorOnJodaUntilInvalidDatesAndExceptionsArePreserved() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.format.DateTimeFormat;

                  class DateValidator {
                      private static final String PATTERN = "yyyy-MM-dd";

                      boolean isValid(String text) {
                          try {
                              DateTimeFormat.forPattern(PATTERN).parseDateTime(text);
                              return true;
                          } catch (IllegalArgumentException e) {
                              return false;
                          }
                      }
                  }
                  """
              )
            );
        }

        @Test
        void leaveLocalDateParserWithNamedPatternOnJoda() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.LocalDate;
                  import org.joda.time.format.DateTimeFormat;

                  class Parser {
                      private static final String PATTERN = "yyyy-MM-dd";

                      LocalDate parse(String text) {
                          return DateTimeFormat.forPattern(PATTERN).parseLocalDate(text);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void leaveLocalDateTimeParserWithNamedPatternOnJoda() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.LocalDateTime;
                  import org.joda.time.format.DateTimeFormat;
                  import org.joda.time.format.DateTimeFormatter;

                  class Parser {
                      private static final String PATTERN = "yyyy-MM-dd HH:mm:ss";
                      private static final DateTimeFormatter FORMAT = DateTimeFormat.forPattern(PATTERN).withZoneUTC();

                      LocalDateTime parse(String text) {
                          return FORMAT.parseLocalDateTime(text);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void leaveLocalTimeParserWithNamedPatternOnJoda() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.LocalTime;
                  import org.joda.time.format.DateTimeFormat;

                  class Parser {
                      private static final String PATTERN = "HH:mm:ss";

                      LocalTime parse(String text) {
                          return DateTimeFormat.forPattern(PATTERN).parseLocalTime(text);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void leaveNamedZonedParserOnJodaEvenWhenItsPatternCanBeTranslated() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.DateTime;
                  import org.joda.time.format.DateTimeFormat;

                  class TimestampParser {
                      private static final String PATTERN = "yyyy-MM-dd HH:mm:ss ZZ";

                      long parse(String text) {
                          return DateTime.parse(text, DateTimeFormat.forPattern(PATTERN)).getMillis();
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeFormattingWithMutablePattern() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.DateTime;

                  class A {
                      String pattern = "YYYY-MM-dd";

                      String display(DateTime date) {
                          return date.toString(pattern);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeFormatterFactoryWithReassignedPattern() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.format.DateTimeFormat;
                  import org.joda.time.format.DateTimeFormatter;

                  class A {
                      DateTimeFormatter formatter(String suffix) {
                          String pattern = "yyyy-MM-dd";
                          pattern += suffix;
                          return DateTimeFormat.forPattern(pattern);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeFormatterFactoryWithCallerProvidedPattern() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.format.DateTimeFormat;
                  import org.joda.time.format.DateTimeFormatter;

                  class A {
                      DateTimeFormatter formatter(String pattern) {
                          return DateTimeFormat.forPattern(pattern);
                      }
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangeEarlierStaticReadOfAnUninitializedField() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.format.DateTimeFormat;
                  import org.joda.time.format.DateTimeFormatter;

                  class A {
                      private static final DateTimeFormatter FORMAT = DateTimeFormat.forPattern(A.pattern);
                      private static String pattern = "yyyy-MM-dd";
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangePatternComputedInAnotherFile() {
            rewriteRun(
              //language=java
              java(
                """
                  import org.joda.time.format.DateTimeFormat;
                  import org.joda.time.format.DateTimeFormatter;

                  class Formatters {
                      DateTimeFormatter formatter() {
                          return DateTimeFormat.forPattern(Patterns.DATE);
                      }
                  }
                  """
              ),
              //language=java
              java(
                """
                  class Patterns {
                      static final String DATE = String.valueOf("YYYY-MM-dd");
                  }
                  """
              )
            );
        }

        @Test
        void doNotChangePatternDeclaredInAnotherProject() {
            rewriteRun(
              mavenProject("consumer",
                //language=java
                java(
                  """
                    import org.joda.time.format.DateTimeFormat;
                    import org.joda.time.format.DateTimeFormatter;

                    class Formatters {
                        DateTimeFormatter formatter() {
                            return DateTimeFormat.forPattern(Patterns.DATE);
                        }
                    }
                    """
                )
              ),
              mavenProject("patterns",
                //language=java
                java(
                  """
                    class Patterns {
                        static final String DATE = "YYYY-MM-dd";
                    }
                    """
                )
              )
            );
        }
    }
}
