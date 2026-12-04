package dk.ek.smartprojectplanner.model;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;

/**
 * A part of a project, e.g. a phase. Has no hours of its own:
 * time estimates live on the tasks, so the subproject's hours are their sum.
 */
public class SubProject {

    private Integer id;
    private Integer projectId;
    private String name;
    private SubProjectStatus status;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)   // <input type="date"> sends 2027-03-01
    private LocalDate startDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate deadline;

    /** Empty contructor for SpringBoot */
        public SubProject() {}

    /** Normal contructor */
    public SubProject(Integer id, Integer projectId, String name, SubProjectStatus status, LocalDate startDate, LocalDate deadline) {
        this.id = id;
        this.projectId = projectId;
        this.name = name;
        this.status = status;
        this.startDate = startDate;
        this.deadline = deadline;
    }

    /** Getters & Setters */
    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public Integer getProjectId() { return projectId; }
    public void setProjectId(Integer projectId) { this.projectId = projectId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public SubProjectStatus getStatus() { return status; }
    public void setStatus(SubProjectStatus status) { this.status = status; }
    public LocalDate getDeadline() { return deadline; }
    public void setDeadline(LocalDate deadline) { this.deadline = deadline; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
}

