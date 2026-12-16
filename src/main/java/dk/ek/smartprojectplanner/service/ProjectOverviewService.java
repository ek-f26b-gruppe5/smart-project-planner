package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.model.view.ProjectOverview;
import dk.ek.smartprojectplanner.model.view.SubProjectOverview;
import dk.ek.smartprojectplanner.model.view.TaskOverview;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the read-only overview of a project for the project page and the dashboard: the tree of subprojects,
 * tasks and subtasks, with each level's hours (US9), remaining hours and hours per day (US10).
 * The rules live here: a task with subtasks counts as their sum, and "Færdig" work counts as 0 remaining.
 * Two queries per project: its subprojects, and all its tasks and subtasks at once (F10).
 */
@Service
public class ProjectOverviewService {

    private final SubProjectRepository subProjectRepository;
    private final TaskRepository taskRepository;
    private final DailyNeedCalculator dailyNeedCalculator;

    /**
     * Creates the service with what it needs.
     *
     * @param subProjectRepository finds a project's subprojects
     * @param taskRepository       finds all of a project's tasks and subtasks in one query
     * @param dailyNeedCalculator  works out the hours per day until a deadline (US10)
     */
    public ProjectOverviewService(SubProjectRepository subProjectRepository, TaskRepository taskRepository,
                                  DailyNeedCalculator dailyNeedCalculator) {
        this.subProjectRepository = subProjectRepository;
        this.taskRepository = taskRepository;
        this.dailyNeedCalculator = dailyNeedCalculator;
    }

    /**
     * Builds the overview of one project.
     *
     * @param project the project
     * @return the project with its subprojects, tasks and subtasks, and each level's numbers
     */
    public ProjectOverview getProjectOverview(Project project) {
        // 1. all tasks and subtasks in one query, grouped by subproject (tasks) and by parent task (subtasks)
        Map<Integer, List<Task>> tasksBySubProject = new HashMap<>();
        Map<Integer, List<Task>> subtasksByParent = new HashMap<>();
        for (Task task : taskRepository.findByProjectId(project.getId())) {
            if (task.getParentTaskId() == null) {
                tasksBySubProject.computeIfAbsent(task.getSubProjectId(), id -> new ArrayList<>()).add(task);
            } else {
                subtasksByParent.computeIfAbsent(task.getParentTaskId(), id -> new ArrayList<>()).add(task);
            }
        }

        // 2. the subprojects, each with its tasks
        List<SubProjectOverview> subProjects = new ArrayList<>();
        int hours = 0;
        int remainingHours = 0;
        for (SubProject subProject : subProjectRepository.findByProjectId(project.getId())) {
            SubProjectOverview overview = buildSubProject(subProject,
                    tasksBySubProject.getOrDefault(subProject.getId(), List.of()), subtasksByParent);
            subProjects.add(overview);
            hours += overview.getHours();
            remainingHours += overview.getRemainingHours();
        }
        return new ProjectOverview(project, subProjects, hours, remainingHours,
                dailyNeedCalculator.calculate(remainingHours, project.getStartDate(), project.getDeadline()));
    }

    /**
     * Builds the overviews for the dashboard, one per project, in the same order.
     *
     * @param projects the projects to show
     * @return one overview per project
     */
    public List<ProjectOverview> getProjectOverviews(List<Project> projects) {
        List<ProjectOverview> overviews = new ArrayList<>();
        for (Project project : projects) {
            overviews.add(getProjectOverview(project));
        }
        return overviews;
    }

    /** A subproject with its tasks; its numbers are the sum of the tasks'. */
    private SubProjectOverview buildSubProject(SubProject subProject, List<Task> tasks,
                                               Map<Integer, List<Task>> subtasksByParent) {
        List<TaskOverview> taskOverviews = new ArrayList<>();
        int hours = 0;
        int remainingHours = 0;
        for (Task task : tasks) {
            TaskOverview overview = buildTask(task, subtasksByParent.getOrDefault(task.getId(), List.of()),
                    subProject.getStartDate());
            taskOverviews.add(overview);
            hours += overview.getHours();
            remainingHours += overview.getRemainingHours();
        }
        return new SubProjectOverview(subProject, taskOverviews, hours, remainingHours,
                dailyNeedCalculator.calculate(remainingHours, subProject.getStartDate(), subProject.getDeadline()));
    }

    /**
     * A task with its subtasks. A task with subtasks counts as their sum (US9); one without counts its own hours.
     * Every level counts from the subproject's start (or today, if later) to its own deadline (US10).
     */
    private TaskOverview buildTask(Task task, List<Task> subtasks, LocalDate subProjectStart) {
        if (subtasks.isEmpty()) {
            return leaf(task, subProjectStart);
        }
        List<TaskOverview> subtaskOverviews = new ArrayList<>();
        int hours = 0;
        int remainingHours = 0;
        for (Task subtask : subtasks) {
            TaskOverview overview = leaf(subtask, subProjectStart);
            subtaskOverviews.add(overview);
            hours += overview.getHours();
            remainingHours += overview.getRemainingHours();
        }
        return new TaskOverview(task, subtaskOverviews, hours, remainingHours,
                dailyNeedCalculator.calculate(remainingHours, subProjectStart, task.getDeadline()));
    }

    /** A subtask, or a task without subtasks: its own hours, and nothing remaining once it is "Færdig". */
    private TaskOverview leaf(Task task, LocalDate subProjectStart) {
        int remainingHours = task.getStatus() == WorkStatus.DONE ? 0 : task.getHours();
        return new TaskOverview(task, List.of(), task.getHours(), remainingHours,
                dailyNeedCalculator.calculate(remainingHours, subProjectStart, task.getDeadline()));
    }
}
