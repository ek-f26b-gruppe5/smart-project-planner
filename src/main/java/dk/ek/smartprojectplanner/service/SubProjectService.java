package dk.ek.smartprojectplanner.service;


import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.repository.ProjectRepository;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import org.springframework.stereotype.Service;

/** Service layer between SubProject model and SubProjectRepository */
@Service
public class SubProjectService {

    final static int MAX_NAME_LENGTH = 100;

    final static String PROJECT_NOT_FOUND = "Projektet findes ikke";
    final static String PROJECT_ID_REQUIRED = "Under projekt SKAL have id fra forældre projekt";
    final static String NAME_REQUIRED = "Under projekt SKAL have navn";
    final static String NAME_TOO_LONG = "Navn må højst være 100 karakter";
    final static String HOURS_REQUIRED = "Angiv antal arbejdstimer";
    final static String HOURS_NEGATIVE = "Arbejdstimer må IKKE være negative";
    static final String START_DATE_REQUIRED = "Vælg en startdato.";
    static final String DEADLINE_REQUIRED = "Vælg en deadline.";
    static final String DEADLINE_BEFORE_START = "Deadline kan ikke ligge før startdatoen.";
    static final String START_BEFORE_PROJECT = "Delprojektet kan ikke starte før projektet.";
    static final String DEADLINE_AFTER_PROJECT = "Delprojektet kan ikke slutte efter projektets deadline.";


    private final SubProjectRepository spr;
    private final ProjectRepository projectRepository;

    public SubProjectService(SubProjectRepository spr, ProjectRepository projectRepository){
        this.spr = spr;
        this.projectRepository = projectRepository;
    }


    /**
     * Creates a subproject for a parentproject.
     *
     * @param subProject the SubProject added to MySQL database.
     * @return the new subproject's id
     * @throws InvalidInputException if a rule is broken; nothing is saved
     * @throws NotFoundException if the parent project doesn't exist; nothing is saved
     */
    public int create(SubProject subProject) {

        // 1. trimming & cleaning
        String name = subProject.getName() == null ? "" : subProject.getName().trim();
        SubProjectStatus status = subProject.getStatus() == null ? SubProjectStatus.NOT_STARTED : subProject.getStatus();

        // 2. validate
        if (name.isEmpty()) throw new InvalidInputException(NAME_REQUIRED);
        if (name.length() > MAX_NAME_LENGTH) throw new InvalidInputException(NAME_TOO_LONG);
        if (subProject.getProjectId() == null || subProject.getProjectId() < 1) throw new InvalidInputException(PROJECT_ID_REQUIRED);
        if (subProject.getHours() == null) throw new InvalidInputException(HOURS_REQUIRED);
        if (subProject.getHours() < 0) throw new InvalidInputException(HOURS_NEGATIVE);
        if (subProject.getStartDate() == null) throw new InvalidInputException(START_DATE_REQUIRED);
        if (subProject.getDeadline() == null) throw new InvalidInputException(DEADLINE_REQUIRED);
        if (subProject.getDeadline().isBefore(subProject.getStartDate())) throw new InvalidInputException(DEADLINE_BEFORE_START);

        // 3. the parent project must exist, and the subproject must fit inside its period
        Project project = projectRepository.findById(subProject.getProjectId())
                .orElseThrow(() -> new NotFoundException(PROJECT_NOT_FOUND));
        if (subProject.getStartDate().isBefore(project.getStartDate())) throw new InvalidInputException(START_BEFORE_PROJECT);
        if (subProject.getDeadline().isAfter(project.getDeadline())) throw new InvalidInputException(DEADLINE_AFTER_PROJECT);


        //save the the subProject to db
        SubProject saveProject = new SubProject(
                null,
                subProject.getProjectId(),
                name,
                status,
                subProject.getHours(),
                subProject.getStartDate(),
                subProject.getDeadline());
        return spr.save(saveProject);


    }

}
