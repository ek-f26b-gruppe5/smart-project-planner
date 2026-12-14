package dk.ek.smartprojectplanner.controller;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.DeletePreview;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProjectOverview;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.TaskOverview;
import dk.ek.smartprojectplanner.service.ProjectService;
import dk.ek.smartprojectplanner.service.TaskService;
import dk.ek.smartprojectplanner.service.UserService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;

/**
 * Handles the web requests for the project list, the project page, and for creating and updating a project.
 * The rules live in ProjectService, so this class only connects the web to the service.
 */
@Controller
public class ProjectController {

    // ---------- Placeholders: change when the endpoint decision is made ----------
    static final String LIST_PATH = "/projects";
    static final String DETAIL_PATH = "/projects/{id}";
    static final String NEW_PATH = "/projects/new";
    static final String CREATE_PATH = "/projects";
    static final String UPDATE_PATH = "/projects/{id}/update";
    static final String DELETE_PATH = "/projects/{id}/delete";
    static final String LIST_VIEW = "projects/list";
    static final String DETAIL_VIEW = "projects/detail";
    static final String FORM_VIEW = "projects/form";
    // -------------------------------------------------------------------------------

    // Model and flash names the templates read. "error" and "flash" match login.html and layout.html
    static final String PROJECT = "project";
    static final String PROJECTS = "projects";
    static final String SUB_PROJECTS = "subProjects";
    static final String TOTAL_HOURS = "totalHours";
    static final String ASSIGNEES = "assignees";   // task id → assigned employees, for every task and subtask
    // US10: hours per working day until each deadline
    static final String PROJECT_DAILY_NEED = "projectDailyNeed";
    static final String SUB_PROJECT_DAILY_NEEDS = "subProjectDailyNeeds";   // subproject id → hours per day
    static final String TASK_DAILY_NEEDS = "taskDailyNeeds";                // task id → hours per day, tasks and subtasks
    // US15: the competence list (chips and the edit panel's select) and who lacks a task's competence. Managers only
    static final String COMPETENCES = "competences";
    static final String LACKING_COMPETENCE = "lackingCompetence";       // task id → ids of assignees who lack it

    // US7 edit panels (UI only): what the open panel shows. At most one is in the model
    static final String EDIT_PROJECT = "editProject";
    static final String EDIT_SUB_PROJECT = "editSubProject";
    static final String EDIT_TASK = "editTask";
    static final String EDIT_TASK_SUB_PROJECT = "editTaskSubProject";   // for the deadline's period
    static final String EDIT_TASK_PARENT = "editTaskParent";            // null unless the task is a subtask
    static final String EDIT_TASK_SUM_HOURS = "editTaskSumHours";       // the subtasks' sum; null unless the task has subtasks
    static final String EDIT_TASK_OPEN_SUBTASKS = "editTaskOpenSubtasks"; // subtasks not "Færdig" yet; 0 for a subtask
    static final String STATUSES = "statuses";

    // US8 delete dialog: what disappears if the manager confirms
    static final String TO_DELETE = "toDelete";
    static final String ERROR = "error";
    static final String FLASH = "flash";

    static final String CREATED = "Projektet er oprettet.";
    static final String UPDATED = "Projektet er opdateret.";
    static final String DELETED = "Projektet er slettet.";
    static final String INVALID_DATE = "Datoen kunne ikke læses. Vælg den i kalenderen.";
    static final String SUB_PROJECT_NOT_ON_PROJECT = "Delprojektet findes ikke på dette projekt.";
    static final String TASK_NOT_ON_PROJECT = "Opgaven findes ikke på dette projekt.";

    private final ProjectService projectService;
    private final TaskService taskService;
    private final UserService userService;

    /**
     * Creates the controller with the services it needs.
     *
     * @param projectService the service that creates, finds and lists projects
     * @param taskService    builds the subprojects with their tasks and hours (for the project page)
     * @param userService    owns the competence list (US15), reused here
     */
    public ProjectController(ProjectService projectService, TaskService taskService, UserService userService) {
        this.projectService = projectService;
        this.taskService = taskService;
        this.userService = userService;
    }

    /**
     * Shows the logged-in user's projects: a manager's own projects, an employee's the ones they have tasks in.
     *
     * @param userId   the logged-in user's id, from the session
     * @param userRole the logged-in user's role, from the session
     * @param model    gets the list of projects
     * @return the list template
     */
    @GetMapping(LIST_PATH)
    public String list(@SessionAttribute("userId") int userId,
                       @SessionAttribute(name = "userRole", required = false) Role userRole,
                       Model model) {
        model.addAttribute(PROJECTS, userRole == Role.EMPLOYEE
                ? projectService.getAssignedProjects(userId)
                : projectService.getProjects(userId));
        return LIST_VIEW;
    }

