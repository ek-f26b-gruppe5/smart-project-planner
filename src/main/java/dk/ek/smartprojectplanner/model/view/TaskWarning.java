package dk.ek.smartprojectplanner.model.view;

import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.Task;

import java.util.List;

/**
 * A task in the week that requires a competence, but doesn't have enough of it on it (US16, building on US15).
 * The dashboard lists it with a link to the task's Tildel page and suggests who could help.
 */
public class TaskWarning {

    /** Why the task is on the list. */
    public enum Reason {
        NOBODY_ASSIGNED("Ingen tildelt"),
        NOBODY_QUALIFIED("Ingen af de tildelte har kompetencen"),
        QUALIFIED_OVERLOADED("De tildelte med kompetencen er overbelastede");

        private final String text;

        Reason(String text) {
            this.text = text;
        }

        public String getText() {
            return text;
        }
    }

    private final Task task;
    private final Competence competence;
    private final Reason reason;
    private final List<EmployeeLoad> suggestions;

    /**
     * @param task        the task or subtask
     * @param competence  the competence it requires
     * @param reason      why it is on the list
     * @param suggestions employees with the competence and free hours this week, not on the task, most free first
     */
    public TaskWarning(Task task, Competence competence, Reason reason, List<EmployeeLoad> suggestions) {
        this.task = task;
        this.competence = competence;
        this.reason = reason;
        this.suggestions = suggestions;
    }

    public Task getTask() {
        return task;
    }

    public Competence getCompetence() {
        return competence;
    }

    public Reason getReason() {
        return reason;
    }

    /** Who could help: employees with the competence and free hours this week; empty if nobody can. */
    public List<EmployeeLoad> getSuggestions() {
        return suggestions;
    }
}