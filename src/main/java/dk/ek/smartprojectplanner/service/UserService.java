package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.InvalidLoginException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.User;
import dk.ek.smartprojectplanner.repository.CompetenceRepository;
import dk.ek.smartprojectplanner.repository.TaskAssignmentRepository;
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
import java.util.Optional;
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
    private final TaskAssignmentRepository taskAssignmentRepository;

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
    static final String WEEKLY_HOURS_REQUIRED = "Angiv timer pr. uge.";
    static final String WEEKLY_HOURS_OUT_OF_RANGE = "Timer pr. uge skal være mellem 0 og 60.";
    static final int MAX_WEEKLY_HOURS = 60;   // the same limit as the CHECK rule in schema.sql
    static final String CANNOT_DELETE_SELF = "Du kan ikke slette dig selv.";
    static final String CANNOT_DELETE_MANAGER =
            "Projektledere kan ikke slettes, fordi de kan være ansvarlige for projekter.";


    // Constructor injection: Spring sees that this class needs a UserRepository
    // (the competences' repository, US14, and the assignments', for the Medarbejdere page), creates them, and passes them in.
    // The assignments come from the repository, not TaskService, because TaskService already depends on this class
    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       CompetenceRepository competenceRepository, TaskAssignmentRepository taskAssignmentRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.competenceRepository = competenceRepository;
        this.taskAssignmentRepository = taskAssignmentRepository;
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
        // The hash is fetched on its own; empty if the user was deleted since the line above
        String hash = userRepository.findPasswordHash(user.getId()).orElse(null);
        if (hash == null || !passwordEncoder.matches(rawPassword, hash)) {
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
     * @param weeklyHours the hours per week the employee can work (US16), 0–60
     * @throws ForbiddenException    if the creator isn't a manager
     * @throws InvalidInputException if a rule is broken or the e-mail is taken
     */
    @Transactional
    public void createEmployee(Role creatorRole, String name, String email, String password,
                               List<Integer> competenceIds, Integer weeklyHours) {

        // 0. Only managers may create users. Checked first, so nothing else happens if not
        requireManager(creatorRole);

        // 1. Clean the input:
        // Makes sure that the String is always a real text,
        // and is ready to be correctly checked by the rules below
        String cleanName = name == null ? "" : name.trim();
        String cleanEmail = email == null ? "" : email.trim().toLowerCase();


        // 2. Check the rules, one at a time. Name and e-mail follow the same rules as
        // when an employee is edited (US18), so they live in one shared method
        validateNameAndEmail(cleanName, cleanEmail);
        if (password == null || password.isEmpty()) {
            throw new InvalidInputException(PASSWORD_REQUIRED);
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new InvalidInputException(PASSWORD_TOO_SHORT);
        }
        validateWeeklyHours(weeklyHours);   // US16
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
            userRepository.save(cleanName, cleanEmail, passwordHash, Role.EMPLOYEE, weeklyHours);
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
     * Changes an employee's name, e-mail, competences (US18) and weekly hours (US16). Only a manager may do this.
     * <p>
     *     Name and e-mail are cleaned and checked by the same rules as when an employee is created.
     *     The user's own e-mail is not "in use": only another user with the same e-mail stops the save.
     *     The role and password can't be changed here. Everything runs in one transaction, so if the
     *     competences are rejected, the new name and e-mail are rolled back too.
     * </p>
     *
     * @param editorRole    the logged-in user's role; checked first
     * @param id            the user to edit, from the URL
     * @param name          the name the manager typed
     * @param email         the e-mail the manager typed
     * @param competenceIds the ticked competences; null or empty for none (always none for a manager)
     * @param weeklyHours   the hours per week, 0–60; ignored for a manager, who keeps the stored value
     * @throws ForbiddenException    if the editor isn't a manager; nothing is checked or saved
     * @throws NotFoundException     if no user has that id; nothing is saved
     * @throws InvalidInputException if a rule is broken or another user has the e-mail; nothing is saved
     */
    @Transactional
    public void updateEmployee(Role editorRole, int id, String name, String email,
                               List<Integer> competenceIds, Integer weeklyHours) {
        // 0. Only managers may edit users. Checked first, so nothing else happens if not
        requireManager(editorRole);

        // 1. The user must exist
        EmployeeSummary existing = userRepository.findSummaryById(id)
                .orElseThrow(() -> new NotFoundException(EMPLOYEE_NOT_FOUND));

        // 2. Clean and check the input, by the same rules as createEmployee
        String cleanName = name == null ? "" : name.trim();
        String cleanEmail = email == null ? "" : email.trim().toLowerCase();
        validateNameAndEmail(cleanName, cleanEmail);

        // US16: an employee's weekly hours are checked; a manager has no capacity, so the stored value is kept
        int hoursToSave = existing.getWeeklyHours();
        if (existing.getRole() == Role.EMPLOYEE) {
            validateWeeklyHours(weeklyHours);
            hoursToSave = weeklyHours;
        }

        // 3. Is the e-mail used by ANOTHER user? The user's own e-mail is fine (AC5)
        Optional<User> owner = userRepository.findByEmail(cleanEmail);
        if (owner.isPresent() && owner.get().getId() != id) {
            throw new InvalidInputException(EMAIL_TAKEN);
        }

        // 4. Save. The UNIQUE rule catches two managers saving the same e-mail at the same time
        try {
            userRepository.updateDetails(id, cleanName, cleanEmail, hoursToSave);
        } catch (DataIntegrityViolationException ex) {
            throw new InvalidInputException(EMAIL_TAKEN);
        }

        // 5. US14: the competences, in the same transaction. A manager sends none, which is accepted
        setCompetences(editorRole, id, competenceIds);
        log.info("Employee {} updated", id);
    }

    /**
     * Deletes an employee (US19). Only a manager may do this.
     * <p>
     *     A manager can't delete themselves, and project managers can't be deleted at all:
     *     a project points to its manager without ON DELETE CASCADE, so the database would refuse,
     *     and someone would have to take over the projects first. That is out of scope for now.
     *     The employee's task assignments and competences are removed by the database; the tasks stay.
     * </p>
     *
     * @param role          the logged-in user's role; checked first
     * @param currentUserId the logged-in user's id from the session; may be null
     * @param id            the user to delete, from the URL
     * @throws ForbiddenException    if the role isn't MANAGER; nothing is checked or deleted
     * @throws NotFoundException     if no user has that id; nothing is deleted
     * @throws InvalidInputException if it's the logged-in user, or a manager; nothing is deleted
     */
    public void deleteEmployee(Role role, Integer currentUserId, int id) {
        // 0. Only managers may delete users. Checked first, so nothing else happens if not
        requireManager(role);

        // 1. The user must exist
        EmployeeSummary user = userRepository.findSummaryById(id)
                .orElseThrow(() -> new NotFoundException(EMPLOYEE_NOT_FOUND));

        // 2. Not yourself. Checked here too, not only hidden in the page, so a hand-made POST is refused
        if (currentUserId != null && currentUserId == id) {
            throw new InvalidInputException(CANNOT_DELETE_SELF);
        }

        // 3. Only employees can be deleted (see the JavaDoc)
        if (user.getRole() != Role.EMPLOYEE) {
            throw new InvalidInputException(CANNOT_DELETE_MANAGER);
        }

        // 4. Delete. One DELETE statement, so it needs no @Transactional: it either happens or it doesn't
        userRepository.deleteById(id);
        log.info("Employee {} deleted", id);
    }

    /**
     * Lists every user for the Medarbejdere page. Only a manager may see it.
     *
     * @param role the logged-in user's role; may be null
     * @return the users, employees first, with their competences and assigned tasks
     * @throws ForbiddenException if the role isn't MANAGER
     */
    public List<EmployeeSummary> getEmployees(Role role) {
        requireManager(role);
        List<EmployeeSummary> employees = userRepository.findAllSummaries();
        addCompetences(employees);
        addAssignedTasks(employees);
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
        addAssignedTasks(List.of(employee));   // for the edit panel's "Tildelt" and the delete dialog
        return employee;
    }

    /**
     * The logged-in user's own summary, e.g. for their weekly hours in "Min uge" (US16).
     * No role check: the id comes from the session, so a user only ever gets themselves.
     *
     * @param userId the logged-in user's id, from the session
     * @return the user's summary, with their weekly hours
     * @throws NotFoundException if no user has that id
     */
    public EmployeeSummary getOwnSummary(int userId) {
        return userRepository.findSummaryById(userId)
                .orElseThrow(() -> new NotFoundException(EMPLOYEE_NOT_FOUND));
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
     * Checks one competence id against the shared list, e.g. the competence a task requires (US15).
     * Uses the same check and message as the employees' competences, so the rule only exists here.
     *
     * @param competenceId the chosen id; null means none and is always accepted
     * @throws InvalidInputException if the id isn't in the list
     */
    public void requireCompetenceInList(Integer competenceId) {
        if (competenceId != null) {
            cleanCompetenceIds(List.of(competenceId));
        }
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

    /**
     * Checks the weekly hours (US16). 0 is allowed: it marks an employee who is away, e.g. on holiday.
     *
     * @param weeklyHours the hours from the form; null if the field was empty
     * @throws InvalidInputException if they are missing or outside 0–60
     */
    private void validateWeeklyHours(Integer weeklyHours) {
        if (weeklyHours == null) {
            throw new InvalidInputException(WEEKLY_HOURS_REQUIRED);
        }
        if (weeklyHours < 0 || weeklyHours > MAX_WEEKLY_HOURS) {
            throw new InvalidInputException(WEEKLY_HOURS_OUT_OF_RANGE);
        }
    }

    /**
     * Checks a cleaned name and e-mail. Used both when an employee is created and edited,
     * so the rules and the messages only exist in one place.
     *
     * @param cleanName  the trimmed name
     * @param cleanEmail the trimmed, lower-cased e-mail
     * @throws InvalidInputException with the first rule that is broken
     */
    private void validateNameAndEmail(String cleanName, String cleanEmail) {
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
    }

    /**
     * Gives each employee the tasks and subtasks they are assigned to, read for all of them in one query.
     * From these, EmployeeSummary works out the active tasks, the next deadline and "Ledig".
     * Only employees are looked up: managers can't be assigned to tasks, so they keep an empty list,
     * and with no employees there is no query at all.
     */
    private void addAssignedTasks(List<EmployeeSummary> users) {
        List<Integer> employeeIds = new ArrayList<>();
        for (EmployeeSummary user : users) {
            if (user.getRole() == Role.EMPLOYEE) {
                employeeIds.add(user.getId());
            }
        }
        if (employeeIds.isEmpty()) {
            return;
        }
        Map<Integer, List<Task>> tasks = taskAssignmentRepository.findTasksByUserIds(employeeIds);
        for (EmployeeSummary user : users) {
            if (user.getRole() == Role.EMPLOYEE) {
                user.setAssignedTasks(tasks.getOrDefault(user.getId(), List.of()));
            }
        }
    }

    /**
     * Gives each summary its competences, read for all of them in one query.
     * Public so TaskService can reuse it for assignees (US15) instead of reading competences itself.
     *
     * @param employees the summaries to fill in; an empty list does nothing
     */
    public void addCompetences(List<EmployeeSummary> employees) {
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