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
                      DateTimeFormat.shortDate();
                      DateTimeFormat.mediumDate();
                      DateTimeFormat.longDate();
                      DateTimeFormat.fullDate();
                      DateTimeFormat.shortTime();
                      DateTimeFormat.mediumTime();
                      DateTimeFormat.longTime();
                      DateTimeFormat.fullTime();
                      DateTimeFormat.shortDateTime();
                      DateTimeFormat.mediumDateTime();
                      DateTimeFormat.longDateTime();
                      DateTimeFormat.fullDateTime();
                  }
              }
              """,
            """
              import java.time.format.DateTimeFormatter;
              import java.time.format.FormatStyle;

              class A {
                  public void foo() {
                      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");
                      DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT);
                      DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);
                      DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG);
                      DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL);
                      DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT);
                      DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM);
                      DateTimeFormatter.ofLocalizedTime(FormatStyle.LONG);
                      DateTimeFormatter.ofLocalizedTime(FormatStyle.FULL);
                      DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT, FormatStyle.SHORT);
                      DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.MEDIUM);
                      DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.LONG);
                      DateTimeFormatter.ofLocalizedDateTime(FormatStyle.FULL, FormatStyle.FULL);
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
              import org.joda.time.DateTimeZone;

              class A {
                  public void foo() {
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss").parseDateTime("2024-10-25T15:45:00");
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss").parseMillis("2024-10-25T15:45:00");
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss").print(1234567890L);
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss").print(new DateTime());
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(DateTimeZone.UTC);
                      DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss").withZoneUTC();
                  }
              }
              """,
            """
              import java.time.Instant;
              import java.time.ZoneId;
              import java.time.ZoneOffset;
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatter;

              class A {
                  public void foo() {
                      ZonedDateTime.parse("2024-10-25T15:45:00", DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneId.systemDefault()));
                      ZonedDateTime.parse("2024-10-25T15:45:00", DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneId.systemDefault())).toInstant().toEpochMilli();
                      ZonedDateTime.ofInstant(Instant.ofEpochMilli(1234567890L), ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
                      ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
                      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);
                      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);
                  }
              }
              """
          )
        );
    }

    @Test
    void migrateClassesWithFqn() {
        // language=java
        rewriteRun(
          java(
            """
              class A {
                  public void foo() {
                      org.joda.time.format.DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");
                  }
              }
              """,
            """
              import java.time.format.DateTimeFormatter;

              class A {
                  public void foo() {
                      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");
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
                      return DateTimeFormat.forPattern("dd/MM/YYYY HH:mm:ss ZZ [ZZZ]");
                  }

                  String print(DateTime dt) {
                      return dt.toString("YYYY-MM-dd");
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatter;

              class A {
                  DateTimeFormatter f() {
                      return DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss xxx '['VV']'");
                  }

                  String print(ZonedDateTime dt) {
                      return dt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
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
              import java.time.format.DateTimeFormatter;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;

              class A {
                  static final String DAY = "yyyy-MM-dd";
                  static final String YEAR_OF_ERA = "YYYY-MM-dd";

                  String displayDay(ZonedDateTime date) {
                      return date.format(new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd").toFormatter());
                  }

                  String displayYearOfEra(ZonedDateTime date) {
                      return date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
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

              class A {
                  static final String YEAR = "YYYY";
                  static final String DAY = "-MM-dd";
                  static final String PATTERN = YEAR + DAY;

                  DateTimeFormatter formatter() {
                      String localPattern = "yyyy-MM-dd";
                      return DateTimeFormatter.ofPattern(localPattern);
                  }

                  DateTimeFormatter qualified() {
                      return DateTimeFormatter.ofPattern("yyyy-MM-dd");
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
              import java.time.format.DateTimeFormatter;

              class A {
                  String print(ZonedDateTime date) {
                      String pattern = "YYYY-MM-dd";
                      return date.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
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

              class Formatters {
                  DateTimeFormatter formatter() {
                      return DateTimeFormatter.ofPattern("yyyy-MM-dd");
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

              import static p.Patterns.DATE;

              class Formatters {
                  DateTimeFormatter formatter() {
                      return DateTimeFormatter.ofPattern(DATE);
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

              class A {
                  private static String pattern = "yyyy-MM-dd";
                  private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern(pattern);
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

              class A {
                  String print(DateTime value) {
                      return value.toString((String) null);
                  }
              }
              """,
            """
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatterBuilder;
              import java.time.format.SignStyle;
              import java.time.temporal.ChronoField;

              class A {
                  String print(ZonedDateTime value) {
                      return value.format(new DateTimeFormatterBuilder().appendValue(ChronoField.YEAR, 4, 9, SignStyle.NORMAL).appendPattern("-MM-dd'T'HH:mm:ss.SSSXXXXX").toFormatter());
                  }
              }
              """
          )
        );
    }

    @Test
    void translatePatternLetters() {
        assertThat(JodaFormatterToJavaTime.translatePattern("dd/MM/YYYY HH:mm:ss ZZ [ZZZ]")).isEqualTo("dd/MM/yyyy HH:mm:ss xxx '['VV']'");
        assertThat(JodaFormatterToJavaTime.translatePattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ")).isEqualTo("yyyy-MM-dd'T'HH:mm:ss.SSSZ");
        assertThat(JodaFormatterToJavaTime.translatePattern("EEEEE, MMMMM d")).isEqualTo("EEEE, MMMM d");
        assertThat(JodaFormatterToJavaTime.translatePattern("HH:mm:sss")).isNull();
        assertThat(JodaFormatterToJavaTime.translatePattern("xxxx-'W'ww-e")).isNull();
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
              import java.time.format.DateTimeFormatter;

              class A {
                  String print(ZonedDateTime dt) {
                      return dt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX"));
                  }
              }
              """
          )
        );
    }

    @Test
    void parseWithFormatters() {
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
              """,
            """
              import java.time.LocalDate;
              import java.time.ZoneId;
              import java.time.ZoneOffset;
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatter;

              class A {
                  private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
                  private static final DateTimeFormatter UTC_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);

                  LocalDate localDate(String s) {
                      return LocalDate.parse(s, FORMAT);
                  }

                  ZonedDateTime dateTime(String s) {
                      return ZonedDateTime.parse(s, FORMAT.withZone(ZoneId.systemDefault()));
                  }

                  ZonedDateTime utc(String s) {
                      return ZonedDateTime.parse(s, UTC_FORMAT);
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
              import org.joda.time.format.DateTimeFormat;
              import org.joda.time.format.DateTimeFormatter;

              class A {
                  static final DateTimeFormatter FMT = DateTimeFormat.forPattern("yyyy-MM-dd");

                  DateTime parse(String s) {
                      return FMT.parseDateTime(s);
                  }
              }
              """,
            """
              import java.time.LocalDate;
              import java.time.ZoneId;
              import java.time.ZonedDateTime;
              import java.time.format.DateTimeFormatter;

              class A {
                  static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

                  ZonedDateTime parse(String s) {
                      return LocalDate.parse(s, FMT).atStartOfDay(ZoneId.systemDefault());
                  }
              }
              """
          )
        );
    }

    @Nested
    class NoChange {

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
