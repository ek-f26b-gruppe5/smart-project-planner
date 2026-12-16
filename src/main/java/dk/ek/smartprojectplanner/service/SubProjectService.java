package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.repository.ProjectRepository;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.springframework.stereotype.Service;

import java.util.List;

/** Service layer between SubProject model and SubProjectRepository */
@Service
public class SubProjectService {

    final static String PROJECT_ID_REQUIRED = "Delprojektet mangler sit projekt.";
    final static String NAME_REQUIRED = "Giv delprojektet et navn.";
    static final String START_BEFORE_PROJECT = "Delprojektet kan ikke starte før projektet.";
    static final String DEADLINE_AFTER_PROJECT = "Delprojektet kan ikke slutte efter projektets deadline.";
    static final String SUB_PROJECT_NOT_FOUND = "Delprojektet findes ikke.";
    static final String TASK_OUTSIDE = "Opgaven '%s' ligger uden for den nye periode. Ret den først.";
    static final String TASKS_NOT_DONE = "Delprojektet kan først blive færdigt, når alle opgaver er færdige.";

    private final SubProjectRepository subProjectRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;

    /**
     * Creates the service with what it needs.
     *
     * @param subProjectRepository               the SQL for subprojects
     * @param projectRepository finds the project a subproject belongs to
     * @param taskRepository    finds a subproject's tasks, so they still fit when its dates change
     */
    public SubProjectService(SubProjectRepository subProjectRepository, ProjectRepository projectRepository,
                             TaskRepository taskRepository) {
        this.subProjectRepository = subProjectRepository;
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
    }

    /**
     * Creates a subproject for a parentproject. Only managers may do this.
     *
     * @param creatorRole the logged-in user's role; checked first
     * @param subProject  the SubProject added to MySQL database.
     * @return the new subproject's id
     * @throws InvalidInputException if a rule is broken; nothing is saved
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the creator isn't a manager; nothing is checked or saved
     * @throws NotFoundException if the parent project doesn't exist; nothing is saved
     */
    public int create(Role creatorRole, SubProject subProject) {
        // 0. Only managers may create subprojects. Checked first, so nothing else happens if not
        RoleCheck.requireManager(creatorRole);

        // 1. clean and validate the input on its own
        SubProject cleaned = cleanAndValidate(subProject);
        if (subProject.getProjectId() == null || subProject.getProjectId() < 1) throw new InvalidInputException(PROJECT_ID_REQUIRED);

        // 2. it must fit inside its project's period
        cleaned.setProjectId(subProject.getProjectId());
        requireInsideProject(cleaned);

        // 3. save; without a chosen status it starts as NOT_STARTED
        if (cleaned.getStatus() == null) cleaned.setStatus(WorkStatus.NOT_STARTED);
        return subProjectRepository.save(cleaned);
    }

    /**
     * Updates a subproject. Only managers may do this. The same rules apply as when creating one.
     * It always stays in the same project.
     *
     * @param editorRole the logged-in user's role; checked first
     * @param id         the subproject's id, from the URL
     * @param form       the new values from the form
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the user isn't a manager; nothing is saved
     * @throws InvalidInputException if a rule is broken; nothing is saved
     * @throws NotFoundException     if no subproject has that id; nothing is saved
     */
    public void update(Role editorRole, int id, SubProject form) {
        // 0. Only managers may update subprojects. Checked first, so nothing else happens if not
        RoleCheck.requireManager(editorRole);

        // 1. the subproject must exist
        SubProject existing = getSubProject(id);

        // 2. clean and validate the input on its own
        SubProject cleaned = cleanAndValidate(form);

        // 3. id and project never come from the form; without a chosen status the old one is kept
        cleaned.setId(id);
        cleaned.setProjectId(existing.getProjectId());
        if (cleaned.getStatus() == null) cleaned.setStatus(existing.getStatus());

        // 4. it must fit inside its project's period
        requireInsideProject(cleaned);

        // 5. its tasks must still fit inside its period
        List<Task> tasks = taskRepository.findBySubProjectId(id);
        requireTasksInside(tasks, cleaned);

        // 6. it can only become "Færdig" when all its tasks and subtasks are (F11: "Færdig" goes bottom-up,
        //    the same rule as for a task and its subtasks)
        if (existing.getStatus() != WorkStatus.DONE && cleaned.getStatus() == WorkStatus.DONE) {
            for (Task task : tasks) {
                if (task.getStatus() != WorkStatus.DONE) {
                    throw new InvalidInputException(TASKS_NOT_DONE);
                }
            }
        }

        // 7. save
        subProjectRepository.update(cleaned);
    }

