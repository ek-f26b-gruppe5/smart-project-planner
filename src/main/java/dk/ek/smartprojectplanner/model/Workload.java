package dk.ek.smartprojectplanner.model;

import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.List;
import java.util.Map;

/**
 * The workload in one period (US16): a row per employee and a row per competence.
 * The period runs from today (or Monday, if later) to Friday of the week, so it only holds the work that is left.
 */
public class Workload {
    private final LocalDate from;
    private final LocalDate to;
    private final Map<Integer, EmployeeLoad> employees;
    private final List<CompetenceLoad> competences;

    /**
     * @param from        the period's first day
     * @param to          the period's last day (a Friday)
     * @param employees   each employee's load by user id; managers are not in it
     * @param competences a row per competence in the list, sorted by name
     */
    public Workload(LocalDate from, LocalDate to, Map<Integer, EmployeeLoad> employees, List<CompetenceLoad> competences) {
        this.from = from;
        this.to = to;
        this.employees = employees;
        this.competences = competences;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** The ISO week number of the period, e.g. 51, for the heading "Uge 51". */
    public int getWeekNumber() {
        return to.get(WeekFields.ISO.weekOfWeekBasedYear());
    }

    /**
     * One employee's load.
     *
     * @param userId the employee's id
     * @return the load, or null for a manager
     */
    public EmployeeLoad getEmployee(int userId) {
        return employees.get(userId);
    }

    public Map<Integer, EmployeeLoad> getEmployees() {
        return employees;
    }

    public List<CompetenceLoad> getCompetences() {
        return competences;
    }
}