    /**
     * Shows one project's page: its name, period and description, and its subprojects.
     * An unknown id gives the 404 page, because the service throws NotFoundException.
     * A manager can open an edit panel (US7) with one of the edit parameters,
     * and a delete dialog (US8) with one of the delete parameters.
     *
     * @param id               the project's id, from the URL
     * @param editProject      true opens the panel for the project
     * @param editSubProject   the id of a subproject on this project to open the panel for, or null
     * @param editTask         the id of a task or subtask on this project to open the panel for, or null
     * @param deleteProject    true opens the delete dialog for the project
     * @param deleteSubProject the id of a subproject on this project to open the delete dialog for, or null
     * @param deleteTask       the id of a task or subtask on this project to open the delete dialog for, or null
     * @param userRole         the logged-in user's role from the session; only managers may open a panel or dialog
     * @param model            gets the project, its subprojects with tasks, hours and assignees, the competences
     *                         and warnings for a manager (US15), and what is open
     * @return the project page template
     */
    @GetMapping(DETAIL_PATH)
    public String detail(@PathVariable int id,
                         @RequestParam(required = false) Boolean editProject,
                         @RequestParam(required = false) Integer editSubProject,
                         @RequestParam(required = false) Integer editTask,
                         @RequestParam(required = false) Boolean deleteProject,
                         @RequestParam(required = false) Integer deleteSubProject,
                         @RequestParam(required = false) Integer deleteTask,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         Model model) {
        Project project = projectService.getProject(id);   // first, so an unknown id gives 404
        model.addAttribute(PROJECT, project);
        List<SubProjectOverview> subProjects = taskService.getSubProjectOverviews(id);
        model.addAttribute(SUB_PROJECTS, subProjects);
        model.addAttribute(TOTAL_HOURS, taskService.getTotalHours(subProjects));
        Map<Integer, List<EmployeeSummary>> assignees = taskService.getAssigneesByTaskId(subProjects);
        model.addAttribute(ASSIGNEES, assignees);
        model.addAttribute(PROJECT_DAILY_NEED, taskService.getProjectDailyNeed(project, subProjects));
        model.addAttribute(SUB_PROJECT_DAILY_NEEDS, taskService.getSubProjectDailyNeeds(subProjects));
        model.addAttribute(TASK_DAILY_NEEDS, taskService.getTaskDailyNeeds(subProjects));
        addCompetences(subProjects, assignees, userRole, model);
        addEditPanel(project, subProjects, editProject, editSubProject, editTask, userRole, model);
        addDeleteDialog(project, subProjects, deleteProject, deleteSubProject, deleteTask, userRole, model);
        return DETAIL_VIEW;
    }

    /**
     * US15: puts the competence list and the assignees who lack their task's competence in the model.
     * Only for managers: the warning is for the project manager, and only managers may see the list.
     * Employees see the page as before.
     */
    private void addCompetences(List<SubProjectOverview> subProjects, Map<Integer, List<EmployeeSummary>> assignees,
                                Role userRole, Model model) {
        if (userRole != Role.MANAGER) {
            return;
        }
        model.addAttribute(COMPETENCES, userService.getCompetenceList(userRole));
        model.addAttribute(LACKING_COMPETENCE, taskService.findLackingCompetenceByTaskId(subProjects, assignees));
    }

