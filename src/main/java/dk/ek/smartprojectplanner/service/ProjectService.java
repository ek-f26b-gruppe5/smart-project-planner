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
    private final UserService userService;

    /**
     * Creates the service with what it needs.
     *
     * @param projectRepository    the SQL for projects
     * @param subProjectRepository finds a project's subprojects, so they still fit when its dates change
     * @param userService          owns the "only managers" rule, reused here
     */
    public ProjectService(ProjectRepository projectRepository, SubProjectRepository subProjectRepository,
                          UserService userService) {
        this.projectRepository = projectRepository;
        this.subProjectRepository = subProjectRepository;
        this.userService = userService;
    }

    /**
     * Checks that the logged-in user may create projects (only managers).
     * The controller calls this before showing the form.
     *
     * @param role the logged-in user's role; may be null
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the role isn't MANAGER
     */
    public void requireCanCreate(Role role) {
        userService.requireManager(role);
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
        requireCanCreate(creatorRole);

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
        userService.requireManager(editorRole);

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
        userService.requireManager(editorRole);

        // 1. the project must exist
        getProject(id);

        // 2. delete; the database deletes everything below it (ON DELETE CASCADE)
        projectRepository.deleteById(id);
    }

    /**
     * Lists the manager's projects.
     *
     * @param managerId the logged-in user's id
     * @return the projects, earliest deadline first
     */
    public List<Project> getProjects(int managerId) {
        return projectRepository.findByManagerId(managerId);
    }

    /**
     * Lists an employee's projects: the ones they are assigned to tasks in ("Mine projekter").
     * An employee manages no projects, so {@link #getProjects(int)} would always be empty for them.
     *
     * @param userId the logged-in employee's id
     * @return the projects, earliest deadline first
     */
    public List<Project> getAssignedProjects(int userId) {
        return projectRepository.findByAssignee(userId);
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
        for (SubProject subProject : subProjectRepository.findSubProjectByProjectId(projectId)) {
            if (subProject.getStartDate().isBefore(cleaned.getStartDate())
                    || subProject.getDeadline().isAfter(cleaned.getDeadline())) {
                throw new InvalidInputException(SUB_PROJECT_OUTSIDE.formatted(subProject.getName()));
            }
        }
    }
}