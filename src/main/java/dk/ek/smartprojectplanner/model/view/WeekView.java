package dk.ek.smartprojectplanner.model.view;

import java.time.LocalDate;
import java.time.temporal.WeekFields;

/**
 * One ISO week on the dashboard (US16), shared by the manager's workload and the employee's "Min uge",
 * so the week navigation and the empty-week hint work the same for both.
 * For the current week the period runs from today (or Monday, if later) to Friday, so it only holds the work
 * that is left; a later week runs Monday to Friday. The year is the ISO week-based year:
 * 1 January 2027 is in week 53 of 2026.
 */
public abstract class WeekView {
    private final LocalDate monday;
    private final LocalDate from;
    private final LocalDate to;
    private final boolean current;
    private final LocalDate nextWorkDay;

    /**
     * @param monday      the Monday of the week
     * @param from        the period's first day: today in the current week, otherwise the Monday
     * @param to          the period's last day, the week's Friday
     * @param current     whether this is the current week (there is no earlier week to go back to)
     * @param nextWorkDay the first day after the week where open work starts, for the hint on an empty week;
     *                    null if there is none
     */
    protected WeekView(LocalDate monday, LocalDate from, LocalDate to, boolean current, LocalDate nextWorkDay) {
        this.monday = monday;
        this.from = from;
        this.to = to;
        this.current = current;
        this.nextWorkDay = nextWorkDay;
    }

    /** Whether the week has no work to show. The dashboard then shows a hint instead of empty tables. */
    public abstract boolean isEmpty();

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** Whether this is the current week: the page then hides "← Forrige uge". */
    public boolean isCurrent() {
        return current;
    }

    /** The ISO week number, e.g. 51, for the heading "Uge 51". */
    public int getWeekNumber() {
        return weekOf(monday);
    }

    /** The ISO week-based year, e.g. 2026, which the week number belongs to. */
    public int getYear() {
        return yearOf(monday);
    }

    /** The previous week's number, for "← Forrige uge"; across New Year it is the old year's last week. */
    public int getPreviousWeek() {
        return weekOf(monday.minusWeeks(1));
    }

    public int getPreviousYear() {
        return yearOf(monday.minusWeeks(1));
    }

    /** The next week's number, for "Næste uge →"; after week 52 or 53 it is week 1 of the next year. */
    public int getNextWeek() {
        return weekOf(monday.plusWeeks(1));
    }

    public int getNextYear() {
        return yearOf(monday.plusWeeks(1));
    }

    /** Whether there is a later week with work, for the hint's link. */
    public boolean hasNextWork() {
        return nextWorkDay != null;
    }

    /** The ISO week where the next work starts; only meaningful when {@link #hasNextWork()}. */
    public int getNextWorkWeek() {
        return weekOf(nextWorkDay);
    }

    /** The ISO week-based year where the next work starts; only meaningful when {@link #hasNextWork()}. */
    public int getNextWorkYear() {
        return yearOf(nextWorkDay);
    }

    private static int weekOf(LocalDate day) {
        return day.get(WeekFields.ISO.weekOfWeekBasedYear());
    }

    private static int yearOf(LocalDate day) {
        return day.get(WeekFields.ISO.weekBasedYear());
    }
}