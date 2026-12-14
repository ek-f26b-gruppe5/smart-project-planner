package dk.ek.smartprojectplanner.model;

import java.util.Locale;

/**
 * One employee's workload in a period (US16): the hours of their open work that fall in it,
 * and the capacity they have in it. Over capacity means more hours than capacity.
 */
public class EmployeeLoad {
    private static final Locale DANISH = Locale.forLanguageTag("da-DK");

    private final double hours;
    private final double capacity;

    /**
     * @param hours    the hours in the period, shared tasks split between their assignees
     * @param capacity the hours the employee can work in the period
     */
    public EmployeeLoad(double hours, double capacity) {
        this.hours = hours;
        this.capacity = capacity;
    }

    public double getHours() {
        return hours;
    }

    public double getCapacity() {
        return capacity;
    }

    /** More hours than capacity: the row is marked on the page. */
    public boolean isOverCapacity() {
        return hours > capacity;
    }

    /**
     * The text the page shows, with one decimal and a Danish decimal comma.
     *
     * @return e.g. "12,5 / 22,2 t"
     */
    public String getLabel() {
        return String.format(DANISH, "%.1f / %.1f t", hours, capacity);
    }
}