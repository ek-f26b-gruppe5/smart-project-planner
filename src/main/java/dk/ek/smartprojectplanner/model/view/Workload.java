package dk.ek.smartprojectplanner.model.view;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The manager's workload in one ISO week (US16): a row per employee, a row per competence,
 * and the tasks that don't have enough of their competence on them. The week itself is in {@link WeekView}.
 */
public class Workload extends WeekView {
    private final Map<Integer, EmployeeLoad> employees;
    private final List<CompetenceLoad> competences;
    private final List<TaskWarning> taskWarnings;

    /**
     * @param monday       the Monday of the week
     * @param from         the period's first day: today in the current week, otherwise the Monday
     * @param to           the period's last day, the week's Friday
     * @param current      whether this is the current week
     * @param employees    each employee's load by user id; managers are not in it
     * @param competences  a row per competence in the list, sorted by name
     * @param taskWarnings the week's tasks that require a competence nobody on them has enough of, earliest deadline first
     * @param nextWorkDay  the first day after the week where open work starts; null if there is none
     */
    public Workload(LocalDate monday, LocalDate from, LocalDate to, boolean current,
                    Map<Integer, EmployeeLoad> employees, List<CompetenceLoad> competences,
                    List<TaskWarning> taskWarnings, LocalDate nextWorkDay) {
        super(monday, from, to, current, nextWorkDay);
        this.employees = employees;
        this.competences = competences;
        this.taskWarnings = taskWarnings;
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

    /** The tasks to act on: each requires a competence that nobody on it has enough of. Earliest deadline first. */
    public List<TaskWarning> getTaskWarnings() {
        return taskWarnings;
    }

    /**
     * The employees' rows for the dashboard, the most loaded first (hours ÷ capacity), so overload is at the top.
     * Equally loaded employees are sorted by name.
     *
     * @return a new list; changing it doesn't change the workload
     */
    public List<EmployeeLoad> getEmployeeRows() {
        List<EmployeeLoad> rows = new ArrayList<>(employees.values());
        rows.sort(Comparator.comparingDouble(EmployeeLoad::getUtilisation).reversed()
                .thenComparing(load -> load.getEmployee().getName()));
        return rows;
    }

    /** The number of employees over capacity, for the key number on the dashboard. */
    public long getOverloadedCount() {
        return employees.values().stream().filter(EmployeeLoad::isOverCapacity).count();
    }

    /**
     * The names of the employees over capacity, most loaded first, so the key number says who.
     *
     * @return e.g. "Tobias, Line"; empty if nobody is over
     */
    public String getOverloadedNames() {
        return String.join(", ", getEmployeeRows().stream()
                .filter(EmployeeLoad::isOverCapacity)
                .map(load -> load.getEmployee().getName())
                .toList());
    }

    /** No employee hours and no demand: the dashboard then shows a hint. */
    @Override
    public boolean isEmpty() {
        return employees.values().stream().allMatch(load -> load.getHours() == 0)
                && competences.stream().allMatch(load -> load.getDemand() == 0);
    }
}