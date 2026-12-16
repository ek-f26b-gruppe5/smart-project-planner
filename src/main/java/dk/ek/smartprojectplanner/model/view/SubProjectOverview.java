package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.SubProject;

import java.util.List;

/**
 * A subproject as the project page shows it: the subproject, its tasks, their total hours,
 * the hours not "Færdig" yet, and the hours per day they need (US9, US10).
 * Nothing here is saved; ProjectOverviewService builds it when the page is shown, so the numbers are always up to date.
 */
public class SubProjectOverview {

    private final SubProject subProject;
    private final List<TaskOverview> tasks;
    private final int hours;
    private final int remainingHours;
    private final DailyNeed dailyNeed;

    /**
     * @param subProject     the subproject
     * @param tasks          its tasks (not subtasks; those sit inside each task)
     * @param hours          the sum of the tasks' hours
     * @param remainingHours the sum of the tasks' remaining hours
     * @param dailyNeed      the hours per working day until the subproject's deadline
     */
    public SubProjectOverview(SubProject subProject, List<TaskOverview> tasks, int hours, int remainingHours,
                              DailyNeed dailyNeed) {
        this.subProject = subProject;
        this.tasks = tasks;
        this.hours = hours;
        this.remainingHours = remainingHours;
        this.dailyNeed = dailyNeed;
    }

    public SubProject getSubProject() { return subProject; }
    public List<TaskOverview> getTasks() { return tasks; }
    public int getHours() { return hours; }
    public int getRemainingHours() { return remainingHours; }
    public DailyNeed getDailyNeed() { return dailyNeed; }
}
