package dk.ek.smartprojectplanner.model;

import java.util.List;

/**
 * A task as the project page shows it: the task, its subtasks and the hours it counts as.
 * Nothing here is saved; it is built when the page is shown, so the hours are always up to date.
 */
public class TaskOverview {

    private final Task task;
    private final List<Task> subtasks;
    private final int hours;

    /**
     * @param task     the task
     * @param subtasks its subtasks; an empty list if it has none
     * @param hours    the sum of the subtasks' hours, or the task's own hours if it has no subtasks
     */
    public TaskOverview(Task task, List<Task> subtasks, int hours) {
        this.task = task;
        this.subtasks = subtasks;
        this.hours = hours;
    }

    public Task getTask() { return task; }
    public List<Task> getSubtasks() { return subtasks; }
    public int getHours() { return hours; }
}
