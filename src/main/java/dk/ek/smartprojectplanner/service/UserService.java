package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.InvalidLoginException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.repository.CompetenceRepository;
import dk.ek.smartprojectplanner.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 *
 * Business rules for users: only managers may create users, new users are always
 * employees, and the input is validated, the e-mail checked and the password hashed
 * before anything is saved through UserRepository
 *
 */
@Service
public class UserService {
    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CompetenceRepository competenceRepository;

    static final String INVALID_LOGIN = "Forkert e-mail eller adgangskode";

    // Max lengths - they match the columns in schema.sql, so the database
    // never has to reject a value that is too long
    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_EMAIL_LENGTH = 255;
    static final int MIN_PASSWORD_LENGTH = 8;


    // The error messages live in constants so they are written once and the tests
    // can reuse them. This is what is shown to the user
    static final String NAME_REQUIRED = "Skriv medarbejderens navn.";
    static final String NAME_TOO_LONG = "Navnet må højst være " + MAX_NAME_LENGTH + " tegn.";
    static final String EMAIL_REQUIRED = "Skriv medarbejderens e-mail.";
    static final String EMAIL_INVALID = "E-mailen er ikke gyldig.";
    static final String EMAIL_TOO_LONG = "E-mailen må højst være " + MAX_EMAIL_LENGTH + " tegn.";
    static final String EMAIL_TAKEN = "Der findes allerede en bruger med den e-mail.";
    static final String PASSWORD_REQUIRED = "Skriv en adgangskode.";
    static final String ACCESS_DENIED = "Du har ikke adgang til denne side.";
    static final String EMPLOYEE_NOT_FOUND = "Medarbejderen findes ikke.";
    static final String COMPETENCE_NOT_IN_LIST = "Vælg kun kompetencer fra listen.";
    static final String NOT_AN_EMPLOYEE = "Kun medarbejdere kan have kompetencer.";
    static final String PASSWORD_TOO_SHORT = "Adgangskoden skal være mindst " + MIN_PASSWORD_LENGTH + " tegn.";


