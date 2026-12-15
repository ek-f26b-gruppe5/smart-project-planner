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

    final static int MAX_NAME_LENGTH = 100;

    final static String PROJECT_NOT_FOUND = "Projektet findes ikke";
    final static String PROJECT_ID_REQUIRED = "Under projekt SKAL have id fra forældre projekt";
    final static String NAME_REQUIRED = "Under projekt SKAL have navn";
    final static String NAME_TOO_LONG = "Navn må højst være 100 karakter";
    static final String START_DATE_REQUIRED = "Vælg en startdato.";
    static final String DEADLINE_REQUIRED = "Vælg en deadline.";
    static final String DEADLINE_BEFORE_START = "Deadline kan ikke ligge før startdatoen.";
    static final String START_BEFORE_PROJECT = "Delprojektet kan ikke starte før projektet.";
    static final String DEADLINE_AFTER_PROJECT = "Delprojektet kan ikke slutte efter projektets deadline.";
    static final String SUB_PROJECT_NOT_FOUND = "Delprojektet findes ikke.";
    static final String TASK_OUTSIDE = "Opgaven '%s' ligger uden for den nye periode. Ret den først.";

    private final SubProjectRepository subProjectRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final UserService userService;

    /**
     * Creates the service with what it needs.
     *
     * @param subProjectRepository               the SQL for subprojects
     * @param projectRepository finds the project a subproject belongs to
     * @param taskRepository    finds a subproject's tasks, so they still fit when its dates change
     * @param userService       owns the "only managers" rule, reused here
     */
    public SubProjectService(SubProjectRepository subProjectRepository, ProjectRepository projectRepository,
                             TaskRepository taskRepository, UserService userService) {
        this.subProjectRepository = subProjectRepository;
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.userService = userService;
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
        userService.requireManager(creatorRole);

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
        userService.requireManager(editorRole);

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
        requireTasksInside(id, cleaned);

        // 6. save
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
        userService.requireManager(editorRole);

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
     * Finds all subprojects of a project, earliest deadline first.
     *
     * @param projectId the parent project's id
     * @return the subprojects; an empty list if there are none
     */
    public List<SubProject> getSubProjects(int projectId) {
        return subProjectRepository.findByProjectId(projectId);
    }

    /**
     * The rules shared by create and update: trims the name, and checks it and the dates.
     *
     * @param form the values from the form
     * @return a subproject with the cleaned values; id and project id are not set
     * @throws InvalidInputException if a rule is broken
     */
    private SubProject cleanAndValidate(SubProject form) {
        String name = form.getName() == null ? "" : form.getName().trim();

        if (name.isEmpty()) throw new InvalidInputException(NAME_REQUIRED);
        if (name.length() > MAX_NAME_LENGTH) throw new InvalidInputException(NAME_TOO_LONG);
        if (form.getStartDate() == null) throw new InvalidInputException(START_DATE_REQUIRED);
        if (form.getDeadline() == null) throw new InvalidInputException(DEADLINE_REQUIRED);
        if (form.getDeadline().isBefore(form.getStartDate())) throw new InvalidInputException(DEADLINE_BEFORE_START);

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
                .orElseThrow(() -> new NotFoundException(PROJECT_NOT_FOUND));
        if (cleaned.getStartDate().isBefore(project.getStartDate())) throw new InvalidInputException(START_BEFORE_PROJECT);
        if (cleaned.getDeadline().isAfter(project.getDeadline())) throw new InvalidInputException(DEADLINE_AFTER_PROJECT);
    }

    /**
     * Checks that all tasks and subtasks still have their deadline inside the subproject's new period.
     *
     * @param id      the subproject's id
     * @param cleaned the subproject with its new dates
     * @throws InvalidInputException if a task's deadline is outside; the message names the first one
     */
    private void requireTasksInside(int id, SubProject cleaned) {
        for (Task task : taskRepository.findBySubProjectId(id)) {
            if (task.getDeadline().isBefore(cleaned.getStartDate())
                    || task.getDeadline().isAfter(cleaned.getDeadline())) {
                throw new InvalidInputException(TASK_OUTSIDE.formatted(task.getName()));
            }
        }
    }
}