package dk.ek.smartprojectplanner.model;

import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * A task in a subproject, with its estimated hours.
 * A task with parentTaskId null is a task; a task with parentTaskId set is a subtask of that task.
 */
public class Task {

    private Integer id;
    private Integer subProjectId;
    private Integer parentTaskId;
    private String name;
    private String description;
    private Integer hours;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)   // <input type="date"> sends 2027-03-10
    private LocalDate deadline;

    private SubProjectStatus status;

    /** The competence the task requires (US15); null if it requires none. Not in the constructor, as most tasks have none. */
    private Integer competenceId;

    /** Empty constructor, so Spring can bind the form fields through the setters. */
    public Task() {}

    /**
     * Full constructor, used when building a task from a database row or in tests.
     *
     * @param id           the task's id; null for a task that isn't saved yet
     * @param subProjectId the subproject the task belongs to
     * @param parentTaskId the parent task's id; null if this is a task, not a subtask
     * @param name         the task's name
     * @param description  an optional description; may be null
     * @param hours        the estimated hours
     * @param deadline     the task's deadline
     * @param status       the task's status
     */
    public Task(Integer id, Integer subProjectId, Integer parentTaskId, String name, String description,
                Integer hours, LocalDate deadline, SubProjectStatus status) {
        this.id = id;
        this.subProjectId = subProjectId;
        this.parentTaskId = parentTaskId;
        this.name = name;
        this.description = description;
        this.hours = hours;
        this.deadline = deadline;
        this.status = status;
    }

    /* Getters & setters */
    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public Integer getSubProjectId() { return subProjectId; }
    public void setSubProjectId(Integer subProjectId) { this.subProjectId = subProjectId; }
    public Integer getParentTaskId() { return parentTaskId; }
    public void setParentTaskId(Integer parentTaskId) { this.parentTaskId = parentTaskId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Integer getHours() { return hours; }
    public void setHours(Integer hours) { this.hours = hours; }
    public LocalDate getDeadline() { return deadline; }
    public void setDeadline(LocalDate deadline) { this.deadline = deadline; }
    public SubProjectStatus getStatus() { return status; }
    public void setStatus(SubProjectStatus status) { this.status = status; }
    public Integer getCompetenceId() { return competenceId; }
    public void setCompetenceId(Integer competenceId) { this.competenceId = competenceId; }
}