    /**
     * Deletes a subproject. Only managers may do this. Its tasks, subtasks and assignments
     * are deleted with it by the database (ON DELETE CASCADE).
     *
     * @param editorRole the logged-in user's role; checked first
     * @param id         the subproject's id, from the URL
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the user isn't a manager; nothing is deleted
     * @throws NotFoundException if no subproject has that id; nothing is deleted
     */
    public void delete(Role editorRole, int id) {
        // 0. Only managers may delete subprojects. Checked first, so nothing else happens if not
        RoleCheck.requireManager(editorRole);

        // 1. the subproject must exist
        getSubProject(id);

        // 2. delete; the database deletes everything below it (ON DELETE CASCADE)
        subProjectRepository.deleteById(id);
    }

    /**
     * Finds one subproject by its id.
     *
     * @param id the subproject's id
     * @return the subproject
     * @throws NotFoundException if no subproject has that id
     */
    public SubProject getSubProject(int id) {
        return subProjectRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(SUB_PROJECT_NOT_FOUND));
    }


    /**
     * The rules shared by create and update: trims the name, and checks it and the dates.
     *
     * @param form the values from the form
     * @return a subproject with the cleaned values; id and project id are not set
     * @throws InvalidInputException if a rule is broken
     */
    private SubProject cleanAndValidate(SubProject form) {
        String name = InputRules.clean(form.getName());

        InputRules.requireName(name, NAME_REQUIRED);
        InputRules.requirePeriod(form.getStartDate(), form.getDeadline());

        SubProject cleaned = new SubProject();
        cleaned.setName(name);
        cleaned.setStatus(form.getStatus());
        cleaned.setStartDate(form.getStartDate());
        cleaned.setDeadline(form.getDeadline());
        return cleaned;
    }

    /**
     * Checks that a subproject lies inside its project's period, both ends included.
     *
     * @param cleaned the subproject, with its project id set
     * @throws NotFoundException     if the project doesn't exist
     * @throws InvalidInputException if it starts before the project or ends after it
     */
    private void requireInsideProject(SubProject cleaned) {
        Project project = projectRepository.findById(cleaned.getProjectId())
                .orElseThrow(() -> new NotFoundException(ProjectService.PROJECT_NOT_FOUND));
        if (cleaned.getStartDate().isBefore(project.getStartDate())) throw new InvalidInputException(START_BEFORE_PROJECT);
        if (cleaned.getDeadline().isAfter(project.getDeadline())) throw new InvalidInputException(DEADLINE_AFTER_PROJECT);
    }

    /**
     * Checks that all tasks and subtasks still have their deadline inside the subproject's new period.
     *
     * @param tasks   the subproject's tasks and subtasks
     * @param cleaned the subproject with its new dates
     * @throws InvalidInputException if a task's deadline is outside; the message names the first one
     */
    private void requireTasksInside(List<Task> tasks, SubProject cleaned) {
        for (Task task : tasks) {
            if (task.getDeadline().isBefore(cleaned.getStartDate())
                    || task.getDeadline().isAfter(cleaned.getDeadline())) {
                throw new InvalidInputException(TASK_OUTSIDE.formatted(task.getName()));
            }
        }
    }
}