package dk.ek.smartprojectplanner.model.view;

import java.time.LocalDate;
import java.util.List;

/**
 * The employee's own week on the dashboard (US16): their hours against their capacity, and the tasks
 * that fill the week. The same week rules as the manager's workload, from {@link WeekView}.
 */
public class MyWeek extends WeekView {
    private final EmployeeLoad load;
    private final List<MyTask> tasks;

    /**
     * @param monday      the Monday of the week
     * @param from        the period's first day: today in the current week, otherwise the Monday
     * @param to          the period's last day, the week's Friday
     * @param current     whether this is the current week
     * @param load        the employee's hours against their capacity in the week
     * @param tasks       the tasks with hours in the week, earliest deadline first
     * @param nextWorkDay the first day after the week where the employee's open work starts; null if none
     */
    public MyWeek(LocalDate monday, LocalDate from, LocalDate to, boolean current,
                  EmployeeLoad load, List<MyTask> tasks, LocalDate nextWorkDay) {
        super(monday, from, to, current, nextWorkDay);
        this.load = load;
        this.tasks = tasks;
    }

    public EmployeeLoad getLoad() {
        return load;
    }

    public List<MyTask> getTasks() {
        return tasks;
    }

    /** No tasks with hours this week: the dashboard then shows a hint. */
    @Override
    public boolean isEmpty() {
        return tasks.isEmpty();
    }
}