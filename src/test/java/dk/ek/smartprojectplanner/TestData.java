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

    /** Another manager, not in h2init.sql: owns none of the test projects (F2 access tests). */
    public static final int OTHER_MANAGER_ID = 3;

    /** An id no user has. */
    public static final int UNKNOWN_USER_ID = 999;

    /** An e-mail no user has. */
    public static final String UNKNOWN_EMAIL = "ukendt@example.com";

    // ---------- passwords ----------

    /** Meets every password rule. */
    public static final String VALID_PASSWORD = "Kodeord123";

    /** The password hash both users have in h2init.sql. */
    public static final String SEEDED_PASSWORD_HASH = "hash";

    /** Valid format, but not the user's password. */
    public static final String WRONG_PASSWORD = "Forkert123";

    // ---------- project ----------

    /** The project in h2init.sql, owned by the manager. */
    public static final int PROJECT_ID = 1;
    public static final String PROJECT_NAME = "Ny webshop";
    public static final String PROJECT_DESCRIPTION = "Redesign af kundens webshop med ny checkout";
    public static final LocalDate START = LocalDate.of(2027, 3, 1);
    public static final LocalDate DEADLINE = LocalDate.of(2027, 5, 28);

    // ---------- subprojects ----------

    /** The two subprojects of the webshop project in h2init.sql, in this order. */
    public static final String DESIGN_SUBPROJECT_NAME = "Design og prototype";
    public static final String CHECKOUT_SUBPROJECT_NAME = "Udvikling af checkout";

    /** A subproject that is not created yet: not in h2init.sql. */
    public static final String NEW_SUBPROJECT_NAME = "Test og lancering";

    // ---------- tasks ----------

    /** The design subproject in h2init.sql (01.03.2027–20.03.2027); it has the two tasks below. */
    public static final int DESIGN_SUBPROJECT_ID = 1;

    /** The two tasks of the design subproject in h2init.sql, in this order. */
    public static final String SKETCH_TASK_NAME = "Skitser af checkout-flow";
    public static final String USER_TEST_TASK_NAME = "Brugertest af prototype";

    /** A task that is not created yet: not in h2init.sql. */
    public static final String NEW_TASK_NAME = "Wireframes af kurven";
}