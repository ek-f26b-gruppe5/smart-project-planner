package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.model.DailyNeed;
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