package dk.ek.smartprojectplanner.model;

import java.util.List;

/**
 * A task as the project page shows it: the task, its subtasks, the hours it counts as,
 * and the hours not "Færdig" yet (for the hours per day, US10).
 * Nothing here is saved; it is built when the page is shown, so the hours are always up to date.
 */
public class TaskOverview {

    private final Task task;
    private final List<Task> subtasks;
    private final int hours;
    private final int remainingHours;

    /**
     * @param task           the task
     * @param subtasks       its subtasks; an empty list if it has none
     * @param hours          the sum of the subtasks' hours, or the task's own hours if it has no subtasks
     * @param remainingHours the same, counting only what isn't "Færdig"
     */
    public TaskOverview(Task task, List<Task> subtasks, int hours, int remainingHours) {
        this.task = task;
        this.subtasks = subtasks;
        this.hours = hours;
        this.remainingHours = remainingHours;
    }

    /** As above, with nothing "Færdig" yet: all the hours remain. */
    public TaskOverview(Task task, List<Task> subtasks, int hours) {
        this(task, subtasks, hours, hours);
    }

    public Task getTask() { return task; }
    public List<Task> getSubtasks() { return subtasks; }
    public int getHours() { return hours; }
    public int getRemainingHours() { return remainingHours; }
}