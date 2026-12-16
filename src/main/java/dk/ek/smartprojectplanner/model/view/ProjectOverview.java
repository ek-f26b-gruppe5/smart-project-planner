package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.Project;

import java.util.List;
import java.util.Optional;

/**
 * A project with everything the project page and the dashboard show: its subprojects, tasks and subtasks,
 * the total hours, the hours not "Færdig" yet, and the hours per day they need (US9, US10).
 * Nothing here is saved; ProjectOverviewService builds it when the page is shown.
 */
public class ProjectOverview {

    private final Project project;
    private final List<SubProjectOverview> subProjects;
    private final int hours;
    private final int remainingHours;
    private final DailyNeed dailyNeed;

    /**
     * Where a task sits in the tree: the task, its parent task (only for a subtask) and its subproject.
     *
     * @param task       the task or subtask
     * @param parent     the task a subtask belongs to; null for a task
     * @param subProject the subproject it belongs to
     */
    public record TaskLocation(TaskOverview task, TaskOverview parent, SubProjectOverview subProject) {
    }

    /**
     * @param project        the project
     * @param subProjects    its subprojects, each with its tasks
     * @param hours          the sum of the subprojects' hours
     * @param remainingHours the sum of the subprojects' remaining hours
     * @param dailyNeed      the hours per working day until the project's deadline
     */
    public ProjectOverview(Project project, List<SubProjectOverview> subProjects, int hours, int remainingHours,
                           DailyNeed dailyNeed) {
        this.project = project;
        this.subProjects = subProjects;
        this.hours = hours;
        this.remainingHours = remainingHours;
        this.dailyNeed = dailyNeed;
    }

    public Project getProject() { return project; }
    public List<SubProjectOverview> getSubProjects() { return subProjects; }
    public int getHours() { return hours; }
    public int getRemainingHours() { return remainingHours; }
    public DailyNeed getDailyNeed() { return dailyNeed; }

    /**
     * How much of the project is "Færdig", for the dashboard's progress bar (F4): the finished hours
     * as a share of all hours, rounded to whole percent.
     *
     * @return 0–100; 0 for a project without hours
     */
    public int getDonePercent() {
        if (hours == 0) {
            return 0;
        }
        return (int) Math.round((hours - remainingHours) * 100.0 / hours);
    }

    /**
     * Finds a subproject on this project.
     *
     * @param subProjectId the subproject's id
     * @return the subproject, or empty if it isn't on this project
     */
    public Optional<SubProjectOverview> findSubProject(int subProjectId) {
        for (SubProjectOverview subProject : subProjects) {
            if (subProject.getSubProject().getId() == subProjectId) {
                return Optional.of(subProject);
            }
        }
        return Optional.empty();
    }

    /**
     * Finds a task or subtask on this project, with its parent task and subproject.
     *
     * @param taskId the task's or subtask's id
     * @return where it sits, or empty if it isn't on this project
     */
    public Optional<TaskLocation> findTask(int taskId) {
        for (SubProjectOverview subProject : subProjects) {
            for (TaskOverview task : subProject.getTasks()) {
                if (task.getTask().getId() == taskId) {
                    return Optional.of(new TaskLocation(task, null, subProject));
                }
                for (TaskOverview subtask : task.getSubtasks()) {
                    if (subtask.getTask().getId() == taskId) {
                        return Optional.of(new TaskLocation(subtask, task, subProject));
                    }
                }
            }
        }
        return Optional.empty();
    }
}
