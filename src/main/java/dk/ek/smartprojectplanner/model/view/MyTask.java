package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.OpenTask;
import dk.ek.smartprojectplanner.model.Task;

import java.util.Locale;

/**
 * One row in the employee's "Min uge" (US16): a task or subtask they are assigned to, and their share
 * of its hours in the week. A task shared with others gives an even share, as in the manager's workload.
 */
public class MyTask {
    private static final Locale DANISH = Locale.forLanguageTag("da-DK");

    private final OpenTask work;
    private final double hours;

    /**
     * @param work  the task, with its project and competence
     * @param hours the employee's share of its hours in the week
     */
    public MyTask(OpenTask work, double hours) {
        this.work = work;
        this.hours = hours;
    }

    public Task getTask() {
        return work.getTask();
    }

    public int getProjectId() {
        return work.getProjectId();
    }

    public String getProjectName() {
        return work.getProjectName();
    }

    /** The required competence's name, or null if the task requires none. */
    public String getCompetenceName() {
        return work.getCompetenceName();
    }

    public double getHours() {
        return hours;
    }

    /** The week's hours as the page shows them, e.g. "7,5 t". */
    public String getHoursLabel() {
        return String.format(DANISH, "%.1f t", hours);
    }
}