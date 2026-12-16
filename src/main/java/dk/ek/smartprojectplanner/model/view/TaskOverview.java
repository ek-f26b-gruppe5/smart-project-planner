package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.WorkStatus;

import java.util.List;

/**
 * A task or subtask as the project page shows it: the task, its subtasks, the hours it counts as,
 * the hours not "Færdig" yet, and the hours per day they need (US9, US10).
 * Nothing here is saved; ProjectOverviewService builds it when the page is shown, so the numbers are always up to date.
 */
public class TaskOverview {

    private final Task task;
    private final List<TaskOverview> subtasks;
    private final int hours;
    private final int remainingHours;
    private final DailyNeed dailyNeed;

    /**
     * @param task           the task or subtask
     * @param subtasks       its subtasks; an empty list for a subtask or a task without subtasks
     * @param hours          the sum of the subtasks' hours, or its own hours if it has no subtasks
     * @param remainingHours the same, counting only what isn't "Færdig"
     * @param dailyNeed      the hours per working day until its deadline
     */
    public TaskOverview(Task task, List<TaskOverview> subtasks, int hours, int remainingHours, DailyNeed dailyNeed) {
        this.task = task;
        this.subtasks = subtasks;
        this.hours = hours;
        this.remainingHours = remainingHours;
        this.dailyNeed = dailyNeed;
    }

    public Task getTask() { return task; }
    public List<TaskOverview> getSubtasks() { return subtasks; }
    public int getHours() { return hours; }
    public int getRemainingHours() { return remainingHours; }
    public DailyNeed getDailyNeed() { return dailyNeed; }

    /**
     * The subtasks not "Færdig" yet, for the edit panel: a task can only be set to "Færdig" when this is 0.
     *
     * @return the number of open subtasks; 0 for a subtask
     */
    public int getOpenSubtaskCount() {
        int open = 0;
        for (TaskOverview subtask : subtasks) {
            if (subtask.getTask().getStatus() != WorkStatus.DONE) {
                open++;
            }
        }
        return open;
    }
}
