package dk.ek.smartprojectplanner.model;

import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The workload in one ISO week (US16): a row per employee and a row per competence.
 * For the current week the period runs from today (or Monday, if later) to Friday, so it only holds
 * the work that is left; a later week runs Monday to Friday.
 * The week and year are ISO: 1 January 2027 is in week 53 of 2026, so the year is the week-based year.
 */
public class Workload {
    private final LocalDate monday;
    private final LocalDate from;
    private final LocalDate to;
    private final boolean current;
    private final Map<Integer, EmployeeLoad> employees;
    private final List<CompetenceLoad> competences;
    private final List<TaskWarning> taskWarnings;
    private final LocalDate nextWorkDay;

    /**
     * @param monday      the Monday of the week
     * @param from        the period's first day: today in the current week, otherwise the Monday
     * @param to          the period's last day, the week's Friday
     * @param current     whether this is the current week (there is no earlier week to go back to)
     * @param employees   each employee's load by user id; managers are not in it
     * @param competences a row per competence in the list, sorted by name
     * @param taskWarnings the week's tasks that require a competence nobody on them has, earliest deadline first
     * @param nextWorkDay the first day after the week where open work starts, for the hint on an empty week;
     *                    null if there is none
     */
    public Workload(LocalDate monday, LocalDate from, LocalDate to, boolean current,
                    Map<Integer, EmployeeLoad> employees, List<CompetenceLoad> competences,
                    List<TaskWarning> taskWarnings, LocalDate nextWorkDay) {
        this.monday = monday;
        this.from = from;
        this.to = to;
        this.current = current;
        this.employees = employees;
        this.competences = competences;
        this.taskWarnings = taskWarnings;
        this.nextWorkDay = nextWorkDay;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    /** Whether this is the current week: the page then hides "← Forrige uge". */
    public boolean isCurrent() {
        return current;
    }

    /** The ISO week number, e.g. 51, for the heading "Uge 51". */
    public int getWeekNumber() {
        return weekOf(monday);
    }

    /** The ISO week-based year, e.g. 2026, which the week number belongs to. */
    public int getYear() {
        return yearOf(monday);
    }

    /** The previous week's number, for "← Forrige uge"; across New Year it is the old year's last week. */
    public int getPreviousWeek() {
        return weekOf(monday.minusWeeks(1));
    }

    public int getPreviousYear() {
        return yearOf(monday.minusWeeks(1));
    }

    /** The next week's number, for "Næste uge →"; after week 52 or 53 it is week 1 of the next year. */
    public int getNextWeek() {
        return weekOf(monday.plusWeeks(1));
    }

    public int getNextYear() {
        return yearOf(monday.plusWeeks(1));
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

    /** The tasks to act on: each requires a competence that nobody on it has. Earliest deadline first. */
    public List<TaskWarning> getTaskWarnings() {
        return taskWarnings;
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


    /** Whether the week has no work at all: no employee hours and no demand. The dashboard then shows a hint. */
    public boolean isEmpty() {
        return employees.values().stream().allMatch(load -> load.getHours() == 0)
                && competences.stream().allMatch(load -> load.getDemand() == 0);
    }

    /** Whether there is a later week with work, for the hint's link. */
    public boolean hasNextWork() {
        return nextWorkDay != null;
    }

    /** The ISO week where the next work starts; only meaningful when {@link #hasNextWork()}. */
    public int getNextWorkWeek() {
        return weekOf(nextWorkDay);
    }

    /** The ISO week-based year where the next work starts; only meaningful when {@link #hasNextWork()}. */
    public int getNextWorkYear() {
        return yearOf(nextWorkDay);
    }

    private static int weekOf(LocalDate day) {
        return day.get(WeekFields.ISO.weekOfWeekBasedYear());
    }

    private static int yearOf(LocalDate day) {
        return day.get(WeekFields.ISO.weekBasedYear());
    }
}