    /**
     * US8: puts what the delete dialog shows in the model: the item and everything that goes with it.
     * Nothing is deleted here. Only managers may open the dialog; the project wins over a subproject, and a
     * subproject over a task. The item is looked up in the overviews already loaded, so it must belong to this project,
     * and the counts need no extra queries.
     *
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if a dialog is asked for and the role isn't MANAGER
     * @throws NotFoundException if the subproject or task isn't on this project
     */
    private void addDeleteDialog(Project project, List<SubProjectOverview> subProjects, Boolean deleteProject,
                                 Integer deleteSubProject, Integer deleteTask, Role userRole, Model model) {
        boolean wantsProject = Boolean.TRUE.equals(deleteProject);
        if (!wantsProject && deleteSubProject == null && deleteTask == null) {
            return;   // no dialog asked for
        }
        taskService.requireCanCreate(userRole);
        String projectPage = "/projects/" + project.getId();

        if (wantsProject) {
            int tasks = 0;
            int subtasks = 0;
            for (SubProjectOverview subProject : subProjects) {
                tasks += subProject.getTasks().size();
                subtasks += countSubtasks(subProject);
            }
            model.addAttribute(TO_DELETE, new DeletePreview("projekt", project.getName(), projectPage + "/delete",
                    projectPage + "?editProject=true", subProjects.size(), tasks, subtasks,
                    taskService.getTotalHours(subProjects)));
            return;
        }
        if (deleteSubProject != null) {
            for (SubProjectOverview subProject : subProjects) {
                if (deleteSubProject.equals(subProject.getSubProject().getId())) {
                    model.addAttribute(TO_DELETE, new DeletePreview("delprojekt", subProject.getSubProject().getName(),
                            "/subprojects/" + deleteSubProject + "/delete", projectPage + "?editSubProject=" + deleteSubProject,
                            0, subProject.getTasks().size(), countSubtasks(subProject), subProject.getHours()));
                    return;
                }
            }
            throw new NotFoundException(SUB_PROJECT_NOT_ON_PROJECT);
        }
        String cancelUrl = projectPage + "?editTask=" + deleteTask;
        for (SubProjectOverview subProject : subProjects) {
            for (TaskOverview task : subProject.getTasks()) {
                if (deleteTask.equals(task.getTask().getId())) {
                    model.addAttribute(TO_DELETE, new DeletePreview("opgave", task.getTask().getName(),
                            "/tasks/" + deleteTask + "/delete", cancelUrl,
                            0, 0, task.getSubtasks().size(), task.getHours()));
                    return;
                }
                for (Task subtask : task.getSubtasks()) {
                    if (deleteTask.equals(subtask.getId())) {
                        model.addAttribute(TO_DELETE, new DeletePreview("delopgave", subtask.getName(),
                                "/tasks/" + deleteTask + "/delete", cancelUrl, 0, 0, 0, subtask.getHours()));
                        return;
                    }
                }
            }
        }
        throw new NotFoundException(TASK_NOT_ON_PROJECT);
    }

    /** Counts the subtasks under all of a subproject's tasks. */
    private int countSubtasks(SubProjectOverview subProject) {
        int subtasks = 0;
        for (TaskOverview task : subProject.getTasks()) {
            subtasks += task.getSubtasks().size();
        }
        return subtasks;
    }

    /**
     * US7: puts what the open edit panel shows in the model. Nothing is saved here.
     * Only managers may open a panel; the project wins over a subproject, and a subproject over a task.
     * The subproject or task is looked up in the overviews already loaded, so it must belong to this project.
     *
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if a panel is asked for and the role isn't MANAGER
     * @throws NotFoundException if the subproject or task isn't on this project
     */
    private void addEditPanel(Project project, List<SubProjectOverview> subProjects, Boolean editProject,
                              Integer editSubProject, Integer editTask, Role userRole, Model model) {
        boolean wantsProject = Boolean.TRUE.equals(editProject);
        if (!wantsProject && editSubProject == null && editTask == null) {
            return;   // no panel asked for
        }
        taskService.requireCanCreate(userRole);
        model.addAttribute(STATUSES, SubProjectStatus.values());

        if (wantsProject) {
            model.addAttribute(EDIT_PROJECT, project);
            return;
        }
        if (editSubProject != null) {
            for (SubProjectOverview subProject : subProjects) {
                if (editSubProject.equals(subProject.getSubProject().getId())) {
                    model.addAttribute(EDIT_SUB_PROJECT, subProject.getSubProject());
                    return;
                }
            }
            throw new NotFoundException(SUB_PROJECT_NOT_ON_PROJECT);
        }
        for (SubProjectOverview subProject : subProjects) {
            for (TaskOverview task : subProject.getTasks()) {
                if (editTask.equals(task.getTask().getId())) {
                    // A task with subtasks counts as their sum (US9), so its own hours can't be edited
                    Integer sumHours = task.getSubtasks().isEmpty() ? null : task.getHours();
                    addEditTask(task.getTask(), subProject, null, sumHours, model);
                    model.addAttribute(EDIT_TASK_OPEN_SUBTASKS, taskService.countOpenSubtasks(task.getSubtasks()));
                    return;
                }
                for (Task subtask : task.getSubtasks()) {
                    if (editTask.equals(subtask.getId())) {
                        addEditTask(subtask, subProject, task.getTask(), null, model);
                        model.addAttribute(EDIT_TASK_OPEN_SUBTASKS, 0);
                        return;
                    }
                }
            }
        }
        throw new NotFoundException(TASK_NOT_ON_PROJECT);
    }

