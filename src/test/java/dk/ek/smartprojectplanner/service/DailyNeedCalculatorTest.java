package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.model.view.DailyNeed;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for DailyNeedCalculator (US10): hours per working day until a deadline.
 * Each test fixes "today" with a Clock, so the result doesn't depend on the day the tests run.
 */
class DailyNeedCalculatorTest {

    private static final ZoneId COPENHAGEN = ZoneId.of("Europe/Copenhagen");

    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 12, 9);
    private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 11);
    private static final LocalDate SATURDAY = LocalDate.of(2026, 12, 12);
    private static final LocalDate SUNDAY = LocalDate.of(2026, 12, 13);
    private static final LocalDate NEXT_MONDAY = LocalDate.of(2026, 12, 14);
    private static final LocalDate NEXT_FRIDAY = LocalDate.of(2026, 12, 18);
    private static final LocalDate TUESDAY_IN_TWO_WEEKS = LocalDate.of(2026, 12, 22);

    /** A calculator for which "today" is the given date. */
    private DailyNeedCalculator calculatorOn(LocalDate today) {
        return new DailyNeedCalculator(Clock.fixed(today.atStartOfDay(COPENHAGEN).toInstant(), COPENHAGEN));
    }

    /**
     * 40 hours from Wednesday to Tuesday two weeks later (10 working days) → 4,0 t/dag.
     */
    @Test
    void calculate_twoWorkingWeeks_dividesByWorkingDays() {
        // Act
        DailyNeed need = calculatorOn(WEDNESDAY).calculate(40, null, TUESDAY_IN_TWO_WEEKS);

        // Assert
        assertEquals(4.0, need.getHoursPerDay(), 0.001);
        assertEquals("4,0 t/dag", need.getLabel());
    }

    /**
     * From Friday to Monday → only 2 working days count, the weekend doesn't.
     */
    @Test
    void calculate_overWeekend_skipsSaturdayAndSunday() {
        // Act
        DailyNeed need = calculatorOn(FRIDAY).calculate(10, null, NEXT_MONDAY);

        // Assert
        assertEquals("5,0 t/dag", need.getLabel());
    }

    /**
     * A start date after today → counted from the start date, not from today.
     */
    @Test
    void calculate_startAfterToday_countsFromStart() {
        // Act: Monday to Friday is 5 working days
        DailyNeed need = calculatorOn(WEDNESDAY).calculate(10, NEXT_MONDAY, NEXT_FRIDAY);

        // Assert
        assertEquals("2,0 t/dag", need.getLabel());
    }

    /**
     * A start date before today → counted from today, so only the days left count.
     */
    @Test
    void calculate_startBeforeToday_countsFromToday() {
        // Act: Wednesday to Friday is 3 working days, whatever the start date
        DailyNeed need = calculatorOn(WEDNESDAY).calculate(9, WEDNESDAY.minusWeeks(2), FRIDAY);

        // Assert
        assertEquals("3,0 t/dag", need.getLabel());
    }

    /**
     * The deadline is today → all remaining hours fall on today.
     */
    @Test
    void calculate_deadlineToday_allHoursToday() {
        // Act
        DailyNeed need = calculatorOn(WEDNESDAY).calculate(6, null, WEDNESDAY);

        // Assert
        assertEquals("6,0 t/dag", need.getLabel());
    }

    /**
     * Saturday with a Sunday deadline → no working days left, so all hours count as one day.
     */
    @Test
    void calculate_noWorkingDaysLeft_countsAsOneDay() {
        // Act
        DailyNeed need = calculatorOn(SATURDAY).calculate(6, null, SUNDAY);

        // Assert
        assertEquals("6,0 t/dag", need.getLabel());
    }

    /**
     * The deadline has passed and work is left → "Overskredet", marked as overdue.
     */
    @Test
    void calculate_deadlinePassedWithWorkLeft_isOverdue() {
        // Act
        DailyNeed need = calculatorOn(WEDNESDAY).calculate(6, null, WEDNESDAY.minusDays(1));

        // Assert
        assertTrue(need.isOverdue());
        assertEquals("Overskredet", need.getLabel());
    }

    /**
     * The deadline has passed but nothing is left → "–", not "Overskredet".
     */
    @Test
    void calculate_deadlinePassedNothingLeft_isNothingLeft() {
        // Act
        DailyNeed need = calculatorOn(WEDNESDAY).calculate(0, null, WEDNESDAY.minusDays(1));

        // Assert
        assertEquals(DailyNeed.State.NOTHING_LEFT, need.getState());
        assertEquals("–", need.getLabel());
    }

    /**
     * No remaining hours before the deadline → "–".
     */
    @Test
    void calculate_noRemainingHours_isNothingLeft() {
        // Act
        DailyNeed need = calculatorOn(WEDNESDAY).calculate(0, null, NEXT_FRIDAY);

        // Assert
        assertEquals("–", need.getLabel());
    }

    /**
     * 10 hours over 3 working days → rounded to one decimal with a Danish comma: 3,3 t/dag.
     */
    @Test
    void calculate_unevenDivision_roundsToOneDecimal() {
        // Act
        DailyNeed need = calculatorOn(WEDNESDAY).calculate(10, null, FRIDAY);

        // Assert
        assertEquals("3,3 t/dag", need.getLabel());
    }

    // ---------- hoursInPeriod (US16) ----------

    /** Next week, Monday to Friday, seen from NEXT_MONDAY. */
    private static final LocalDate WEEK_AFTER_MONDAY = LocalDate.of(2026, 12, 21);
    private static final LocalDate WEEK_AFTER_FRIDAY = LocalDate.of(2026, 12, 25);

    /** 20 hours from Monday to Friday of this week → all 20 fall in the week. */
    @Test
    void hoursInPeriod_taskInsideWeek_allHours() {
        // Act
        double hours = calculatorOn(NEXT_MONDAY).hoursInPeriod(20, null, NEXT_FRIDAY, NEXT_MONDAY, NEXT_FRIDAY);

        // Assert
        assertEquals(20.0, hours, 0.001);
    }

    /** 21 hours from Monday to Tuesday the week after (7 working days) → this week gets 5 of them: 15 hours. */
    @Test
    void hoursInPeriod_taskReachingIntoNextWeek_getsItsShareOfDays() {
        // Act
        double hours = calculatorOn(NEXT_MONDAY).hoursInPeriod(21, null, TUESDAY_IN_TWO_WEEKS, NEXT_MONDAY, NEXT_FRIDAY);

        // Assert
        assertEquals(15.0, hours, 0.001);
    }

    /** A deadline this Friday, asked about next week → nothing falls in that week. */
    @Test
    void hoursInPeriod_deadlineBeforePeriod_isZero() {
        // Act
        double hours = calculatorOn(NEXT_MONDAY).hoursInPeriod(20, null, NEXT_FRIDAY, WEEK_AFTER_MONDAY, WEEK_AFTER_FRIDAY);

        // Assert
        assertEquals(0.0, hours, 0.001);
    }

    /** A deadline last Friday with 20 hours left → overdue, so all 20 fall in this week, and none in the next. */
    @Test
    void hoursInPeriod_overdueTask_allHoursInThisWeekOnly() {
        // Arrange
        DailyNeedCalculator calculator = calculatorOn(NEXT_MONDAY);

        // Act
        double thisWeek = calculator.hoursInPeriod(20, null, FRIDAY, NEXT_MONDAY, NEXT_FRIDAY);
        double nextWeek = calculator.hoursInPeriod(20, null, FRIDAY, WEEK_AFTER_MONDAY, WEEK_AFTER_FRIDAY);

        // Assert
        assertEquals(20.0, thisWeek, 0.001);
        assertEquals(0.0, nextWeek, 0.001);
    }

    /** The subproject starts next week → nothing falls in this week. */
    @Test
    void hoursInPeriod_startAfterPeriod_isZero() {
        // Act
        double hours = calculatorOn(NEXT_MONDAY).hoursInPeriod(20, WEEK_AFTER_MONDAY, WEEK_AFTER_FRIDAY,
                NEXT_MONDAY, NEXT_FRIDAY);

        // Assert
        assertEquals(0.0, hours, 0.001);
    }
}