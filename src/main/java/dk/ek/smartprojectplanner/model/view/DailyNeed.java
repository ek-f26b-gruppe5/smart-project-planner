package dk.ek.smartprojectplanner.model.view;

import java.util.Locale;

/**
 * How many hours per working day are needed to reach a deadline (US10), or why there is no number:
 * the deadline has passed with work left, or there is nothing left to do.
 * Built by DailyNeedCalculator when a page is shown; nothing here is saved.
 */
public class DailyNeed {

    /** What the number means. */
    public enum State {
        PER_DAY,        // hours per working day until the deadline
        OVERDUE,        // the deadline has passed, and there is still work left
        NOTHING_LEFT    // nothing left to do (no hours, or everything is "Færdig")
    }

    private static final Locale DANISH = Locale.forLanguageTag("da-DK");

    private final State state;
    private final double hoursPerDay;

    private DailyNeed(State state, double hoursPerDay) {
        this.state = state;
        this.hoursPerDay = hoursPerDay;
    }

    /** Hours per working day until the deadline. */
    public static DailyNeed perDay(double hoursPerDay) {
        return new DailyNeed(State.PER_DAY, hoursPerDay);
    }

    /** The deadline has passed, and there is still work left. */
    public static DailyNeed overdue() {
        return new DailyNeed(State.OVERDUE, 0);
    }

    /** Nothing left to do. */
    public static DailyNeed nothingLeft() {
        return new DailyNeed(State.NOTHING_LEFT, 0);
    }

    public State getState() {
        return state;
    }

    /** The hours per working day; 0 unless the state is PER_DAY. */
    public double getHoursPerDay() {
        return hoursPerDay;
    }

    /** True when the deadline has passed with work left, so the page can show it in red. */
    public boolean isOverdue() {
        return state == State.OVERDUE;
    }

    /**
     * The text the pages show: "3,5 t/dag" (one decimal, Danish decimal comma), "Overskredet" or "–".
     *
     * @return the label
     */
    public String getLabel() {
        return switch (state) {
            case PER_DAY -> String.format(DANISH, "%.1f t/dag", hoursPerDay);
            case OVERDUE -> "Overskredet";
            case NOTHING_LEFT -> "–";
        };
    }
}