package dk.ek.smartprojectplanner.service;


import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import org.springframework.stereotype.Service;

/** Service layer between SubProject model and SubProjectRepository */
@Service
public class SubProjectService {

    final static int MAX_NAME_LENGTH = 100;
    final static int MAX_STATUS_LENGTH= 30;

    final static String NOT_FOUND = "Ikke fundet";
    final static String NEEDS_PROJECT = "Under projekter SKAL have et tilknyttet projekt";
    final static String PROJECT_ID_REQUIRED = "Under projekt SKAL have id fra forældre projekt";
    final static String NAME_REQUIRED = "Under projekt SKAL have navn";
    final static String NAME_TOO_LONG = "Navn må højst være 100 karakter";
    final static String STATUS_TOO_LONG = "Status må højst være 30 karakter";
    final static String HOURS_NOT_ZERO = "Arbejdstimer må IKKE være negative";
    static final String START_DATE_REQUIRED = "Vælg en startdato.";
    static final String DEADLINE_REQUIRED = "Vælg en deadline.";
    static final String DEADLINE_BEFORE_START = "Deadline kan ikke ligge før startdatoen.";


    private final SubProjectRepository spr;

    public SubProjectService(SubProjectRepository spr){
        this.spr = spr;
    }


    /**
     * Creates a subproject for a parentproject.
     *
     * @param subProject the SubProject added to MySQL database.
     * @return the new subproject's id
     * @throws InvalidInputException if a rule is broken; nothing is saved
     */
    public int create(SubProject subProject) {

        // 1. trimming & cleaning
        String name = subProject.getName() == null ? "" : subProject.getName().trim();
        String status = subProject.getStatus() == null ? "" : subProject.getStatus().trim();

        // 2. validate
        if (name.isEmpty()) throw new InvalidInputException(NAME_REQUIRED);
        if (name.length() > MAX_NAME_LENGTH) throw new InvalidInputException(NAME_TOO_LONG);
        if (subProject.getProjectId() == null || subProject.getProjectId() < 1) throw new InvalidInputException(PROJECT_ID_REQUIRED); //skal vi have lookup funktion her til at se om projektet findes?
        if (subProject.getName().length() > MAX_NAME_LENGTH) throw new InvalidInputException(NAME_TOO_LONG);
        if (status.length() > MAX_STATUS_LENGTH) throw new InvalidInputException(STATUS_TOO_LONG);
        if (subProject.getHours() < 0) throw new InvalidInputException(HOURS_NOT_ZERO);
        if (subProject.getStartDate() == null) throw new InvalidInputException(START_DATE_REQUIRED);
        if (subProject.getDeadline() == null) throw new InvalidInputException(DEADLINE_REQUIRED);
        if (subProject.getDeadline().isBefore(subProject.getStartDate())) throw new InvalidInputException(DEADLINE_BEFORE_START);


        //save the the subProject to db
        SubProject saveProject = new SubProject(
                null,
                subProject.getProjectId(),
                name,
                status.isEmpty() ? null : status,
                subProject.getHours() == null ? null : subProject.getHours(),
                subProject.getStartDate(),
                subProject.getDeadline());
        return spr.save(saveProject);


    }

}
