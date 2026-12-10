package dk.ek.smartprojectplanner.model;

import java.util.List;

/**
 * A subproject as the project page shows it: the subproject, its tasks, their total hours,
 * and the hours not "Færdig" yet (for the hours per day, US10).
 * Nothing here is saved; it is built when the page is shown, so the hours are always up to date.
 */
public class SubProjectOverview {

    private final SubProject subProject;
    private final List<TaskOverview> tasks;
    private final int hours;
    private final int remainingHours;

    /**
     * @param subProject     the subproject
     * @param tasks          its tasks (not subtasks; those sit inside each task)
     * @param hours          the sum of the tasks' hours
     * @param remainingHours the sum of the tasks' remaining hours
     */
    public SubProjectOverview(SubProject subProject, List<TaskOverview> tasks, int hours, int remainingHours) {
        this.subProject = subProject;
        this.tasks = tasks;
        this.hours = hours;
        this.remainingHours = remainingHours;
    }

    /** As above, with nothing "Færdig" yet: all the hours remain. */
    public SubProjectOverview(SubProject subProject, List<TaskOverview> tasks, int hours) {
        this(subProject, tasks, hours, hours);
    }

    public SubProject getSubProject() { return subProject; }
    public List<TaskOverview> getTasks() { return tasks; }
    public int getHours() { return hours; }
    public int getRemainingHours() { return remainingHours; }
}