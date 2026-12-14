package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.DailyNeed;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.ProjectSummary;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectOverview;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.TaskOverview;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import dk.ek.smartprojectplanner.repository.TaskAssignmentRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rules for creating tasks and subtasks with estimated hours, for the hours a task counts as,
 * and for assigning employees to tasks.
 */
@Service
public class TaskService {

    static final int MAX_NAME_LENGTH = 100;          // matches VARCHAR(100)
    static final int MAX_DESCRIPTION_LENGTH = 1000;  // matches VARCHAR(1000)

    static final String SUB_PROJECT_NOT_FOUND = "Delprojektet findes ikke.";
    static final String NAME_REQUIRED = "Giv opgaven et navn.";
    static final String NAME_TOO_LONG = "Navnet må højst være " + MAX_NAME_LENGTH + " tegn.";
    static final String DESCRIPTION_TOO_LONG = "Beskrivelsen må højst være " + MAX_DESCRIPTION_LENGTH + " tegn.";
    static final String HOURS_REQUIRED = "Angiv det estimerede antal timer.";
    static final String HOURS_NEGATIVE = "Timerne kan ikke være negative.";
    static final String DEADLINE_REQUIRED = "Vælg en deadline.";
    static final String DEADLINE_OUTSIDE_SUB_PROJECT = "Deadline skal ligge inden for delprojektets periode.";
    static final String TASK_NOT_FOUND = "Opgaven findes ikke.";
    static final String PARENT_IS_SUBTASK = "En delopgave kan ikke have sine egne delopgaver.";
    static final String DEADLINE_AFTER_PARENT_TASK = "Deadline må ikke ligge efter opgavens deadline.";
    static final String SUBTASK_AFTER_NEW_DEADLINE = "Delopgaven '%s' har en senere deadline. Ret den først.";
    // "Færdig" goes bottom-up: a task is only done when all its subtasks are
    static final String SUBTASKS_NOT_DONE = "Alle delopgaver skal være færdige, før opgaven kan sættes til Færdig.";
    static final String PARENT_DONE_NEW_SUBTASK = "Opgaven er færdig. Sæt den tilbage til I gang, før du tilføjer en delopgave.";
    static final String PARENT_DONE_REOPEN_SUBTASK = "Opgaven er færdig. Sæt den tilbage til I gang, før delopgaven kan åbnes igen.";
    static final String ASSIGNEE_NOT_EMPLOYEE = "Vælg kun medarbejdere fra listen.";

    private final TaskRepository taskRepository;
    private final SubProjectRepository subProjectRepository;
    private final UserService userService;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final DailyNeedCalculator dailyNeedCalculator;

    /**
     * Creates the service with what it needs.
     *
     * @param taskRepository       the SQL for tasks
     * @param subProjectRepository finds the subproject a task belongs to
     * @param userService              owns the "only managers" rule and the list of employees, reused here
     * @param taskAssignmentRepository the SQL for which employees are assigned to which tasks
     * @param dailyNeedCalculator      works out the hours per day until a deadline (US10)
     */
    public TaskService(TaskRepository taskRepository, SubProjectRepository subProjectRepository,
                       UserService userService, TaskAssignmentRepository taskAssignmentRepository,
                       DailyNeedCalculator dailyNeedCalculator) {
        this.taskRepository = taskRepository;
        this.subProjectRepository = subProjectRepository;
        this.userService = userService;
        this.taskAssignmentRepository = taskAssignmentRepository;
        this.dailyNeedCalculator = dailyNeedCalculator;
    }

    /**
     * Checks that the logged-in user may create tasks (only managers).
     * The controller calls this before showing the form.
     *
     * @param role the logged-in user's role; may be null
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the role isn't MANAGER
     */
    public void requireCanCreate(Role role) {
        userService.requireManager(role);
    }

    /**
     * Finds the subproject a new task will belong to, so the form can show its name and period.
     *
     * @param subProjectId the subproject's id
     * @return the subproject
     * @throws NotFoundException if no subproject has that id
     */
    public SubProject getSubProject(int subProjectId) {
        return subProjectRepository.findById(subProjectId)
                .orElseThrow(() -> new NotFoundException(SUB_PROJECT_NOT_FOUND));
    }

