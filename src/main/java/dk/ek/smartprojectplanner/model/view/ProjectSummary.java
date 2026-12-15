package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.DailyNeed;

/**
 * One project's numbers on the dashboard: its total estimated hours (US9) and hours per day (US10).
 * Built when the page is shown; nothing here is saved.
 */
public class ProjectSummary {

    private final int hours;
    private final DailyNeed dailyNeed;

    /**
     * @param hours     the project's total estimated hours
     * @param dailyNeed the hours per working day needed to reach its deadline
     */
    public ProjectSummary(int hours, DailyNeed dailyNeed) {
        this.hours = hours;
        this.dailyNeed = dailyNeed;
    }

    public int getHours() { return hours; }
    public DailyNeed getDailyNeed() { return dailyNeed; }
}