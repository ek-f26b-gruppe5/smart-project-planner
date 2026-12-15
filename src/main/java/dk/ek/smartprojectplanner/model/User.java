package dk.ek.smartprojectplanner.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A user of the system: a manager or an employee (one row in app_user).
 * The password hash is left out on purpose: only UserRepository.findPasswordHash reads it, for login,
 * so a User, and so a page, can never carry it.
 * The competences (US14) and the assigned tasks are added by the service after the row is read (UserService),
 * because they come from other tables. The active tasks, the next deadline and "Ledig" are all worked out
 * from the assigned tasks, so the page's columns can never disagree.
 */
public class User {

    /** The capacity a user gets unless a manager sets another (US16): a full-time week, 5 × 7.4 hours. */
    public static final int DEFAULT_WEEKLY_HOURS = 37;

    private final int id;
    private final String name;
    private final String email;
    private final Role role;
    private List<Competence> competences = List.of();   // set by the service; empty for managers
    private List<Task> assignedTasks = List.of();        // set by the service; tasks and subtasks, finished ones too
    private int weeklyHours = DEFAULT_WEEKLY_HOURS;      // US16: read with the row; only used for employees

    public User(int id, String name, String email, Role role) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.role = role;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public Role getRole() {
        return role;
    }

    /** The employee's competences (US14), sorted by name; an empty list if none, or if the service hasn't added them. */
    public List<Competence> getCompetences() {
        return competences;
    }

    /**
     * Gives the summary its competences, read from employee_competence in one query for all employees.
     *
     * @param competences the competences, sorted by name; null counts as none
     */
    public void setCompetences(List<Competence> competences) {
        this.competences = competences == null ? List.of() : competences;
    }

    /** The hours per week the user can work (US16); 0 means unavailable, e.g. on holiday. */
    public int getWeeklyHours() {
        return weeklyHours;
    }

    /**
     * Sets the capacity read from app_user.weekly_hours. Not in the constructor, so the many places
     * that build a summary keep working, and get the default.
     *
     * @param weeklyHours the hours per week, 0–60 (the database checks the range)
     */
    public void setWeeklyHours(int weeklyHours) {
        this.weeklyHours = weeklyHours;
    }

    /** Every task and subtask the user is assigned to, finished ones too, earliest deadline first. */
    public List<Task> getAssignedTasks() {
        return assignedTasks;
    }

    /**
     * Gives the summary its assigned tasks, read from task_user in one query for all users.
     *
     * @param assignedTasks the tasks and subtasks, earliest deadline first; null counts as none
     */
    public void setAssignedTasks(List<Task> assignedTasks) {
        this.assignedTasks = assignedTasks == null ? List.of() : assignedTasks;
    }

    /**
     * The assigned tasks that aren't "Færdig". A task and a subtask both count, because the column gives
     * an overall picture of how busy the employee is (decision by Isak, 11.12).
     *
     * @return the active tasks, in the same order as the assigned tasks
     */
    public List<Task> getActiveTasks() {
        List<Task> active = new ArrayList<>();
        for (Task task : assignedTasks) {
            if (task.getStatus() != WorkStatus.DONE) {
                active.add(task);
            }
        }
        return active;
    }

    /** The number of active tasks, for the "Aktive opgaver" column. */
    public int getActiveTaskCount() {
        return getActiveTasks().size();
    }

    /**
     * The earliest deadline among the active tasks, for the "Næste deadline" column.
     *
     * @return the deadline, or null if there are no active tasks
     */
    public LocalDate getNextDeadline() {
        LocalDate next = null;
        for (Task task : getActiveTasks()) {
            if (next == null || task.getDeadline().isBefore(next)) {
                next = task.getDeadline();
            }
        }
        return next;
    }

    /** Whether the employee has no active tasks: "Ledig" on the page, otherwise "Tildelt". */
    public boolean isFree() {
        return getActiveTaskCount() == 0;
    }

    /**
     * The letters shown in the avatar: the first letter of the first two words ("Lea Leder" → "LL"),
     * or the first two letters of a one-word name ("Carla" → "CA").
     *
     * @return one or two upper-case letters, or an empty string if the name is blank
     */
    public String getInitials() {
        String[] words = name == null ? new String[0] : name.trim().split("\\s+");
        if (words.length == 0 || words[0].isEmpty()) {
            return "";
        }
        if (words.length == 1) {
            return words[0].substring(0, Math.min(2, words[0].length())).toUpperCase();
        }
        return (words[0].substring(0, 1) + words[1].substring(0, 1)).toUpperCase();
    }
}