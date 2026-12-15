package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.repository.ProjectRepository;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** Rules for creating and listing projects. */
@Service
public class ProjectService {

    static final int MAX_NAME_LENGTH = 100;          // matches VARCHAR(100)
    static final int MAX_DESCRIPTION_LENGTH = 1000;  // matches VARCHAR(1000)

    static final String NAME_REQUIRED = "Giv projektet et navn.";
    static final String NAME_TOO_LONG = "Navnet må højst være " + MAX_NAME_LENGTH + " tegn.";
    static final String DESCRIPTION_TOO_LONG = "Beskrivelsen må højst være " + MAX_DESCRIPTION_LENGTH + " tegn.";
    static final String START_DATE_REQUIRED = "Vælg en startdato.";
    static final String DEADLINE_REQUIRED = "Vælg en deadline.";
    static final String DEADLINE_BEFORE_START = "Deadline kan ikke ligge før startdatoen.";
    static final String PROJECT_NOT_FOUND = "Projektet findes ikke.";
    static final String SUB_PROJECT_OUTSIDE = "Delprojektet '%s' ligger uden for den nye periode. Ret det først.";

    private final ProjectRepository projectRepository;
    private final SubProjectRepository subProjectRepository;

    /**
     * Creates the service with what it needs.
     *
     * @param projectRepository    the SQL for projects
     * @param subProjectRepository finds a project's subprojects, so they still fit when its dates change
     */
    public ProjectService(ProjectRepository projectRepository, SubProjectRepository subProjectRepository) {
        this.projectRepository = projectRepository;
        this.subProjectRepository = subProjectRepository;
    }

    /**
     * Creates a project for the given manager. Only managers may do this.
     *
     * @param creatorRole the logged-in user's role; checked first
     * @param managerId   the logged-in user's id
     * @param form        the values from the form
     * @return the new project's id
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the creator isn't a manager; nothing is checked or saved
     * @throws InvalidInputException if a rule is broken; nothing is saved
     */
    public int create(Role creatorRole, int managerId, Project form) {
        // 0. Only managers may create projects. Checked first, so nothing else happens if not
        RoleCheck.requireManager(creatorRole);

        // 1. clean and validate the input
        Project cleaned = cleanAndValidate(form);

        // 2. save; the manager is the logged-in user, never taken from the form
        cleaned.setManagerId(managerId);
        return projectRepository.save(cleaned);
    }

    /**
     * Updates a project. Only managers may do this. The same rules apply as when creating one.
     *
     * @param editorRole the logged-in user's role; checked first
     * @param id         the project's id, from the URL
     * @param form       the new values from the form
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the user isn't a manager; nothing is saved
     * @throws NotFoundException     if no project has that id; nothing is saved
     * @throws InvalidInputException if a rule is broken; nothing is saved
     */
    public void update(Role editorRole, int id, Project form) {
        // 0. Only managers may update projects. Checked first, so nothing else happens if not
        RoleCheck.requireManager(editorRole);

        // 1. the project must exist
        getProject(id);

        // 2. clean and validate the input
        Project cleaned = cleanAndValidate(form);

        // 3. its subprojects must still fit inside its period
        requireSubProjectsInside(id, cleaned);

        // 4. save; the id comes from the URL, never from the form
        cleaned.setId(id);
        projectRepository.update(cleaned);
    }

    /**
     * Deletes a project. Only managers may do this. Its subprojects, tasks, subtasks and assignments
     * are deleted with it by the database (ON DELETE CASCADE).
     *
     * @param editorRole the logged-in user's role; checked first
     * @param id         the project's id, from the URL
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the user isn't a manager; nothing is deleted
     * @throws NotFoundException if no project has that id; nothing is deleted
     */
    public void delete(Role editorRole, int id) {
        // 0. Only managers may delete projects. Checked first, so nothing else happens if not
        RoleCheck.requireManager(editorRole);

        // 1. the project must exist
        getProject(id);

        // 2. delete; the database deletes everything below it (ON DELETE CASCADE)
        projectRepository.deleteById(id);
    }

