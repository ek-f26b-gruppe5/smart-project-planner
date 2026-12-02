package dk.ek.smartprojectplanner;

import java.time.LocalDate;

/**
 * Shared test data: a small digital consultancy with one manager, one employee and one client project.
 * The names tell you the role (Lea Leder = manager, Mads Medarbejder = employee, Nina Ny = not created yet).
 * The manager and employee match the rows in h2init.sql, so unit and integration tests talk about the same people.
 * Values that describe a specific test case ("Baglæns", "kort", invalid e-mails) stay in the test itself.
 */
public final class TestData {

    private TestData() {
    }

    // ---------- people ----------

    public static final int MANAGER_ID = 1;
    public static final String MANAGER_NAME = "Lea Leder";
    public static final String MANAGER_EMAIL = "lea.leder@example.com";

    public static final int EMPLOYEE_ID = 2;
    public static final String EMPLOYEE_NAME = "Mads Medarbejder";
    public static final String EMPLOYEE_EMAIL = "mads.medarbejder@example.com";

    /** Someone the manager is about to create: not in h2init.sql. */
    public static final String NEW_EMPLOYEE_NAME = "Nina Ny";
    public static final String NEW_EMPLOYEE_EMAIL = "nina.ny@example.com";

    /** An e-mail no user has. */
    public static final String UNKNOWN_EMAIL = "ukendt@example.com";

    // ---------- passwords ----------

    /** Meets every password rule. */
    public static final String VALID_PASSWORD = "Kodeord123";

    /** Valid format, but not the user's password. */
    public static final String WRONG_PASSWORD = "Forkert123";

    // ---------- project ----------

    public static final String PROJECT_NAME = "Ny webshop";
    public static final String PROJECT_DESCRIPTION = "Redesign af kundens webshop med ny checkout";
    public static final LocalDate START = LocalDate.of(2027, 3, 1);
    public static final LocalDate DEADLINE = LocalDate.of(2027, 5, 28);
}
