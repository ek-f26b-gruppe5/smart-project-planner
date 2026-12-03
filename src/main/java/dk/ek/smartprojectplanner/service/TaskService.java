package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.springframework.stereotype.Service;

/** Rules for creating tasks with estimated hours in a subproject. */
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

    private final TaskRepository taskRepository;
    private final SubProjectRepository subProjectRepository;
    private final UserService userService;

    /**
     * Creates the service with what it needs.
     *
     * @param taskRepository       the SQL for tasks
     * @param subProjectRepository finds the subproject a task belongs to
     * @param userService          owns the "only managers" rule, reused here
     */
    public TaskService(TaskRepository taskRepository, SubProjectRepository subProjectRepository,
                       UserService userService) {
        this.taskRepository = taskRepository;
        this.subProjectRepository = subProjectRepository;
        this.userService = userService;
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

        // 1. clean
        String name = form.getName() == null ? "" : form.getName().trim();
        String description = form.getDescription() == null ? "" : form.getDescription().trim();

        // 2. validate the input on its own
        if (name.isEmpty()) throw new InvalidInputException(NAME_REQUIRED);
        if (name.length() > MAX_NAME_LENGTH) throw new InvalidInputException(NAME_TOO_LONG);
        if (description.length() > MAX_DESCRIPTION_LENGTH) throw new InvalidInputException(DESCRIPTION_TOO_LONG);
        if (form.getHours() == null) throw new InvalidInputException(HOURS_REQUIRED);
        if (form.getHours() < 0) throw new InvalidInputException(HOURS_NEGATIVE);
        if (form.getDeadline() == null) throw new InvalidInputException(DEADLINE_REQUIRED);

        // 3. the subproject must exist, and the deadline must lie inside its period (both ends included)
        SubProject subProject = getSubProject(subProjectId);
        if (form.getDeadline().isBefore(subProject.getStartDate())
                || form.getDeadline().isAfter(subProject.getDeadline())) {
            throw new InvalidInputException(DEADLINE_OUTSIDE_SUB_PROJECT);
        }

        // 4. save; the subproject id comes from the URL and the parent is always null (subtasks are a later story)
        Task task = new Task(null, subProjectId, null, name,
                description.isEmpty() ? null : description,
                form.getHours(), form.getDeadline(), SubProjectStatus.NOT_STARTED);
        return taskRepository.save(task);
    }
}
