package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.model.view.DailyNeed;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * Works out how many hours per working day are needed to reach a deadline (US10).
 * Rules (decision log): only working days count (Monday–Friday, no public holidays), counted from today,
 * or from the start date if it is later, up to and including the deadline.
 * "Today" comes from the injected Clock, so tests can fix the date.
 */
@Component
public class DailyNeedCalculator {

    private final Clock clock;

    /**
     * @param clock tells what day it is; the real clock in the app, a fixed one in tests
     */
    public DailyNeedCalculator(Clock clock) {
        this.clock = clock;
    }

    /**
     * The hours per working day needed to finish the remaining hours by the deadline.
     *
     * @param remainingHours the estimated hours not "Færdig" yet
     * @param start          when the work can start (a project's or subproject's start date); null means today
     * @param deadline       the deadline
     * @return the hours per working day; "Overskredet" if the deadline has passed with work left;
     *         "–" if nothing is left. With no working days left (e.g. a weekend deadline), all hours fall on one day
     */
    public DailyNeed calculate(int remainingHours, LocalDate start, LocalDate deadline) {
        if (remainingHours <= 0) {
            return DailyNeed.nothingLeft();
        }
        LocalDate today = LocalDate.now(clock);
        if (deadline.isBefore(today)) {
            return DailyNeed.overdue();
        }
        LocalDate from = start != null && start.isAfter(today) ? start : today;
        long days = Math.max(1, countWorkingDays(from, deadline));
        return DailyNeed.perDay((double) remainingHours / days);
    }

    /**
     * How many of a task's remaining hours fall in a period, e.g. one week (US16). The same rule as
     * {@link #calculate}: the hours are spread evenly over the working days from today (or the start date,
     * if later) to the deadline, and the period gets the days it overlaps.
     * <p>
     *     A task over its deadline is due now: all its hours fall in the period that holds the first
     *     working day from today, and in no other. With no working day before the deadline
     *     (e.g. a weekend deadline), all hours fall in the period that holds the deadline.
     * </p>
     *
     * @param remainingHours the estimated hours not "Færdig" yet
     * @param start          when the work can start (the subproject's start date); null means today
     * @param deadline       the task's deadline
     * @param from           the period's first day
     * @param to             the period's last day
     * @return the hours in the period; 0 if none fall in it
     */
    public double hoursInPeriod(int remainingHours, LocalDate start, LocalDate deadline, LocalDate from, LocalDate to) {
        DailyNeed need = calculate(remainingHours, start, deadline);
        if (need.getState() == DailyNeed.State.NOTHING_LEFT) {
            return 0;
        }
        LocalDate today = LocalDate.now(clock);
        if (need.isOverdue()) {
            return isInside(nextWorkingDay(today), from, to) ? remainingHours : 0;
        }
        LocalDate workStart = start != null && start.isAfter(today) ? start : today;
        if (countWorkingDays(workStart, deadline) == 0) {
            return isInside(deadline, from, to) ? remainingHours : 0;
        }
        LocalDate overlapFrom = workStart.isAfter(from) ? workStart : from;
        LocalDate overlapTo = deadline.isBefore(to) ? deadline : to;
        return need.getHoursPerDay() * countWorkingDays(overlapFrom, overlapTo);
    }

    /** Whether a day lies in a period, both ends included. */
    private static boolean isInside(LocalDate day, LocalDate from, LocalDate to) {
        return !day.isBefore(from) && !day.isAfter(to);
    }

    /**
     * The day itself if it is Monday–Friday, otherwise the Monday after.
     *
     * @param day any day
     * @return the first working day on or after it
     */
    static LocalDate nextWorkingDay(LocalDate day) {
        LocalDate next = day;
        while (next.getDayOfWeek() == DayOfWeek.SATURDAY || next.getDayOfWeek() == DayOfWeek.SUNDAY) {
            next = next.plusDays(1);
        }
        return next;
    }

    /**
     * Counts Monday–Friday from one date to another, both included.
     *
     * @param from the first day
     * @param to   the last day
     * @return the number of working days; 0 if from is after to
     */
    static long countWorkingDays(LocalDate from, LocalDate to) {
        long days = 0;
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            if (day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY) {
                days++;
            }
        }
        return days;
    }
}