package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.exception.InvalidInputException;
import dk.ek.smartprojectplanner.exception.InvalidLoginException;
import dk.ek.smartprojectplanner.exception.NotFoundException;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.User;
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

import java.util.List;
import java.util.Optional;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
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
                () -> service.createEmployee(Role.EMPLOYEE, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD));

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
                () -> service.createEmployee(null, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD));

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
                () -> service.createEmployee(Role.EMPLOYEE, "", "ikke-en-email", "kort"));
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
        service.createEmployee(Role.MANAGER, "  " + NEW_EMPLOYEE_NAME + "  ", "  " + NEW_EMPLOYEE_EMAIL.toUpperCase() + " ", VALID_PASSWORD);

        // Assert
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(repository).save(eq(NEW_EMPLOYEE_NAME), eq(NEW_EMPLOYEE_EMAIL), hash.capture(), eq(Role.EMPLOYEE));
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
        service.createEmployee(Role.MANAGER, maxLengthName, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD);

        // Assert
        verify(repository).save(eq(maxLengthName), anyString(), anyString(), eq(Role.EMPLOYEE));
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
        service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, eightChars);

        // Assert
        verify(repository).save(eq(NEW_EMPLOYEE_NAME), eq(NEW_EMPLOYEE_EMAIL), anyString(), eq(Role.EMPLOYEE));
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
                () -> service.createEmployee(Role.MANAGER, name, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD));

        assertEquals(UserService.NAME_REQUIRED, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class));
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
                () -> service.createEmployee(Role.MANAGER, tooLongName, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD));

        assertEquals(UserService.NAME_TOO_LONG, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class));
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
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, email, VALID_PASSWORD));

        assertEquals(UserService.EMAIL_REQUIRED, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class));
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
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, tooLongEmail, VALID_PASSWORD));

        assertEquals(UserService.EMAIL_TOO_LONG, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class));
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
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, email, VALID_PASSWORD));

        assertEquals(UserService.EMAIL_INVALID, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class));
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
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, password));

        assertEquals(UserService.PASSWORD_REQUIRED, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class));
    }

    /**
     * A password well under 8 characters → "Adgangskoden skal være mindst 8 tegn." and nothing saved.
     */
    @Test
    void createEmployee_passwordTooShort_throwsAndDoesNotSave() {
        // Arrange: a manager, everything valid except the password is far too short

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, "kort"));

        assertEquals(UserService.PASSWORD_TOO_SHORT, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class));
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
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, sevenChars));

        assertEquals(UserService.PASSWORD_TOO_SHORT, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class));
    }

    /**
     * The e-mail already exists → "Der findes allerede en bruger med den e-mail." and nothing saved.
     */
    @Test
    void createEmployee_emailAlreadyTaken_throwsAndDoesNotSave() {
        // Arrange: the new employee is given an e-mail that an existing employee already has
        User existing = new User(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, "hash", Role.EMPLOYEE);
        when(repository.findByEmail(EMPLOYEE_EMAIL)).thenReturn(Optional.of(existing));

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, EMPLOYEE_EMAIL, VALID_PASSWORD));

        assertEquals(UserService.EMAIL_TAKEN, ex.getMessage());
        verify(repository, never()).save(anyString(), anyString(), anyString(), any(Role.class));
    }

    /**
     * The e-mail is free when checked but taken when saved (two at once) → "Der findes allerede en bruger med den e-mail."
     */
    @Test
    void createEmployee_emailTakenBetweenCheckAndSave_throwsEmailTaken() {
        // Arrange: findByEmail finds nothing, but the UNIQUE constraint rejects the INSERT
        when(repository.findByEmail(NEW_EMPLOYEE_EMAIL)).thenReturn(Optional.empty());
        doThrow(new DataIntegrityViolationException("Duplicate entry"))
                .when(repository).save(anyString(), anyString(), anyString(), any(Role.class));

        // Act + Assert
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> service.createEmployee(Role.MANAGER, NEW_EMPLOYEE_NAME, NEW_EMPLOYEE_EMAIL, VALID_PASSWORD));

        assertEquals(UserService.EMAIL_TAKEN, ex.getMessage());
    }

    // ---------- login ----------

    /**
     * The right password, with the e-mail typed with spaces and capitals → the user is returned.
     */
    @Test
    void login_correctPassword_returnsUser() {
        // Arrange: a user with a known password
        User user = new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, passwordEncoder.encode(VALID_PASSWORD), Role.MANAGER);
        when(repository.findByEmail(MANAGER_EMAIL)).thenReturn(Optional.of(user));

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
        // Arrange: a user with a known password
        User user = new User(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, passwordEncoder.encode(VALID_PASSWORD), Role.MANAGER);
        when(repository.findByEmail(MANAGER_EMAIL)).thenReturn(Optional.of(user));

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
}