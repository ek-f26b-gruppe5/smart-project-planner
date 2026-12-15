package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.User;

import java.util.Locale;

/**
 * One employee's workload in a period (US16): the hours of their open work that fall in it,
 * and the capacity they have in it. Over capacity means more hours than capacity.
 */
public class EmployeeLoad {
    private static final Locale DANISH = Locale.forLanguageTag("da-DK");

    private final User employee;
    private final double hours;
    private final double capacity;

    /**
     * @param employee the employee, for the name on the dashboard
     * @param hours    the hours in the period, shared tasks split between their assignees
     * @param capacity the hours the employee can work in the period
     */
    public EmployeeLoad(User employee, double hours, double capacity) {
        this.employee = employee;
        this.hours = hours;
        this.capacity = capacity;
    }

    public User getEmployee() {
        return employee;
    }

    public double getHours() {
        return hours;
    }

    public double getCapacity() {
        return capacity;
    }

    /** The hours left this week, for suggesting who could help on a task; 0 if over capacity. */
    public double getFreeHours() {
        return Math.max(0, capacity - hours);
    }

    /** The free hours as the dashboard shows them, e.g. "32,6 t fri". */
    public String getFreeLabel() {
        return String.format(DANISH, "%.1f t fri", getFreeHours());
    }

    /** More hours than capacity: the row is marked on the page. */
    public boolean isOverCapacity() {
        return hours > capacity;
    }

    /**
     * How full the employee is, for sorting the most loaded first: hours ÷ capacity.
     * With no capacity (0 hours a week), any work counts as fuller than anyone else.
     *
     * @return e.g. 1.35 for 50 of 37 hours; 0 with nothing to do
     */
    public double getUtilisation() {
        if (capacity > 0) {
            return hours / capacity;
        }
        return hours > 0 ? Double.MAX_VALUE : 0;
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