    /**
     * Creates a task with estimated hours in a subproject. Only managers may do this.
     * The task is always a task, not a subtask, and always starts as NOT_STARTED.
     *
     * @param creatorRole  the logged-in user's role; checked first
     * @param subProjectId the subproject the task belongs to, from the URL
     * @param form         the values from the form
     * @return the new task's id
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the creator isn't a manager; nothing is checked or saved
     * @throws InvalidInputException if a rule is broken; nothing is saved
     * @throws NotFoundException     if the subproject doesn't exist; nothing is saved
     */
    public int create(Role creatorRole, int subProjectId, Task form) {
        // 0. Only managers may create tasks. Checked first, so nothing else happens if not
        requireCanCreate(creatorRole);

        // 1. clean and validate the input on its own
        Task cleaned = cleanAndValidate(form);

        // 2. the subproject must exist, and the deadline must lie inside its period (both ends included)
        SubProject subProject = getSubProject(subProjectId);
        requireDeadlineInside(subProject, cleaned.getDeadline());

        // 3. save; the subproject id comes from the URL and the parent is always null (subtasks have their own method)
        Task task = new Task(null, subProjectId, null, cleaned.getName(), cleaned.getDescription(),
                cleaned.getHours(), cleaned.getDeadline(), SubProjectStatus.NOT_STARTED);
        task.setCompetenceId(cleaned.getCompetenceId());   // US15, already checked against the list
        return taskRepository.save(task);
    }

    /**
     * Updates a task or subtask. Only managers may do this. The same rules apply as when creating one.
     * A task with subtasks always keeps its stored hours, because its hours are their sum.
     * "Færdig" goes bottom-up: a task can only be set to Færdig when all its subtasks are,
     * and a finished subtask can't be reopened while its task is Færdig.
     *
     * @param editorRole the logged-in user's role; checked first
     * @param id         the task's id, from the URL
     * @param form       the new values from the form
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the user isn't a manager; nothing is saved
     * @throws NotFoundException     if no task has that id; nothing is saved
     * @throws InvalidInputException if a rule is broken; nothing is saved
     */
    public void update(Role editorRole, int id, Task form) {
        // 0. Only managers may update tasks. Checked first, so nothing else happens if not
        requireCanCreate(editorRole);

        // 1. the task must exist
        Task existing = getTask(id);
        List<Task> subtasks = taskRepository.findByParentTaskId(id);

        // 2. a task with subtasks always keeps its stored hours (they are the subtasks' sum),
        //    whatever the form sends; e.g. a hand-made request with hours=99
        if (!subtasks.isEmpty()) {
            form.setHours(existing.getHours());
        }

        // 3. clean and validate the input on its own
        Task cleaned = cleanAndValidate(form);

        // 4. id, subproject and parent never come from the form; status from the form, else the old one
        cleaned.setId(id);
        cleaned.setSubProjectId(existing.getSubProjectId());
        cleaned.setParentTaskId(existing.getParentTaskId());
        cleaned.setStatus(form.getStatus() != null ? form.getStatus() : existing.getStatus());

        // 5. the deadline must lie inside the subproject's period
        requireDeadlineInside(getSubProject(existing.getSubProjectId()), cleaned.getDeadline());

        // 6. a subtask must fit its task; a task must still fit its subtasks
        if (existing.getParentTaskId() != null) {
            Task parent = getTask(existing.getParentTaskId());
            if (cleaned.getDeadline().isAfter(parent.getDeadline())) {
                throw new InvalidInputException(DEADLINE_AFTER_PARENT_TASK);
            }
            // 7a. a finished subtask can't be reopened while its task is "Færdig" (decision log: Færdig bottom-up)
            if (existing.getStatus() == SubProjectStatus.DONE && cleaned.getStatus() != SubProjectStatus.DONE
                    && parent.getStatus() == SubProjectStatus.DONE) {
                throw new InvalidInputException(PARENT_DONE_REOPEN_SUBTASK);
            }
        } else {
            for (Task subtask : subtasks) {
                if (subtask.getDeadline().isAfter(cleaned.getDeadline())) {
                    throw new InvalidInputException(SUBTASK_AFTER_NEW_DEADLINE.formatted(subtask.getName()));
                }
            }
            // 7b. a task can only become "Færdig" when all its subtasks are
            if (existing.getStatus() != SubProjectStatus.DONE && cleaned.getStatus() == SubProjectStatus.DONE
                    && countOpenSubtasks(subtasks) > 0) {
                throw new InvalidInputException(SUBTASKS_NOT_DONE);
            }
        }

        // 8. save
        taskRepository.update(cleaned);
    }

