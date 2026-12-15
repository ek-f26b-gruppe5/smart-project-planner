package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.Competence;

import java.util.Locale;

/**
 * The hours a competence is needed for in a period, and the hours available for it (US16).
 * Demand counts all open work that requires the competence, assigned or not. Available is the summed
 * capacity of the employees who have it; an employee with two competences counts for both.
 */
public class CompetenceLoad {
    private static final Locale DANISH = Locale.forLanguageTag("da-DK");

    private final Competence competence;
    private final double demand;
    private final double available;

    /**
     * @param competence the competence
     * @param demand     the hours of work that require it in the period
     * @param available  the summed capacity in the period of the employees who have it
     */
    public CompetenceLoad(Competence competence, double demand, double available) {
        this.competence = competence;
        this.demand = demand;
        this.available = available;
    }

    public Competence getCompetence() {
        return competence;
    }

    public double getDemand() {
        return demand;
    }

    public double getAvailable() {
        return available;
    }

    /** The hours missing, or 0 if there are enough. */
    public double getShortfall() {
        return Math.max(0, demand - available);
    }

    /** More demand than available: the row is marked on the page. */
    public boolean isShort() {
        return demand > available;
    }

    /** The demand as the page shows it, e.g. "80,0 t". */
    public String getDemandLabel() {
        return format(demand);
    }

    /** The available hours as the page shows them, e.g. "66,6 t". */
    public String getAvailableLabel() {
        return format(available);
    }

    /** The shortfall as the page shows it, e.g. "13,4 t". */
    public String getShortfallLabel() {
        return format(getShortfall());
    }

    /** One decimal with a Danish decimal comma. */
    private static String format(double hours) {
        return String.format(DANISH, "%.1f t", hours);
    }
}