    // Constructor injection: Spring sees that this class needs a UserRepository
    // (and the competences' repository, US14), creates them, and passes them in.
    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       CompetenceRepository competenceRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.competenceRepository = competenceRepository;
    }


    /**
     * The same error is used for an unknown e-mail and a wrong password, so the
     * message doesn't reveal which e-mails have an account.
     *
     * @param email       the e-mail the user typed
     * @param rawPassword the password the user typed, in plain text
     * @return the logged-in user
     * @throws InvalidLoginException if no user has that e-mail, or the password doesn't match
     */
    public User login(String email, String rawPassword) {
        String cleanEmail = email == null ? "" : email.trim().toLowerCase();
        User user = userRepository.findByEmail(cleanEmail)
                .orElseThrow(() -> {
                    log.warn("Failed login: unknown e-mail");
                    return new InvalidLoginException(INVALID_LOGIN);
                });
        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            log.warn("Failed login for user {}", user.getId());
            throw new InvalidLoginException(INVALID_LOGIN);
        }
        log.info("User {} logged in", user.getId());
        return user;
    }


    /**
     * Checks that the logged-in user is a manager. Used before showing and before
     * saving anything only managers may do, so the rule lives in one place.
     *
     * @param role the logged-in user's role; may be null
     * @throws ForbiddenException if the role isn't MANAGER
     */
    public void requireManager(Role role) {
        if (role != Role.MANAGER) {
            log.warn("Manager-only action refused for role {}", role);
            throw new ForbiddenException(ACCESS_DENIED);
        }
    }

    /**
     * Creates a new employee. Only a manager may do this; the new user always gets the role EMPLOYEE.
     * <p>
     *     The role is checked first, before the input, so a user who isn't allowed gets no
     *     validation feedback. Name and email are trimmed and the email is made lower case
     *     before it is checked and saved. The password is not trimmed. It is hashed with
     *     BCrypt, so the plain password is never stored.
     * </p>
     * @param creatorRole the role of the logged-in user who creates the employee; may be null
     * @param name        the name the manager typed
     * @param email       the email the manager typed
     * @param password    the initial password the manager typed, in plain text
     * @param competenceIds the competences ticked in the panel (US14); null or empty for none
     * @throws ForbiddenException    if the creator isn't a manager
     * @throws InvalidInputException if a rule is broken or the e-mail is taken
     */
    @Transactional
    public void createEmployee(Role creatorRole, String name, String email, String password,
                               List<Integer> competenceIds) {

        // 0. Only managers may create users. Checked first, so nothing else happens if not
        requireManager(creatorRole);

        // 1. Clean the input:
        // Makes sure that the String is always a real text,
        // and is ready to be correctly checked by the rules below
        String cleanName = name == null ? "" : name.trim();
        String cleanEmail = email == null ? "" : email.trim().toLowerCase();


        // 2. Check the rules, one at a time
        // "throw" stops the method immediately
        if (cleanName.isEmpty()) {
            throw new InvalidInputException(NAME_REQUIRED);
        }
        if (cleanName.length() > MAX_NAME_LENGTH) {
            throw new InvalidInputException(NAME_TOO_LONG);
        }
        if (cleanEmail.isEmpty()) {
            throw new InvalidInputException(EMAIL_REQUIRED);
        }
        if (cleanEmail.length() > MAX_EMAIL_LENGTH) {
            throw new InvalidInputException(EMAIL_TOO_LONG);
        }
        // Email format check:
        // matches() compares the cleanEmail text with this pattern (a regex),
        // to make sure that it fits the standard email pattern.
        if (!cleanEmail.matches("^[^@\\s]+@[^@\\s.]+(\\.[^@\\s.]+)+$")) {
            throw new InvalidInputException(EMAIL_INVALID);
        }
        if (password == null || password.isEmpty()) {
            throw new InvalidInputException(PASSWORD_REQUIRED);
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new InvalidInputException(PASSWORD_TOO_SHORT);
        }
        // US14: the ticked competences must be in the list. Checked before anything is saved
        List<Integer> cleanCompetenceIds = cleanCompetenceIds(competenceIds);

        // 3. Is the email already taken?
        if (userRepository.findByEmail(cleanEmail).isPresent()) {
            throw new InvalidInputException(EMAIL_TAKEN);
        }


        // 4. Turn the plain password into a BCrypt hash.
        // From here on only the hash is used, and the plain password is never saved
        String passwordHash = passwordEncoder.encode(password);


        // 5. Save the user.

        // If two managers create a user with the same email at the same time:
        // both will pass step 3, because nothing is saved yet.
        // The UNIQUE rule in the database then rejects the second INSERT with a
        // DataIntegrityViolationException - we catch it and show the error message
        try {
            userRepository.save(cleanName, cleanEmail, passwordHash, Role.EMPLOYEE);
            log.info("New employee created");
        } catch (DataIntegrityViolationException ex) {
            throw new InvalidInputException(EMAIL_TAKEN);
        }

        // 6. US14: give the new employee the ticked competences, in the same transaction.
        // save() returns no id, so the new user is found by the e-mail, which is unique
        if (!cleanCompetenceIds.isEmpty()) {
            int newUserId = userRepository.findByEmail(cleanEmail)
                    .orElseThrow(() -> new NotFoundException(EMPLOYEE_NOT_FOUND))
                    .getId();
            competenceRepository.replaceForUser(newUserId, cleanCompetenceIds);
        }
    }

    /**
     * Lists every user for the Medarbejdere page. Only a manager may see it.
     *
     * @param role the logged-in user's role; may be null
     * @return the users, employees first
     * @throws ForbiddenException if the role isn't MANAGER
     */
    public List<EmployeeSummary> getEmployees(Role role) {
        requireManager(role);
        List<EmployeeSummary> employees = userRepository.findAllSummaries();
        addCompetences(employees);
        return employees;
    }

    /**
     * Finds one user for the edit panel or the delete dialog. Only a manager may see it.
     *
     * @param role the logged-in user's role; may be null
     * @param id   the id of the user to show
     * @return the user
     * @throws ForbiddenException if the role isn't MANAGER
     * @throws NotFoundException  if no user has that id
     */
    public EmployeeSummary getEmployee(Role role, int id) {
        requireManager(role);
        EmployeeSummary employee = userRepository.findSummaryById(id)
                .orElseThrow(() -> new NotFoundException(EMPLOYEE_NOT_FOUND));
        addCompetences(List.of(employee));
        return employee;
    }

    /**
     * Lists the employees a task can be assigned to: employees only, not managers.
     * The caller checks who may see the list.
     *
     * @return the employees, sorted by name; an empty list if there are none
     */
    public List<EmployeeSummary> getAssignableEmployees() {
        return userRepository.findAllEmployeeSummaries();
    }

    // ---------- US14: competences ----------

    /**
     * The shared list of competences, e.g. for the checkboxes on the Medarbejdere page. Only a manager may see it.
     *
     * @param role the logged-in user's role; may be null
     * @return every competence, sorted by name
     * @throws ForbiddenException if the role isn't MANAGER
     */
    public List<Competence> getCompetenceList(Role role) {
        requireManager(role);
        return competenceRepository.findAll();
    }

    /**
     * Sets an employee's competences: the ticked ones replace the ones the employee had.
     * Only managers may do this, and only employees have competences. Runs in one transaction,
     * so the old competences are never removed without the new ones being saved.
     * <p>
     *     A manager has no competences, so nothing ticked (null or empty) is accepted and does
     *     nothing. That lets the employee update call this for every user: the edit panel sends
     *     no competences for a manager.
     * </p>
     *
     * @param role          the logged-in user's role; checked first
     * @param userId        the employee, from the URL
     * @param competenceIds the ticked competences' ids; null or empty removes all
     * @throws ForbiddenException    if the role isn't MANAGER; nothing is checked or saved
     * @throws NotFoundException     if no user has that id; nothing is saved
     * @throws InvalidInputException if a manager is given competences, or an id isn't in the list; nothing is saved
     */
    @Transactional
    public void setCompetences(Role role, int userId, List<Integer> competenceIds) {
        // 0. Only managers may change competences. Checked first, so nothing else happens if not
        requireManager(role);

        // 1. the user must exist
        EmployeeSummary user = userRepository.findSummaryById(userId)
                .orElseThrow(() -> new NotFoundException(EMPLOYEE_NOT_FOUND));

        // Managers have no competences: nothing ticked is fine and changes nothing,
        // but giving a manager competences is rejected
        if (user.getRole() != Role.EMPLOYEE) {
            if (competenceIds == null || competenceIds.isEmpty()) {
                return;
            }
            throw new InvalidInputException(NOT_AN_EMPLOYEE);
        }

        // 2. every id must be in the list; 3. replace the old set with the new one
        competenceRepository.replaceForUser(userId, cleanCompetenceIds(competenceIds));
    }

    /**
     * Cleans the ticked competence ids and checks them against the shared list:
     * null means none, empty entries and duplicates are skipped, and every id must be in the list.
     *
     * @param competenceIds the ticked ids, as the form sent them
     * @return the ids in the order they came, without duplicates
     * @throws InvalidInputException if an id isn't in the list
     */
    private List<Integer> cleanCompetenceIds(List<Integer> competenceIds) {
        Set<Integer> cleaned = new LinkedHashSet<>();
        if (competenceIds != null) {
            for (Integer id : competenceIds) {
                if (id != null) {
                    cleaned.add(id);
                }
            }
        }
        if (cleaned.isEmpty()) {
            return List.of();
        }
        Set<Integer> listIds = new HashSet<>();
        for (Competence competence : competenceRepository.findAll()) {
            listIds.add(competence.getId());
        }
        if (!listIds.containsAll(cleaned)) {
            throw new InvalidInputException(COMPETENCE_NOT_IN_LIST);
        }
        return new ArrayList<>(cleaned);
    }

    /** Gives each summary its competences, read for all of them in one query. */
    private void addCompetences(List<EmployeeSummary> employees) {
        List<Integer> ids = new ArrayList<>();
        for (EmployeeSummary employee : employees) {
            ids.add(employee.getId());
        }
        Map<Integer, List<Competence>> competences = competenceRepository.findByUserIds(ids);
        for (EmployeeSummary employee : employees) {
            employee.setCompetences(competences.getOrDefault(employee.getId(), List.of()));
        }
    }
}