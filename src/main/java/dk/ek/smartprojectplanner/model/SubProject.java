package dk.ek.smartprojectplanner.model;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;

/** SubClass of Project, must have a Project */
public class SubProject {

    private Integer id;
    private Integer projectId;
    private String name;
    private SubProjectStatus status;
    private Integer hours;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)   // <input type="date"> sends 2027-03-01
    private LocalDate startDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate deadline;

    /** Empty contructor for SpringBoot */
        public SubProject() {}

    /** Normal contructor */
    public SubProject(Integer id, Integer projectId, String name, SubProjectStatus status, Integer hours, LocalDate startDate, LocalDate deadline) {
        this.id = id;
        this.projectId = projectId;
        this.name = name;
        this.status = status;
        this.hours = hours;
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
    public Integer getHours() { return hours; }
    public void setHours(Integer hours) { this.hours = hours; }
    public LocalDate getDeadline() { return deadline; }
    public void setDeadline(LocalDate deadline) { this.deadline = deadline; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
}