    /**
     * Deletes a task or subtask. Only managers may do this. A task's subtasks and all their assignments
     * are deleted with it by the database (ON DELETE CASCADE).
     *
     * @param editorRole the logged-in user's role; checked first
     * @param id         the task's id, from the URL
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the user isn't a manager; nothing is deleted
     * @throws NotFoundException if no task has that id; nothing is deleted
     */
    public void delete(Role editorRole, int id) {
        // 0. Only managers may delete tasks. Checked first, so nothing else happens if not
        requireCanCreate(editorRole);

        // 1. the task must exist
        getTask(id);

        // 2. delete; the database deletes its subtasks and assignments (ON DELETE CASCADE)
        taskRepository.deleteById(id);
    }

    /**
     * Finds a task or subtask, e.g. the parent a new subtask will belong to.
     *
     * @param taskId the task's id
     * @return the task
     * @throws NotFoundException if no task has that id
     */
    public Task getTask(int taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new NotFoundException(TASK_NOT_FOUND));
    }

    /**
     * Checks that a task may get subtasks: only tasks can, not subtasks (one level, decision in .github#23).
     *
     * @param parent the task that would get the subtask
     * @throws NotFoundException if the task is a subtask, so there is no subtask page for it
     */
    public void requireCanHaveSubtasks(Task parent) {
        if (parent.getParentTaskId() != null) {
            throw new NotFoundException(PARENT_IS_SUBTASK);
        }
    }

    /**
     * Finds the project a task belongs to, through its subproject. Used for links and redirects
     * back to the project page.
     *
     * @param taskId the task's id
     * @return the project's id
     * @throws NotFoundException if the task or its subproject doesn't exist
     */
    public int getProjectIdForTask(int taskId) {
        Task task = getTask(taskId);
        return getSubProject(task.getSubProjectId()).getProjectId();
    }

    /**
     * Finds the subtasks of a task, earliest deadline first.
     *
     * @param task the task
     * @return its subtasks; an empty list if it has none
     */
    public List<Task> getSubtasks(Task task) {
        return taskRepository.findByParentTaskId(task.getId());
    }

    /**
     * The hours a task counts as: the sum of its subtasks' hours if it has subtasks,
     * otherwise its own estimated hours. Computed when read, so it is always up to date.
     *
     * @param task the task
     * @return the effective hours
     */
    public int getEffectiveHours(Task task) {
        return getEffectiveHours(task, getSubtasks(task));
    }

    /**
     * Same rule as {@link #getEffectiveHours(Task)}, for when the subtasks are already fetched.
     *
     * @param task     the task
     * @param subtasks the task's subtasks; an empty list if it has none
     * @return the effective hours
     */
    public int getEffectiveHours(Task task, List<Task> subtasks) {
        if (subtasks.isEmpty()) {
            return task.getHours();
        }
        int sum = 0;
        for (Task subtask : subtasks) {
            sum += subtask.getHours();
        }
        return sum;
    }

    // ---------- US9: total estimated time ----------

    /**
     * Finds the tasks in a subproject, without their subtasks (those belong under each task).
     *
     * @param subProjectId the subproject's id
     * @return the tasks, earliest deadline first; an empty list if there are none
     */
    public List<Task> getTasks(int subProjectId) {
        List<Task> tasks = new ArrayList<>();
        for (Task task : taskRepository.findBySubProjectId(subProjectId)) {
            if (task.getParentTaskId() == null) {
                tasks.add(task);
            }
        }
        return tasks;
    }

    /**
     * Builds a task with its subtasks and the hours it counts as.
     *
     * @param task the task
     * @return the task's overview
     */
    public TaskOverview getTaskOverview(Task task) {
        List<Task> subtasks = getSubtasks(task);
        return new TaskOverview(task, subtasks, getEffectiveHours(task, subtasks), getRemainingHours(task, subtasks));
    }

    /**
     * The hours a task still needs (US10): like {@link #getEffectiveHours(Task, List)}, but "Færdig" work counts as 0.
     * A task with subtasks counts as its subtasks that aren't "Færdig"; its own status doesn't matter,
     * because it can only be "Færdig" when all its subtasks are (decision log).
     *
     * @param task     the task
     * @param subtasks the task's subtasks; an empty list if it has none
     * @return the remaining hours; 0 if everything is "Færdig"
     */
    public int getRemainingHours(Task task, List<Task> subtasks) {
        if (subtasks.isEmpty()) {
            return task.getStatus() == SubProjectStatus.DONE ? 0 : task.getHours();
        }
        int remaining = 0;
        for (Task subtask : subtasks) {
            if (subtask.getStatus() != SubProjectStatus.DONE) {
                remaining = remaining + subtask.getHours();
            }
        }
        return remaining;
    }

    /**
     * Builds every subproject in a project with its tasks and total hours.
     * A subproject's hours are the sum of its tasks' hours, so nothing is stored twice.
     *
     * @param projectId the project's id
     * @return the subprojects, earliest deadline first; an empty list if there are none
     */
    public List<SubProjectOverview> getSubProjectOverviews(int projectId) {
        List<SubProjectOverview> overviews = new ArrayList<>();
        for (SubProject subProject : subProjectRepository.findSubProjectByProjectId(projectId)) {
            List<TaskOverview> tasks = new ArrayList<>();
            int hours = 0;
            int remainingHours = 0;
            for (Task task : getTasks(subProject.getId())) {
                TaskOverview taskOverview = getTaskOverview(task);
                tasks.add(taskOverview);
                hours = hours + taskOverview.getHours();
                remainingHours = remainingHours + taskOverview.getRemainingHours();
            }
            overviews.add(new SubProjectOverview(subProject, tasks, hours, remainingHours));
        }
        return overviews;
    }

    /**
     * The project's total hours: the sum of its subprojects' hours.
     *
     * @param subProjects the project's subprojects, from {@link #getSubProjectOverviews(int)}
     * @return the total hours; 0 if there are no subprojects
     */
    public int getTotalHours(List<SubProjectOverview> subProjects) {
        int total = 0;
        for (SubProjectOverview subProject : subProjects) {
            total = total + subProject.getHours();
        }
        return total;
    }

    /**
     * Counts the subtasks that aren't "Færdig" yet. A task can only be set to Færdig when this is 0 (decision log),
     * so the edit panel shows the number as a hint.
     *
     * @param subtasks a task's subtasks
     * @return how many aren't "Færdig"; 0 if there are none
     */
    public int countOpenSubtasks(List<Task> subtasks) {
        int open = 0;
        for (Task subtask : subtasks) {
            if (subtask.getStatus() != SubProjectStatus.DONE) {
                open++;
            }
        }
        return open;
    }

    /**
     * The project's remaining hours (US10): the sum of its subprojects' hours that aren't "Færdig".
     *
     * @param subProjects the project's subprojects, from {@link #getSubProjectOverviews(int)}
     * @return the remaining hours; 0 if there are none
     */
    public int getRemainingHours(List<SubProjectOverview> subProjects) {
        int remaining = 0;
        for (SubProjectOverview subProject : subProjects) {
            remaining = remaining + subProject.getRemainingHours();
        }
        return remaining;
    }

    /**
     * Each project's numbers for the dashboard: its total hours (US9) and hours per day (US10).
     * Each project's overviews are built once and used for both.
     *
     * @param projects the projects
     * @return a map from project id to its summary
     */
    public Map<Integer, ProjectSummary> getProjectSummaries(List<Project> projects) {
        Map<Integer, ProjectSummary> summaries = new HashMap<>();
        for (Project project : projects) {
            List<SubProjectOverview> subProjects = getSubProjectOverviews(project.getId());
            DailyNeed dailyNeed = dailyNeedCalculator.calculate(getRemainingHours(subProjects),
                    project.getStartDate(), project.getDeadline());
            summaries.put(project.getId(), new ProjectSummary(getTotalHours(subProjects), dailyNeed));
        }
        return summaries;
    }

    // ---------- US10: hours per day on the project page, from the overviews already built (no extra queries) ----------
    // Each level counts its remaining hours from today (or its start date, if later) to its own deadline.

    /**
     * The project's hours per working day until its deadline.
     *
     * @param project     the project
     * @param subProjects its subprojects, from {@link #getSubProjectOverviews(int)}
     * @return the hours per day, "Overskredet" or "–"
     */
    public DailyNeed getProjectDailyNeed(Project project, List<SubProjectOverview> subProjects) {
        return dailyNeedCalculator.calculate(getRemainingHours(subProjects), project.getStartDate(), project.getDeadline());
    }

    /**
     * Each subproject's hours per working day until its deadline.
     *
     * @param subProjects the project's subprojects, from {@link #getSubProjectOverviews(int)}
     * @return the hours per day by subproject id
     */
    public Map<Integer, DailyNeed> getSubProjectDailyNeeds(List<SubProjectOverview> subProjects) {
        Map<Integer, DailyNeed> needs = new HashMap<>();
        for (SubProjectOverview subProject : subProjects) {
            SubProject sp = subProject.getSubProject();
            needs.put(sp.getId(), dailyNeedCalculator.calculate(subProject.getRemainingHours(), sp.getStartDate(), sp.getDeadline()));
        }
        return needs;
    }

    /**
     * Each task's and subtask's hours per working day until its own deadline. They have no start date,
     * so they use their subproject's; a subtask that is "Færdig" has no hours left.
     *
     * @param subProjects the project's subprojects, from {@link #getSubProjectOverviews(int)}
     * @return the hours per day by task id, for tasks and subtasks alike
     */
    public Map<Integer, DailyNeed> getTaskDailyNeeds(List<SubProjectOverview> subProjects) {
        Map<Integer, DailyNeed> needs = new HashMap<>();
        for (SubProjectOverview subProject : subProjects) {
            LocalDate start = subProject.getSubProject().getStartDate();
            for (TaskOverview task : subProject.getTasks()) {
                needs.put(task.getTask().getId(),
                        dailyNeedCalculator.calculate(task.getRemainingHours(), start, task.getTask().getDeadline()));
                for (Task subtask : task.getSubtasks()) {
                    // a subtask has no subtasks of its own, so the same rule as for a task without subtasks applies
                    int remaining = getRemainingHours(subtask, List.of());
                    needs.put(subtask.getId(), dailyNeedCalculator.calculate(remaining, start, subtask.getDeadline()));
                }
            }
        }
        return needs;
    }

    // ---------- US13: assign employees to tasks ----------

    /**
     * Lists the employees a manager can assign to a task. Only managers may see it.
     *
     * @param role the logged-in user's role; may be null
     * @return the employees with their competences (US15), sorted by name
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the role isn't MANAGER
     */
    public List<EmployeeSummary> getAssignableEmployees(Role role) {
        requireCanCreate(role);
        List<EmployeeSummary> employees = userService.getAssignableEmployees();
        userService.addCompetences(employees);   // US15: so the Tildel page can warn, in one query
        return employees;
    }

    /**
     * Finds who is assigned to one task or subtask, e.g. to tick their boxes on the assignment form.
     *
     * @param taskId the task's id
     * @return the assignees, sorted by name; an empty list if nobody is assigned
     */
    public List<EmployeeSummary> getAssignees(int taskId) {
        return taskAssignmentRepository.findAssignees(List.of(taskId)).getOrDefault(taskId, List.of());
    }

    /**
     * Finds the assignees of every task and subtask on the project page, in one query.
     *
     * @param subProjects the project's subprojects, from {@link #getSubProjectOverviews(int)}
     * @return each task's assignees by task id, with their competences (US15); a task with no assignees is not in the map
     */
    public Map<Integer, List<EmployeeSummary>> getAssigneesByTaskId(List<SubProjectOverview> subProjects) {
        List<Integer> taskIds = new ArrayList<>();
        for (Task task : allTasks(subProjects)) {
            taskIds.add(task.getId());
        }
        Map<Integer, List<EmployeeSummary>> assignees = taskAssignmentRepository.findAssignees(taskIds);

        // US15: the assignees' competences, for the warnings; one query for the whole page
        List<EmployeeSummary> everyone = new ArrayList<>();
        for (List<EmployeeSummary> taskAssignees : assignees.values()) {
            everyone.addAll(taskAssignees);
        }
        userService.addCompetences(everyone);
        return assignees;
    }

    /**
     * Sets who is assigned to a task or subtask: the chosen employees replace the ones assigned before.
     * Only managers may do this. Runs in one transaction, so the old assignees are never removed
     * without the new ones being saved.
     *
     * @param role    the logged-in user's role; checked first
     * @param taskId  the task or subtask, from the URL
     * @param userIds the chosen employees' ids; null or empty removes everyone
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the role isn't MANAGER; nothing is checked or saved
     * @throws NotFoundException     if the task doesn't exist; nothing is saved
     * @throws InvalidInputException if an id isn't an employee; nothing is saved
     */
    @Transactional
    public void assignEmployees(Role role, int taskId, List<Integer> userIds) {
        // 0. Only managers may assign. Checked first, so nothing else happens if not
        requireCanCreate(role);

        // 1. the task or subtask must exist
        getTask(taskId);

        // 2. clean: no selection means nobody; skip empty entries and duplicates, keep the order
        Set<Integer> cleanedIds = new LinkedHashSet<>();
        if (userIds != null) {
            for (Integer userId : userIds) {
                if (userId != null) {
                    cleanedIds.add(userId);
                }
            }
        }

        // 3. every id must be an employee from the list the form shows (not a manager, not an unknown id)
        Set<Integer> employeeIds = new HashSet<>();
        for (EmployeeSummary employee : userService.getAssignableEmployees()) {
            employeeIds.add(employee.getId());
        }
        if (!employeeIds.containsAll(cleanedIds)) {
            throw new InvalidInputException(ASSIGNEE_NOT_EMPLOYEE);
        }

        // 4. save: replace the old assignees with the new ones
        taskAssignmentRepository.replaceAssignees(taskId, new ArrayList<>(cleanedIds));
    }

    /**
     * Creates a subtask with estimated hours under a task. Only managers may do this.
     * The subtask gets its parent's subproject and always starts as NOT_STARTED.
     *
     * @param creatorRole  the logged-in user's role; checked first
     * @param parentTaskId the task the subtask belongs to, from the URL
     * @param form         the values from the form
     * @return the new subtask's id
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the creator isn't a manager; nothing is checked or saved
     * @throws InvalidInputException if a rule is broken; nothing is saved
     * @throws NotFoundException     if the parent task doesn't exist or is a subtask; nothing is saved
     */
    public int createSubtask(Role creatorRole, int parentTaskId, Task form) {
        // 0. Only managers may create subtasks. Checked first, so nothing else happens if not
        requireCanCreate(creatorRole);

        // 1. clean and validate the input on its own
        Task cleaned = cleanAndValidate(form);

        // 2. the parent must exist and be a task: only one level of subtasks (decision in .github#23)
        Task parent = getTask(parentTaskId);
        requireCanHaveSubtasks(parent);

        // 2b. no new subtask under a task that is "Færdig": it would be done with unfinished work under it
        if (parent.getStatus() == SubProjectStatus.DONE) {
            throw new InvalidInputException(PARENT_DONE_NEW_SUBTASK);
        }

        // 3. the deadline must lie inside the subproject's period and not after the parent's deadline
        SubProject subProject = getSubProject(parent.getSubProjectId());
        requireDeadlineInside(subProject, cleaned.getDeadline());
        if (cleaned.getDeadline().isAfter(parent.getDeadline())) {
            throw new InvalidInputException(DEADLINE_AFTER_PARENT_TASK);
        }

        // 4. save; subproject and parent come from the parent task, never from the form
        Task subtask = new Task(null, parent.getSubProjectId(), parent.getId(), cleaned.getName(),
                cleaned.getDescription(), cleaned.getHours(), cleaned.getDeadline(), SubProjectStatus.NOT_STARTED);
        subtask.setCompetenceId(cleaned.getCompetenceId());   // US15, already checked against the list
        return taskRepository.save(subtask);
    }

    // ---------- US15: the competence a task requires ----------

    /**
     * Whether an employee lacks the competence a task requires. A task that requires none is never lacking.
     * Assigning someone who lacks it is allowed; the pages only warn (US15).
     *
     * @param task     the task or subtask
     * @param employee the employee, with competences from {@link UserService#addCompetences(List)}
     * @return true if the task requires a competence the employee doesn't have
     */
    public boolean lacksCompetence(Task task, EmployeeSummary employee) {
        Integer required = task.getCompetenceId();
        if (required == null) {
            return false;
        }
        for (Competence competence : employee.getCompetences()) {
            if (required.equals(competence.getId())) {
                return false;
            }
        }
        return true;
    }

    /**
     * The employees who lack a task's competence, e.g. to warn next to their names on the Tildel page.
     *
     * @param task      the task or subtask
     * @param employees the employees, with their competences
     * @return their ids; empty if the task requires none or everyone has it
     */
    public Set<Integer> findLackingCompetence(Task task, List<EmployeeSummary> employees) {
        Set<Integer> lacking = new HashSet<>();
        for (EmployeeSummary employee : employees) {
            if (lacksCompetence(task, employee)) {
                lacking.add(employee.getId());
            }
        }
        return lacking;
    }

    /**
     * For the project page: for each task and subtask, which of its assignees lack its competence.
     *
     * @param subProjects       the project's subprojects, from {@link #getSubProjectOverviews(int)}
     * @param assigneesByTaskId the assignees, from {@link #getAssigneesByTaskId(List)}
     * @return the ids of the assignees lacking it, by task id; a task where nobody lacks it is not in the map
     */
    public Map<Integer, Set<Integer>> findLackingCompetenceByTaskId(List<SubProjectOverview> subProjects,
                                                                    Map<Integer, List<EmployeeSummary>> assigneesByTaskId) {
        Map<Integer, Set<Integer>> lackingByTaskId = new HashMap<>();
        for (Task task : allTasks(subProjects)) {
            Set<Integer> lacking = findLackingCompetence(task, assigneesByTaskId.getOrDefault(task.getId(), List.of()));
            if (!lacking.isEmpty()) {
                lackingByTaskId.put(task.getId(), lacking);
            }
        }
        return lackingByTaskId;
    }

    /** Every task and subtask on a project page, tasks before their subtasks. */
    private List<Task> allTasks(List<SubProjectOverview> subProjects) {
        List<Task> tasks = new ArrayList<>();
        for (SubProjectOverview subProject : subProjects) {
            for (TaskOverview task : subProject.getTasks()) {
                tasks.add(task.getTask());
                tasks.addAll(task.getSubtasks());
            }
        }
        return tasks;
    }

    /**
     * The rules a task and a subtask share: trims name and description, checks them, hours, deadline
     * and the required competence (US15).
     *
     * @param form the values from the form
     * @return a task with the cleaned values; an empty description becomes null
     * @throws InvalidInputException if a rule is broken
     */
    private Task cleanAndValidate(Task form) {
        String name = form.getName() == null ? "" : form.getName().trim();
        String description = form.getDescription() == null ? "" : form.getDescription().trim();

        if (name.isEmpty()) throw new InvalidInputException(NAME_REQUIRED);
        if (name.length() > MAX_NAME_LENGTH) throw new InvalidInputException(NAME_TOO_LONG);
        if (description.length() > MAX_DESCRIPTION_LENGTH) throw new InvalidInputException(DESCRIPTION_TOO_LONG);
        if (form.getHours() == null) throw new InvalidInputException(HOURS_REQUIRED);
        if (form.getHours() < 0) throw new InvalidInputException(HOURS_NEGATIVE);
        if (form.getDeadline() == null) throw new InvalidInputException(DEADLINE_REQUIRED);

        // US15: the required competence is optional, but must be in the shared list (the check from US14)
        userService.requireCompetenceInList(form.getCompetenceId());

        Task cleaned = new Task();
        cleaned.setName(name);
        cleaned.setDescription(description.isEmpty() ? null : description);
        cleaned.setHours(form.getHours());
        cleaned.setDeadline(form.getDeadline());
        cleaned.setCompetenceId(form.getCompetenceId());   // null = requires none; update saves it as it is
        return cleaned;
    }

    /**
     * Checks that a deadline lies inside the subproject's period, both ends included.
     *
     * @param subProject the subproject the task belongs to
     * @param deadline   the task's deadline
     * @throws InvalidInputException if the deadline is before the start or after the subproject's deadline
     */
    private void requireDeadlineInside(SubProject subProject, LocalDate deadline) {
        if (deadline.isBefore(subProject.getStartDate()) || deadline.isAfter(subProject.getDeadline())) {
            throw new InvalidInputException(DEADLINE_OUTSIDE_SUB_PROJECT);
        }
    }
}