    /**
     * Puts a task or subtask in the edit panel, with its subproject, its parent task (for a subtask)
     * and the subtasks' sum (for a task with subtasks, whose own hours then can't be edited).
     */
    private void addEditTask(Task task, SubProjectOverview subProject, Task parent, Integer sumHours, Model model) {
        model.addAttribute(EDIT_TASK, task);
        model.addAttribute(EDIT_TASK_SUB_PROJECT, subProject.getSubProject());
        model.addAttribute(EDIT_TASK_PARENT, parent);
        model.addAttribute(EDIT_TASK_SUM_HOURS, sumHours);
    }

    /**
     * Shows an empty form for a new project. Only managers see it; anyone else
     * gets the 403 page, because the service throws ForbiddenException.
     *
     * @param userRole the logged-in user's role from the session, or null if there is none
     * @param model    gets an empty project for the form to bind to
     * @return the form template
     */
    @GetMapping(NEW_PATH)
    public String showCreateForm(@SessionAttribute(name = "userRole", required = false) Role userRole,
                                 Model model) {
        projectService.requireCanCreate(userRole);   // employees get the 403 page
        model.addAttribute(PROJECT, new Project());
        return FORM_VIEW;
    }

    /**
     * Receives the form. If the input is valid, the project is saved and the user is
     * redirected to the list with a confirmation. If not, the form is shown again
     * with the error message and what the user typed.
     *
     * @param userId        the logged-in user's id, from the session; never taken from the form
     * @param userRole      the logged-in user's role from the session; only managers may create
     * @param form          the form fields, bound into a Project
     * @param bindingResult errors from turning the text into a Project, e.g. an unreadable date
     * @param model         gets the error message if something is wrong
     * @param redirect      carries the confirmation across the redirect
     * @return a redirect to the list on success, otherwise the form template
     */
    @PostMapping(CREATE_PATH)
    public String create(@SessionAttribute("userId") int userId,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         @ModelAttribute(PROJECT) Project form,
                         BindingResult bindingResult,
                         Model model,
                         RedirectAttributes redirect) {
        projectService.requireCanCreate(userRole);   // first, so an employee never even gets the date message
        if (bindingResult.hasErrors()) {
            model.addAttribute(ERROR, INVALID_DATE);
            return FORM_VIEW;
        }
        try {
            projectService.create(userRole, userId, form);
            redirect.addFlashAttribute(FLASH, CREATED);
            return "redirect:" + LIST_PATH;
        } catch (InvalidInputException e) {
            model.addAttribute(ERROR, e.getMessage());
            return FORM_VIEW;
        }
    }

    /**
     * Receives the edit panel for a project (US7). If the input is valid, the project is updated and the user
     * goes back to the project page with a confirmation. If not, the panel opens again with the error message.
     *
     * @param id            the project's id, from the URL; never taken from the form
     * @param userRole      the logged-in user's role from the session; only managers may update
     * @param form          the panel's fields, bound into a Project
     * @param bindingResult errors from turning the text into a Project, e.g. an unreadable date
     * @param redirect      carries the confirmation or the error message across the redirect
     * @return a redirect to the project page, with the panel open again if something is wrong
     */
    @PostMapping(UPDATE_PATH)
    public String update(@PathVariable int id,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         @ModelAttribute(PROJECT) Project form,
                         BindingResult bindingResult,
                         RedirectAttributes redirect) {
        projectService.requireCanCreate(userRole);   // first, so an employee never even gets the date message
        String projectPage = "redirect:/projects/" + id;
        if (bindingResult.hasErrors()) {
            redirect.addFlashAttribute(ERROR, INVALID_DATE);
            return projectPage + "?editProject=true";
        }
        try {
            projectService.update(userRole, id, form);
            redirect.addFlashAttribute(FLASH, UPDATED);
            return projectPage;
        } catch (InvalidInputException e) {
            redirect.addFlashAttribute(ERROR, e.getMessage());
            return projectPage + "?editProject=true";
        }
    }

    /**
     * Receives the confirmed delete dialog for a project (US8). The project and everything below it are deleted,
     * and the user lands on the project list with a confirmation. A user who isn't a manager gets the 403 page,
     * and an unknown id the 404 page (GlobalExceptionHandler).
     *
     * @param id       the project's id, from the URL
     * @param userRole the logged-in user's role from the session; only managers may delete
     * @param redirect carries the confirmation across the redirect
     * @return a redirect to the project list
     */
    @PostMapping(DELETE_PATH)
    public String delete(@PathVariable int id,
                         @SessionAttribute(name = "userRole", required = false) Role userRole,
                         RedirectAttributes redirect) {
        projectService.delete(userRole, id);
        redirect.addFlashAttribute(FLASH, DELETED);
        return "redirect:" + LIST_PATH;
    }

}