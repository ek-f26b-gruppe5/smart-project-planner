package dk.ek.smartprojectplanner.model;

import java.time.LocalDate;

/**
 * A piece of open work for the workload (US16): a task without subtasks, or a subtask, that isn't "Færdig",
 * with its subproject's start date. The start date is needed because hours are spread from the subproject's
 * start, as in US10. A task with subtasks is never an OpenTask: its work is counted through its subtasks.
 */
public class OpenTask {
    private final Task task;
    private final LocalDate subProjectStart;

    /**
     * @param task            the task or subtask
     * @param subProjectStart the start date of the subproject it belongs to
     */
    public OpenTask(Task task, LocalDate subProjectStart) {
        this.task = task;
        this.subProjectStart = subProjectStart;
    }

    public Task getTask() {
        return task;
    }

    public LocalDate getSubProjectStart() {
        return subProjectStart;
    }
}