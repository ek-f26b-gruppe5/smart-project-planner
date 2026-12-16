package dk.ek.smartprojectplanner.model;

import java.time.LocalDate;

/**
 * A piece of open work for the workload (US16): a task without subtasks, or a subtask, that isn't "Færdig",
 * with its subproject's start date. The start date is needed because hours are spread from the subproject's
 * start, as in US10. A task with subtasks is never an OpenTask: its work is counted through its subtasks.
 * The project and the competence's name are for the employee's "Min uge", read in the same query.
 */
public class OpenTask {
    private final Task task;
    private final LocalDate subProjectStart;
    private final int projectId;
    private final String projectName;
    private final String competenceName;

    /**
     * @param task            the task or subtask
     * @param subProjectStart the start date of the subproject it belongs to
     * @param projectId       the project it belongs to, for the link to the project page
     * @param projectName     the project's name
     * @param competenceName  the name of the competence it requires, or null if none
     */
    public OpenTask(Task task, LocalDate subProjectStart, int projectId, String projectName, String competenceName) {
        this.task = task;
        this.subProjectStart = subProjectStart;
        this.projectId = projectId;
        this.projectName = projectName;
        this.competenceName = competenceName;
    }

    /**
     * Open work without project or competence details, where only the hours matter (e.g. in tests).
     *
     * @param task            the task or subtask
     * @param subProjectStart the start date of the subproject it belongs to
     */
    public OpenTask(Task task, LocalDate subProjectStart) {
        this(task, subProjectStart, 0, null, null);
    }

    public Task getTask() {
        return task;
    }

    public LocalDate getSubProjectStart() {
        return subProjectStart;
    }

    public int getProjectId() {
        return projectId;
    }

    public String getProjectName() {
        return projectName;
    }

    /** The required competence's name, or null if the task requires none. */
    public String getCompetenceName() {
        return competenceName;
    }
}