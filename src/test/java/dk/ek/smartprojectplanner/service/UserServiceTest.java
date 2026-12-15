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
import dk.ek.smartprojectplanner.repository.TaskAssignmentRepository;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Unit tests for UserService: the repository is mocked, the password encoder is real. */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Spy
    private PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Mock
    private UserRepository repository;

    @Mock
    private CompetenceRepository competenceRepository;   // returns an empty list or map unless a test stubs it

    @Mock
    private TaskAssignmentRepository taskAssignmentRepository;   // returns an empty map unless a test stubs it

    @InjectMocks
    private UserService service;

    // ---------- requireManager ----------

    /**
     * A manager → no exception.
     */
    @Test
    void requireManager_manager_doesNotThrow() {
        // Arrange: nothing

        // Act + Assert
        assertDoesNotThrow(() -> service.requireManager(Role.MANAGER));
    }

    /**
     * An employee → ForbiddenException with "Du har ikke adgang til denne side."
     */
    @Test
    void requireManager_employee_throwsForbidden() {
        // Arrange: nothing

        // Act + Assert
        ForbiddenException ex = assertThrows(ForbiddenException.class,
                () -> service.requireManager(Role.EMPLOYEE));
        assertEquals(UserService.ACCESS_DENIED, ex.getMessage());
    }

    // ---------- createEmployee: who may create ----------

    /**
     * An employee tries to create a user → ForbiddenException, and the repository and encoder are never touched.
     */
    @Test
    void createEmployee_creatorIsEmployee_throwsForbiddenAndTouchesNothing() {
        // Arrange: valid input, so only the role can be the reason

        // Act + Assert
        ForbiddenException ex = assertThrows(ForbiddenException.class,
                () -> service.createEmployee(Role.EMPLOYEE, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.ACCESS_DENIED, ex.getMessage());
        verifyNoInteractions(repository, passwordEncoder);
    }

    /**
     * No role (e.g. a session without one) → ForbiddenException, and nothing is saved.
     */
    @Test
    void createEmployee_creatorRoleNull_throwsForbidden() {
        // Arrange: valid input, the role is missing

        // Act + Assert
        assertThrows(ForbiddenException.class,
                () -> service.createEmployee(null, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        verifyNoInteractions(repository);
    }

    /**
     * An employee with invalid input → ForbiddenException, not a validation message.
     */
    @Test
    void createEmployee_creatorIsEmployeeAndInputInvalid_throwsForbiddenNotInvalidInput() {
        // Arrange: both the role and the password are wrong

        // Act + Assert
        assertThrows(ForbiddenException.class,
                () -> service.createEmployee(Role.EMPLOYEE, "", "ikke-en-email", "kort", List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));
    }

    // ---------- createEmployee: valid input ----------

    /**
     * A manager creates an employee → name trimmed, e-mail lower-cased, password hashed, saved with role EMPLOYEE.
     */
    @Test
    void createEmployee_validInput_savesCleanedInputAsEmployeeWithHashedPassword() {
        // Arrange: messy input, and the e-mail is free
        when(repository.findByEmail(NEW_EMPLOYEE_EMAIL)).thenReturn(Optional.empty());

        // Act
        service.createEmployee(Role.MANAGER, "  " + NEW_EMPLOYEE_NAME + "  ", "  " + NEW_EMPLOYEE_EMAIL.toUpperCase() + " ", VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS);

        // Assert
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(repository).save(eq(NEW_EMPLOYEE_NAME), eq(NEW_EMPLOYEE_EMAIL), hash.capture(), eq(Role.EMPLOYEE), eq(EmployeeSummary.DEFAULT_WEEKLY_HOURS));
        assertTrue(passwordEncoder.matches(VALID_PASSWORD, hash.getValue()));
    }

    /**
     * A name of exactly 100 characters → accepted and saved.
     */
    @Test
    void createEmployee_nameAtMaxLength_saves() {
        // Arrange: a name exactly at the limit, and the e-mail is free
        String maxLengthName = "a".repeat(UserService.MAX_NAME_LENGTH);
        when(repository.findByEmail(NEW_EMPLOYEE_EMAIL)).thenReturn(Optional.empty());

        // Act
        service.createEmployee(Role.MANAGER, maxLengthName, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS);

        // Assert
        verify(repository).save(eq(maxLengthName), anyString(), anyString(), eq(Role.EMPLOYEE), eq(EmployeeSummary.DEFAULT_WEEKLY_HOURS));
    }

    /**
     * A password of exactly 8 characters → accepted and saved.
     */
    @Test
    void createEmployee_passwordAtMinLength_saves() {
        // Arrange: a password exactly at the limit, and the e-mail is free
        String eightChars = "a".repeat(UserService.MIN_PASSWORD_LENGTH);
        when(repository.findByEmail(NEW_EMPLOYEE_EMAIL)).thenReturn(Optional.empty());

        // Act
        service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, eightChars, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS);

        // Assert
        verify(repository).save(eq(NEW_EMPLOYEE_NAME), eq(NEW_EMPLOYEE_EMAIL), anyString(), eq(Role.EMPLOYEE), eq(EmployeeSummary.DEFAULT_WEEKLY_HOURS));
    }

    // ---------- createEmployee: invalid input ----------

    /**
     * Name null, empty, spaces or a tab → "Skriv medarbejderens navn." and nothing saved.
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void createEmployee_nameMissing_throwsAndDoesNotSave(String name) {
        // Arrange: a manager, everything valid except the name

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, name, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.NAME_REQUIRED, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());
    }

    /**
     * A name of 101 characters (one over the limit) → "Navnet må højst være 100 tegn." and nothing saved.
     */
    @Test
    void createEmployee_nameTooLong_throwsAndDoesNotSave() {
        // Arrange: a name one character too long
        String tooLongName = "a".repeat(UserService.MAX_NAME_LENGTH + 1);

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, tooLongName, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.NAME_TOO_LONG, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());
    }

    /**
     * E-mail null, empty, spaces or a tab → "Skriv medarbejderens e-mail." and nothing saved.
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void createEmployee_emailMissing_throwsAndDoesNotSave(String email) {
        // Arrange: a manager, everything valid except the e-mail

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, email, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.EMAIL_REQUIRED, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());
    }

    /**
     * An e-mail of 256 characters (one over the limit, otherwise valid) → "E-mailen må højst være 255 tegn." and nothing saved.
     */
    @Test
    void createEmployee_emailTooLong_throwsAndDoesNotSave() {
        // Arrange: a valid-looking e-mail that is one character too long
        String domain = "@example.com";
        String tooLongEmail = "a".repeat(UserService.MAX_EMAIL_LENGTH + 1 - domain.length()) + domain;

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, tooLongEmail, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.EMAIL_TOO_LONG, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());
    }

    /**
     * E-mails that don't match the format → "E-mailen er ikke gyldig." and nothing saved.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "nina.example.com",   // no @
            "@example.com",       // nothing before @
            "nina@@example.com",  // two @
            "nina@example",      // no dot in the domain
            "nina@.com",          // nothing between @ and the dot
            "nina@example.",     // nothing after the dot
            "ni na@example.com"   // space inside
    })
    void createEmployee_emailInvalidFormat_throwsAndDoesNotSave(String email) {
        // Arrange: a manager, everything valid except the e-mail format

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, email, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.EMAIL_INVALID, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());
    }

    /**
     * Password null or empty → "Skriv en adgangskode." and nothing saved.
     */
    @ParameterizedTest
    @NullAndEmptySource
    void createEmployee_passwordMissing_throwsAndDoesNotSave(String password) {
        // Arrange: a manager, everything valid except the password

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, password, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.PASSWORD_REQUIRED, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());
    }

    /**
     * A password well under 8 characters → "Adgangskoden skal være mindst 8 tegn." and nothing saved.
     */
    @Test
    void createEmployee_passwordTooShort_throwsAndDoesNotSave() {
        // Arrange: a manager, everything valid except the password is far too short

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, "kort", List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.PASSWORD_TOO_SHORT, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());
    }

    /**
     * A password of 7 characters (one under the limit) → "Adgangskoden skal være mindst 8 tegn." and nothing saved.
     */
    @Test
    void createEmployee_passwordOneUnderMinLength_throwsAndDoesNotSave() {
        // Arrange: a password one character too short
        String sevenChars = "a".repeat(UserService.MIN_PASSWORD_LENGTH - 1);

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, sevenChars, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.PASSWORD_TOO_SHORT, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());
    }

    /**
     * The e-mail already exists → "Der findes allerede en bruger med den e-mail." and nothing saved.
     */
    @Test
    void createEmployee_emailAlreadyTaken_throwsAndDoesNotSave() {
        // Arrange: the new employee is given an e-mail that an existing employee already has
        User existing = new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        when(repository.findByEmail(EMPLOYEE_EMAIL)).thenReturn(Optional.of(existing));

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.EMAIL_TAKEN, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());
    }

    /**
     * The e-mail is free when checked but taken when saved (two at once) → "Der findes allerede en bruger med den e-mail."
     */
    @Test
    void createEmployee_emailTakenBetweenCheckAndSave_throwsEmailTaken() {
        // Arrange: findByEmail finds nothing, but the UNIQUE constraint rejects the INSERT
        when(repository.findByEmail(NEW_EMPLOYEE_EMAIL)).thenReturn(Optional.empty());
        doThrow(new DataIntegrityViolationException("Duplicate entry"))
                .when(repository).save(anyString(), anyString(), anyString(), any(Role.class), anyInt());

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), EmployeeSummary.DEFAULT_WEEKLY_HOURS));

        assertEquals(UserService.EMAIL_TAKEN, ex.getMessage());
    }

    // ---------- login ----------

    /**
     * The right password, with the e-mail typed with spaces and capitals → the user is returned.
     */
    @Test
    void login_correctPassword_returnsUser() {
        // Arrange: a user with a known password. The hash is made first: passwordEncoder is a spy,
        // and calling it inside when(...).thenReturn(...) would leave the stubbing unfinished
        String hash = passwordEncoder.encode(VALID_PASSWORD);
        User user = new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER);
        when(repository.findByEmail(MANAGER_EMAIL)).thenReturn(Optional.of(user));
        when(repository.findPasswordHash(MANAGER_ID)).thenReturn(Optional.of(hash));

        // Act
        User result = service.login("  " + MANAGER_EMAIL.toUpperCase() + " ", VALID_PASSWORD);

        // Assert
        assertEquals(user, result);
    }

    /**
     * A wrong password → "Forkert e-mail eller adgangskode".
     */
    @Test
    void login_wrongPassword_throws() {
        // Arrange: a user with a known password. The hash is made first: passwordEncoder is a spy,
        // and calling it inside when(...).thenReturn(...) would leave the stubbing unfinished
        String hash = passwordEncoder.encode(VALID_PASSWORD);
        User user = new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER);
        when(repository.findByEmail(MANAGER_EMAIL)).thenReturn(Optional.of(user));
        when(repository.findPasswordHash(MANAGER_ID)).thenReturn(Optional.of(hash));

        // Act + Assert
        InvalidLoginException ex = assertThrows(InvalidLoginException.class,
                () -> service.login(MANAGER_EMAIL, WRONG_PASSWORD));

        assertEquals(UserService.INVALID_LOGIN, ex.getMessage());
    }

    /**
     * An unknown e-mail → the same message as a wrong password, so it doesn't reveal which e-mails exist.
     */
    @Test
    void login_unknownEmail_throwsSameMessageAsWrongPassword() {
        // Arrange: no user has this e-mail
        when(repository.findByEmail(UNKNOWN_EMAIL)).thenReturn(Optional.empty());

        // Act + Assert
        InvalidLoginException ex = assertThrows(InvalidLoginException.class,
                () -> service.login(UNKNOWN_EMAIL, VALID_PASSWORD));

        assertEquals(UserService.INVALID_LOGIN, ex.getMessage());
        verify(repository, never()).findPasswordHash(anyInt());
    }

    /** Login fails with the normal message when the user's password hash can't be found. */
    @Test
    void login_hashMissing_throws() {
        // Arrange: the e-mail finds a user, but the hash is gone (deleted between the two queries)
        User user = new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER);
        when(repository.findByEmail(MANAGER_EMAIL)).thenReturn(Optional.of(user));
        when(repository.findPasswordHash(MANAGER_ID)).thenReturn(Optional.empty());

        // Act + Assert
        InvalidLoginException ex = assertThrows(InvalidLoginException.class,
                () -> service.login(MANAGER_EMAIL, VALID_PASSWORD));

        assertEquals(UserService.INVALID_LOGIN, ex.getMessage());
    }

    // ---------- getEmployees / getEmployee: the Medarbejdere page ----------

    /**
     * An employee asks for the list → ForbiddenException, and the repository is never asked.
     */
    @Test
    void getEmployees_employee_throwsForbiddenAndTouchesNothing() {
        // Act + Assert
        assertThrows(ForbiddenException.class, () -> service.getEmployees(Role.EMPLOYEE));
        verifyNoInteractions(repository);
    }

    /**
     * A manager asks for the list → exactly what the repository returns.
     */
    @Test
    void getEmployees_manager_returnsRepositoryList() {
        // Arrange
        List<EmployeeSummary> users = List.of(
                new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE),
                new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER));
        when(repository.findAllSummaries()).thenReturn(users);

        // Act
        List<EmployeeSummary> result = service.getEmployees(Role.MANAGER);

        // Assert
        assertEquals(users, result);
    }

    /**
     * An employee asks for one user → ForbiddenException, and the repository is never asked.
     */
    @Test
    void getEmployee_employee_throwsForbiddenAndTouchesNothing() {
        // Act + Assert
        assertThrows(ForbiddenException.class, () -> service.getEmployee(Role.EMPLOYEE, EMPLOYEE_ID));
        verifyNoInteractions(repository);
    }

    /**
     * A manager asks for an existing user → that user.
     */
    @Test
    void getEmployee_existingId_returnsUser() {
        // Arrange
        EmployeeSummary employee = new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        when(repository.findSummaryById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));

        // Act
        EmployeeSummary result = service.getEmployee(Role.MANAGER, EMPLOYEE_ID);

        // Assert
        assertEquals(employee, result);
    }

    /**
     * A manager asks for an id no user has → NotFoundException with "Medarbejderen findes ikke."
     */
    @Test
    void getEmployee_unknownId_throwsNotFound() {
        // Arrange
        when(repository.findSummaryById(UNKNOWN_USER_ID)).thenReturn(Optional.empty());

        // Act + Assert
        NotFoundException ex = assertThrows(NotFoundException.class,
                () -> service.getEmployee(Role.MANAGER, UNKNOWN_USER_ID));
        assertEquals(UserService.EMPLOYEE_NOT_FOUND, ex.getMessage());
    }

    // =====================================================================
    // US14: competences
    // =====================================================================

    private static final Competence FRONTEND = new Competence(3, "Frontend");
    private static final Competence TEST = new Competence(5, "Test");

    /** The shared list holds Frontend and Test. */
    private void givenCompetenceList() {
        when(competenceRepository.findAll()).thenReturn(List.of(FRONTEND, TEST));
    }

    /** Mads exists and is an employee. */
    private void givenEmployeeExists() {
        when(repository.findSummaryById(EMPLOYEE_ID))
                .thenReturn(Optional.of(new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE)));
    }

    // ---------- setCompetences ----------

    /**
     * Competences from the list → the employee's set is replaced with them.
     */
    @Test
    void setCompetences_validIds_replacesSet() {
        // Arrange
        givenEmployeeExists();
        givenCompetenceList();

        // Act
        service.setCompetences(Role.MANAGER, EMPLOYEE_ID, List.of(FRONTEND.getId(), TEST.getId()));

        // Assert
        verify(competenceRepository).replaceForUser(EMPLOYEE_ID, List.of(FRONTEND.getId(), TEST.getId()));
    }

    /**
     * The same id twice and an empty entry → saved once, without the empty entry.
     */
    @Test
    void setCompetences_duplicatesAndNulls_areCleanedAway() {
        // Arrange
        givenEmployeeExists();
        givenCompetenceList();

        // Act
        service.setCompetences(Role.MANAGER, EMPLOYEE_ID, Arrays.asList(TEST.getId(), null, TEST.getId()));

        // Assert
        verify(competenceRepository).replaceForUser(EMPLOYEE_ID, List.of(TEST.getId()));
    }

    /**
     * No box ticked (null) → all the employee's competences are removed.
     */
    @Test
    void setCompetences_null_removesAll() {
        // Arrange
        givenEmployeeExists();

        // Act
        service.setCompetences(Role.MANAGER, EMPLOYEE_ID, null);

        // Assert
        verify(competenceRepository).replaceForUser(EMPLOYEE_ID, List.of());
    }

    /**
     * An employee tries to change competences → ForbiddenException, and nothing is looked up or saved.
     */
    @Test
    void setCompetences_employeeRole_throwsForbiddenAndSavesNothing() {
        // Act + Assert
        assertThrows(ForbiddenException.class,
                () -> service.setCompetences(Role.EMPLOYEE, EMPLOYEE_ID, List.of(TEST.getId())));
        verifyNoInteractions(repository, competenceRepository);
    }

    /**
     * A user that doesn't exist → NotFoundException, and nothing is saved.
     */
    @Test
    void setCompetences_unknownUser_throwsNotFoundAndSavesNothing() {
        // Arrange
        when(repository.findSummaryById(UNKNOWN_USER_ID)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class,
                () -> service.setCompetences(Role.MANAGER, UNKNOWN_USER_ID, List.of(TEST.getId())));
        verifyNoInteractions(competenceRepository);
    }

    /**
     * A manager → rejected, because only employees have competences; nothing is saved.
     */
    @Test
    void setCompetences_managerUser_throwsInvalidAndSavesNothing() {
        // Arrange
        when(repository.findSummaryById(MANAGER_ID))
                .thenReturn(Optional.of(new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER)));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.setCompetences(Role.MANAGER, MANAGER_ID, List.of(TEST.getId())));
        assertEquals(UserService.NOT_AN_EMPLOYEE, e.getMessage());
        verifyNoInteractions(competenceRepository);
    }

    /**
     * A manager with nothing ticked (what the edit panel sends for a manager) → accepted, and nothing is saved.
     */
    @ParameterizedTest
    @NullAndEmptySource
    void setCompetences_managerUserWithNoIds_doesNothing(List<Integer> noIds) {
        // Arrange
        when(repository.findSummaryById(MANAGER_ID))
                .thenReturn(Optional.of(new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER)));

        // Act
        assertDoesNotThrow(() -> service.setCompetences(Role.MANAGER, MANAGER_ID, noIds));

        // Assert
        verifyNoInteractions(competenceRepository);
    }

    /**
     * An id that isn't in the list → rejected with a message instead of a database error; nothing is saved.
     */
    @Test
    void setCompetences_idNotInList_throwsInvalidAndSavesNothing() {
        // Arrange
        givenEmployeeExists();
        givenCompetenceList();

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.setCompetences(Role.MANAGER, EMPLOYEE_ID, List.of(TEST.getId(), 999)));
        assertEquals(UserService.COMPETENCE_NOT_IN_LIST, e.getMessage());
        verify(competenceRepository, never()).replaceForUser(anyInt(), any());
    }

    // ---------- updateEmployee (US18) ----------

    /**
     * Valid input → name and e-mail are cleaned and saved, and the ticked competences replace the old ones.
     */
    @Test
    void updateEmployee_validInput_savesCleanedValuesAndCompetences() {
        // Arrange
        givenEmployeeExists();
        givenCompetenceList();
        when(repository.findByEmail(NEW_EMPLOYEE_EMAIL)).thenReturn(Optional.empty());

        // Act
        service.updateEmployee(Role.MANAGER, EMPLOYEE_ID, "  " + NEW_EMPLOYEE_NAME + "  ",
                " " + NEW_EMPLOYEE_EMAIL.toUpperCase() + " ", List.of(FRONTEND.getId()), EmployeeSummary.DEFAULT_WEEKLY_HOURS);

        // Assert
        verify(repository).updateDetails(EMPLOYEE_ID, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, EmployeeSummary.DEFAULT_WEEKLY_HOURS);
        verify(competenceRepository).replaceForUser(EMPLOYEE_ID, List.of(FRONTEND.getId()));
    }

    /**
     * The employee keeps their own e-mail → not rejected as "in use" (AC5).
     */
    @Test
    void updateEmployee_ownEmail_isNotTaken() {
        // Arrange
        givenEmployeeExists();
        when(repository.findByEmail(EMPLOYEE_EMAIL))
                .thenReturn(Optional.of(new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE)));

        // Act
        service.updateEmployee(Role.MANAGER, EMPLOYEE_ID, NEW_EMPLOYEE_NAME, EMPLOYEE_EMAIL, null, EmployeeSummary.DEFAULT_WEEKLY_HOURS);

        // Assert
        verify(repository).updateDetails(EMPLOYEE_ID, NEW_EMPLOYEE_NAME, EMPLOYEE_EMAIL, EmployeeSummary.DEFAULT_WEEKLY_HOURS);
    }

    /**
     * Another user has the e-mail → rejected with the "in use" message, and nothing is saved (AC4).
     */
    @Test
    void updateEmployee_emailOfAnotherUser_throwsTakenAndSavesNothing() {
        // Arrange
        givenEmployeeExists();
        when(repository.findByEmail(MANAGER_EMAIL))
                .thenReturn(Optional.of(new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER)));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.updateEmployee(Role.MANAGER, EMPLOYEE_ID, EMPLOYEE_NAME, MANAGER_EMAIL, null, EmployeeSummary.DEFAULT_WEEKLY_HOURS));
        assertEquals(UserService.EMAIL_TAKEN, e.getMessage());
        verify(repository, never()).updateDetails(anyInt(), anyString(), anyString(), anyInt());
        verifyNoInteractions(competenceRepository);
    }

    /**
     * Two managers save the same e-mail at the same time → the UNIQUE rule's error becomes the "in use" message.
     */
    @Test
    void updateEmployee_duplicateAtTheSameTime_throwsTaken() {
        // Arrange
        givenEmployeeExists();
        when(repository.findByEmail(NEW_EMPLOYEE_EMAIL)).thenReturn(Optional.empty());
        doThrow(new DataIntegrityViolationException("duplicate"))
                .when(repository).updateDetails(EMPLOYEE_ID, EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, EmployeeSummary.DEFAULT_WEEKLY_HOURS);

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.updateEmployee(Role.MANAGER, EMPLOYEE_ID, EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, null, EmployeeSummary.DEFAULT_WEEKLY_HOURS));
        assertEquals(UserService.EMAIL_TAKEN, e.getMessage());
        verifyNoInteractions(competenceRepository);
    }

    /**
     * Invalid input → the same messages as when an employee is created, and nothing is saved (AC3).
     * The rules themselves are tested in detail under createEmployee; this shows the edit uses them.
     */
    @Test
    void updateEmployee_blankName_throwsNameRequiredAndSavesNothing() {
        // Arrange
        givenEmployeeExists();

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.updateEmployee(Role.MANAGER, EMPLOYEE_ID, "   ", EMPLOYEE_EMAIL, null, EmployeeSummary.DEFAULT_WEEKLY_HOURS));
        assertEquals(UserService.NAME_REQUIRED, e.getMessage());
        verify(repository, never()).updateDetails(anyInt(), anyString(), anyString(), anyInt());
    }

    /**
     * An e-mail without a domain → the format message, and nothing is saved (AC3).
     */
    @Test
    void updateEmployee_invalidEmail_throwsEmailInvalidAndSavesNothing() {
        // Arrange
        givenEmployeeExists();

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.updateEmployee(Role.MANAGER, EMPLOYEE_ID, EMPLOYEE_NAME, "mads@", null, EmployeeSummary.DEFAULT_WEEKLY_HOURS));
        assertEquals(UserService.EMAIL_INVALID, e.getMessage());
        verify(repository, never()).updateDetails(anyInt(), anyString(), anyString(), anyInt());
    }

    /**
     * An employee tries to edit a user → ForbiddenException, and nothing is looked up or saved (AC6).
     */
    @Test
    void updateEmployee_employeeRole_throwsForbiddenAndSavesNothing() {
        // Act + Assert
        assertThrows(ForbiddenException.class,
                () -> service.updateEmployee(Role.EMPLOYEE, EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, null, EmployeeSummary.DEFAULT_WEEKLY_HOURS));
        verifyNoInteractions(repository, competenceRepository);
    }

    /**
     * A user that doesn't exist → NotFoundException, and nothing is saved (AC7).
     */
    @Test
    void updateEmployee_unknownUser_throwsNotFoundAndSavesNothing() {
        // Arrange
        when(repository.findSummaryById(UNKNOWN_USER_ID)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class,
                () -> service.updateEmployee(Role.MANAGER, UNKNOWN_USER_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, null, EmployeeSummary.DEFAULT_WEEKLY_HOURS));
        verify(repository, never()).updateDetails(anyInt(), anyString(), anyString(), anyInt());
    }

    /**
     * A manager is edited (the panel sends no competences) → name and e-mail are saved,
     * and the competences are left alone.
     */
    @Test
    void updateEmployee_manager_savesWithoutTouchingCompetences() {
        // Arrange
        when(repository.findSummaryById(MANAGER_ID))
                .thenReturn(Optional.of(new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER)));
        when(repository.findByEmail(MANAGER_EMAIL))
                .thenReturn(Optional.of(new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER)));

        // Act
        service.updateEmployee(Role.MANAGER, MANAGER_ID, "Lea Ny", MANAGER_EMAIL, null, EmployeeSummary.DEFAULT_WEEKLY_HOURS);

        // Assert
        verify(repository).updateDetails(MANAGER_ID, "Lea Ny", MANAGER_EMAIL, EmployeeSummary.DEFAULT_WEEKLY_HOURS);
        verifyNoInteractions(competenceRepository);
    }

    // ---------- deleteEmployee (US19) ----------

    /**
     * A manager deletes an employee → the employee is deleted (AC2).
     */
    @Test
    void deleteEmployee_employee_isDeleted() {
        // Arrange
        givenEmployeeExists();

        // Act
        service.deleteEmployee(Role.MANAGER, MANAGER_ID, EMPLOYEE_ID);

        // Assert
        verify(repository).deleteById(EMPLOYEE_ID);
    }

    /**
     * The manager tries to delete themselves (e.g. by a hand-made POST) → rejected, nothing is deleted (AC5).
     */
    @Test
    void deleteEmployee_self_throwsAndDeletesNothing() {
        // Arrange
        when(repository.findSummaryById(MANAGER_ID))
                .thenReturn(Optional.of(new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER)));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.deleteEmployee(Role.MANAGER, MANAGER_ID, MANAGER_ID));
        assertEquals(UserService.CANNOT_DELETE_SELF, e.getMessage());
        verify(repository, never()).deleteById(anyInt());
    }

    /**
     * Another project manager → rejected with an explaining message, nothing is deleted (AC6).
     */
    @Test
    void deleteEmployee_otherManager_throwsAndDeletesNothing() {
        // Arrange: someone else is logged in, so it's not the self-check that stops it
        int otherManagerId = 50;
        when(repository.findSummaryById(MANAGER_ID))
                .thenReturn(Optional.of(new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER)));

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.deleteEmployee(Role.MANAGER, otherManagerId, MANAGER_ID));
        assertEquals(UserService.CANNOT_DELETE_MANAGER, e.getMessage());
        verify(repository, never()).deleteById(anyInt());
    }

    /**
     * An employee tries to delete a user → ForbiddenException, nothing is looked up or deleted (AC7).
     */
    @Test
    void deleteEmployee_employeeRole_throwsForbiddenAndDeletesNothing() {
        // Act + Assert
        assertThrows(ForbiddenException.class,
                () -> service.deleteEmployee(Role.EMPLOYEE, EMPLOYEE_ID, EMPLOYEE_ID));
        verifyNoInteractions(repository);
    }

    /**
     * A user that doesn't exist → NotFoundException, nothing is deleted (AC8).
     */
    @Test
    void deleteEmployee_unknownUser_throwsNotFound() {
        // Arrange
        when(repository.findSummaryById(UNKNOWN_USER_ID)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class,
                () -> service.deleteEmployee(Role.MANAGER, MANAGER_ID, UNKNOWN_USER_ID));
        verify(repository, never()).deleteById(anyInt());
    }

    // ---------- competences on the employees and on create ----------

    /**
     * The Medarbejdere list → every employee's competences, read in one query for all of them.
     */
    @Test
    void getEmployees_addsCompetencesInOneQuery() {
        // Arrange: Mads has Frontend; Lea has none
        EmployeeSummary mads = new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        EmployeeSummary lea = new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER);
        when(repository.findAllSummaries()).thenReturn(List.of(mads, lea));
        when(competenceRepository.findByUserIds(List.of(EMPLOYEE_ID, MANAGER_ID)))
                .thenReturn(Map.of(EMPLOYEE_ID, List.of(FRONTEND)));

        // Act
        service.getEmployees(Role.MANAGER);

        // Assert
        assertEquals(List.of(FRONTEND), mads.getCompetences());
        assertEquals(List.of(), lea.getCompetences());
        verify(competenceRepository, times(1)).findByUserIds(any());
    }

    /**
     * A new employee with ticked competences → saved, then given the competences.
     */
    @Test
    void createEmployee_withCompetences_savesThem() {
        // Arrange: the e-mail is free before saving, and the new user has id 7 after
        givenCompetenceList();
        User saved = new User(7, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, Role.EMPLOYEE);
        when(repository.findByEmail(NEW_EMPLOYEE_EMAIL)).thenReturn(Optional.empty(), Optional.of(saved));

        // Act
        service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(TEST.getId()), EmployeeSummary.DEFAULT_WEEKLY_HOURS);

        // Assert
        verify(repository).save(eq(NEW_EMPLOYEE_NAME), eq(NEW_EMPLOYEE_EMAIL), anyString(), eq(Role.EMPLOYEE), eq(EmployeeSummary.DEFAULT_WEEKLY_HOURS));
        verify(competenceRepository).replaceForUser(7, List.of(TEST.getId()));
    }

    /**
     * A ticked competence that isn't in the list → rejected before the employee is saved.
     */
    @Test
    void createEmployee_competenceNotInList_throwsAndSavesNothing() {
        // Arrange
        givenCompetenceList();

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(999), EmployeeSummary.DEFAULT_WEEKLY_HOURS));
        assertEquals(UserService.COMPETENCE_NOT_IN_LIST, e.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(), anyInt());
    }

    // ---------- US15: one competence, e.g. the one a task requires ----------

    /** No competence (null) → accepted, and the list isn't even read. */
    @Test
    void requireCompetenceInList_null_acceptsWithoutLookup() {
        // Act + Assert
        assertDoesNotThrow(() -> service.requireCompetenceInList(null));
        verifyNoInteractions(competenceRepository);
    }

    /** An id from the list → accepted. */
    @Test
    void requireCompetenceInList_idInList_accepts() {
        // Arrange
        givenCompetenceList();

        // Act + Assert
        assertDoesNotThrow(() -> service.requireCompetenceInList(FRONTEND.getId()));
    }

    /** An id that isn't in the list → the same message as for an employee's competences. */
    @Test
    void requireCompetenceInList_unknownId_throwsInvalid() {
        // Arrange
        givenCompetenceList();

        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> service.requireCompetenceInList(999));
        assertEquals(UserService.COMPETENCE_NOT_IN_LIST, e.getMessage());
    }

    // =====================================================================
    // Medarbejdere page: the tasks each employee is assigned to
    // =====================================================================

    /** Task 1, "Skitser af checkout-flow", not started. */
    private static Task sketchTask() {
        return new Task(1, 1, null, "Skitser af checkout-flow", null, 16, LocalDate.of(2027, 3, 10),
                WorkStatus.NOT_STARTED);
    }

    private static EmployeeSummary mads() {
        return new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
    }

    private static EmployeeSummary lea() {
        return new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER);
    }

    /** The list → the employees' tasks in one query, with only the employees' ids; Lea (manager) keeps none. */
    @Test
    void getEmployees_addsAssignedTasksInOneQueryForEmployeesOnly() {
        // Arrange: Mads is on task 1; Lea is a manager
        EmployeeSummary mads = mads();
        EmployeeSummary lea = lea();
        when(repository.findAllSummaries()).thenReturn(List.of(mads, lea));
        when(taskAssignmentRepository.findTasksByUserIds(List.of(EMPLOYEE_ID)))
                .thenReturn(Map.of(EMPLOYEE_ID, List.of(sketchTask())));

        // Act
        service.getEmployees(Role.MANAGER);

        // Assert
        assertEquals(1, mads.getActiveTaskCount());
        assertTrue(lea.getAssignedTasks().isEmpty());
        verify(taskAssignmentRepository, times(1)).findTasksByUserIds(any());
    }

    /** An employee with no tasks → not in the repository's map, so an empty list: "Ledig". */
    @Test
    void getEmployees_employeeWithoutTasks_isFree() {
        // Arrange
        EmployeeSummary mads = mads();
        when(repository.findAllSummaries()).thenReturn(List.of(mads));
        when(taskAssignmentRepository.findTasksByUserIds(List.of(EMPLOYEE_ID))).thenReturn(Map.of());

        // Act
        service.getEmployees(Role.MANAGER);

        // Assert
        assertTrue(mads.getAssignedTasks().isEmpty());
        assertTrue(mads.isFree());
    }

    /** One employee for the edit panel or the delete dialog → their tasks are added too. */
    @Test
    void getEmployee_employee_addsAssignedTasks() {
        // Arrange
        when(repository.findSummaryById(EMPLOYEE_ID)).thenReturn(Optional.of(mads()));
        when(taskAssignmentRepository.findTasksByUserIds(List.of(EMPLOYEE_ID)))
                .thenReturn(Map.of(EMPLOYEE_ID, List.of(sketchTask())));

        // Act
        EmployeeSummary result = service.getEmployee(Role.MANAGER, EMPLOYEE_ID);

        // Assert
        assertEquals(List.of(1), result.getAssignedTasks().stream().map(Task::getId).toList());
    }

    /** A manager's edit panel → no task lookup at all, because managers can't be assigned. */
    @Test
    void getEmployee_manager_makesNoTaskLookup() {
        // Arrange
        when(repository.findSummaryById(MANAGER_ID)).thenReturn(Optional.of(lea()));

        // Act
        EmployeeSummary result = service.getEmployee(Role.MANAGER, MANAGER_ID);

        // Assert
        assertTrue(result.getAssignedTasks().isEmpty());
        verifyNoInteractions(taskAssignmentRepository);
    }

    // =====================================================================
    // US16: weekly hours (capacity)
    // =====================================================================

    /** An empty "Timer pr. uge" → the message, and nothing is saved. */
    @Test
    void createEmployee_noWeeklyHours_throwsAndSavesNothing() {
        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class, () -> service.createEmployee(
                Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), null));
        assertEquals(UserService.WEEKLY_HOURS_REQUIRED, e.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(), anyInt());
    }

    /** Hours outside 0–60 → the message, and nothing is saved. */
    @ParameterizedTest
    @ValueSource(ints = {-1, 61})
    void createEmployee_weeklyHoursOutOfRange_throwsAndSavesNothing(int hours) {
        // Act + Assert
        InvalidInputException e = assertThrows(InvalidInputException.class, () -> service.createEmployee(
                Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), hours));
        assertEquals(UserService.WEEKLY_HOURS_OUT_OF_RANGE, e.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(), anyInt());
    }

    /** 0 hours (away, e.g. on holiday) is allowed and saved. */
    @Test
    void createEmployee_zeroWeeklyHours_isSaved() {
        // Arrange
        when(repository.findByEmail(NEW_EMPLOYEE_EMAIL)).thenReturn(Optional.empty());

        // Act
        service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD, List.of(), 0);

        // Assert
        verify(repository).save(eq(NEW_EMPLOYEE_NAME), eq(NEW_EMPLOYEE_EMAIL), anyString(), eq(Role.EMPLOYEE), eq(0));
    }

    /** Editing Mads with 30 hours → saved with his name and e-mail. */
    @Test
    void updateEmployee_employeeWeeklyHours_areSaved() {
        // Arrange
        when(repository.findSummaryById(EMPLOYEE_ID))
                .thenReturn(Optional.of(new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE)));
        when(repository.findByEmail(EMPLOYEE_EMAIL)).thenReturn(Optional.empty());

        // Act
        service.updateEmployee(Role.MANAGER, EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, List.of(), 30);

        // Assert
        verify(repository).updateDetails(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, 30);
    }

    /** Editing a manager → the hours sent are ignored, even invalid ones, and the stored value is kept. */
    @Test
    void updateEmployee_manager_keepsStoredWeeklyHours() {
        // Arrange
        when(repository.findSummaryById(MANAGER_ID))
                .thenReturn(Optional.of(new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER)));
        when(repository.findByEmail(MANAGER_EMAIL)).thenReturn(Optional.empty());

        // Act
        service.updateEmployee(Role.MANAGER, MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, List.of(), 99);

        // Assert
        verify(repository).updateDetails(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, EmployeeSummary.DEFAULT_WEEKLY_HOURS);
    }

    // ---------- getOwnSummary (US16: "Min uge") ----------

    /** The logged-in user's own summary, with their weekly hours, and no role check. */
    @Test
    void getOwnSummary_existingUser_returnsIt() {
        // Arrange
        EmployeeSummary mads = new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        mads.setWeeklyHours(30);
        when(repository.findSummaryById(EMPLOYEE_ID)).thenReturn(Optional.of(mads));

        // Act
        EmployeeSummary result = service.getOwnSummary(EMPLOYEE_ID);

        // Assert
        assertEquals(30, result.getWeeklyHours());
    }

    /** An id no user has (e.g. deleted while logged in) → NotFoundException. */
    @Test
    void getOwnSummary_unknownUser_throwsNotFound() {
        // Arrange
        when(repository.findSummaryById(UNKNOWN_USER_ID)).thenReturn(Optional.empty());

        // Act + Assert
        assertThrows(NotFoundException.class, () -> service.getOwnSummary(UNKNOWN_USER_ID));
    }
}