    /**
     * Lists the projects the logged-in user may see: a manager's own projects,
     * or the ones an employee is assigned to tasks in ("Mine projekter").
     *
     * @param userId the logged-in user's id, from the session
     * @param role   the logged-in user's role; with no role, nothing is listed
     * @return the projects, earliest deadline first
     */
    public List<Project> getProjectsFor(int userId, Role role) {
        if (role == Role.MANAGER) {
            return projectRepository.findByManagerId(userId);
        }
        if (role == Role.EMPLOYEE) {
            return projectRepository.findByAssignee(userId);
        }
        return List.of();
    }

    /**
     * Checks that the logged-in user may open this project: the manager who owns it,
     * or an employee assigned to a task in it. Anyone else gets the same answer as for
     * an unknown id, so the check doesn't reveal which projects exist (F2).
     * Who may change a project is decided by this check plus RoleCheck (only managers).
     *
     * @param userId    the logged-in user's id, from the session
     * @param role      the logged-in user's role; may be null
     * @param projectId the project the request is about
     * @throws NotFoundException if the project doesn't exist or this user may not open it
     */
    public void requireAccess(int userId, Role role, int projectId) {
        Project project = getProject(projectId);
        boolean owner = role == Role.MANAGER && project.getManagerId() == userId;
        boolean assigned = role == Role.EMPLOYEE && projectRepository.findByAssignee(userId).stream()
                .anyMatch(assignedProject -> assignedProject.getId() == projectId);
        if (!owner && !assigned) {
            throw new NotFoundException(PROJECT_NOT_FOUND);
        }
    }

    /**
     * The same check as {@link #requireAccess(int, Role, int)}, for a request that names a subproject:
     * finds the subproject's project first.
     *
     * @param userId       the logged-in user's id, from the session
     * @param role         the logged-in user's role; may be null
     * @param subProjectId the subproject the request is about
     * @throws NotFoundException if the subproject doesn't exist, or its project isn't one this user may open
     */
    public void requireAccessToSubProject(int userId, Role role, int subProjectId) {
        SubProject subProject = subProjectRepository.findById(subProjectId)
                .orElseThrow(() -> new NotFoundException(SubProjectService.SUB_PROJECT_NOT_FOUND));
        requireAccess(userId, role, subProject.getProjectId());
    }

    /**
     * Finds one project by its id.
     *
     * @param id the project's id
     * @return the project
     * @throws NotFoundException if no project has that id
     */
    public Project getProject(int id) {
        Optional<Project> project = projectRepository.findById(id);
        if (project.isEmpty()) {
            throw new NotFoundException(PROJECT_NOT_FOUND);
        }
        return project.get();
    }

    private Project cleanAndValidate(Project form) {
        // Clean
        String name = form.getName() == null ? "" : form.getName().trim();
        String description = form.getDescription() == null ? "" : form.getDescription().trim();

        // Validate
        if (name.isEmpty()) throw new InvalidInputException(NAME_REQUIRED);
        if (name.length() > MAX_NAME_LENGTH) throw new InvalidInputException(NAME_TOO_LONG);
        if (description.length() > MAX_DESCRIPTION_LENGTH) throw new InvalidInputException(DESCRIPTION_TOO_LONG);
        if (form.getStartDate() == null) throw new InvalidInputException(START_DATE_REQUIRED);
        if (form.getDeadline() == null) throw new InvalidInputException(DEADLINE_REQUIRED);
        if (form.getDeadline().isBefore(form.getStartDate())) throw new InvalidInputException(DEADLINE_BEFORE_START);

        Project cleaned = new Project();
        cleaned.setName(name);
        cleaned.setDescription(description.isEmpty() ? null : description);
        cleaned.setStartDate(form.getStartDate());
        cleaned.setDeadline(form.getDeadline());
        return cleaned;
    }

    private void requireSubProjectsInside(int projectId, Project cleaned) {
        for (SubProject subProject : subProjectRepository.findByProjectId(projectId)) {
            if (subProject.getStartDate().isBefore(cleaned.getStartDate())
                    || subProject.getDeadline().isAfter(cleaned.getDeadline())) {
                throw new InvalidInputException(SUB_PROJECT_OUTSIDE.formatted(subProject.getName()));
            }
        }
    }
}