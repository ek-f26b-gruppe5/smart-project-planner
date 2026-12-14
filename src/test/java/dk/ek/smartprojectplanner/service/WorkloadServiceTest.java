package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.exception.ForbiddenException;
import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.CompetenceLoad;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.OpenTask;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.SubProjectStatus;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.Workload;
import dk.ek.smartprojectplanner.repository.TaskAssignmentRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for WorkloadService (US16). The repositories and UserService are mocked; the real
 * DailyNeedCalculator is used with a fixed "today", so the spreading rule from US10 is the one tested.
 */
@ExtendWith(MockitoExtension.class)
class WorkloadServiceTest {

    private static final ZoneId COPENHAGEN = ZoneId.of("Europe/Copenhagen");
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 12, 16);
    private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 18);
    private static final LocalDate SUB_START = LocalDate.of(2026, 12, 1);

    private static final Competence UX_DESIGN = new Competence(2, "UX-design");
    private static final Competence FRONTEND = new Competence(3, "Frontend");
    private static final int CARLA_ID = 7;

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskAssignmentRepository taskAssignmentRepository;   // returns an empty map unless a test stubs it

    @Mock
    private UserService userService;   // owns the "only managers" rule; does nothing unless told to throw

    private final List<OpenTask> openWork = new ArrayList<>();
    private final Map<Integer, List<EmployeeSummary>> assignees = new HashMap<>();

    /** The service with "today" on the given date. */
    private WorkloadService serviceOn(LocalDate today) {
        Clock clock = Clock.fixed(today.atStartOfDay(COPENHAGEN).toInstant(), COPENHAGEN);
        return new WorkloadService(taskRepository, taskAssignmentRepository, userService,
                new DailyNeedCalculator(clock), clock);
    }

    /** Mads: employee, 37 hours, Frontend. */
    private static EmployeeSummary mads() {
        EmployeeSummary mads = new EmployeeSummary(EMPLOYEE_ID, EMPLOYEE_NAME, EMPLOYEE_EMAIL, Role.EMPLOYEE);
        mads.setCompetences(List.of(FRONTEND));
        return mads;
    }

    /** Carla: employee, 37 hours, Frontend and UX-design. */
    private static EmployeeSummary carla() {
        EmployeeSummary carla = new EmployeeSummary(CARLA_ID, "Carla", "carla@example.com", Role.EMPLOYEE);
        carla.setCompetences(List.of(FRONTEND, UX_DESIGN));
        return carla;
    }

    /** Lea: manager, never a row of her own. */
    private static EmployeeSummary lea() {
        return new EmployeeSummary(MANAGER_ID, MANAGER_NAME, MANAGER_EMAIL, Role.MANAGER);
    }

    /** An open task due this Friday, requiring the competence (null for none), assigned to the given people. */
    private void givenTask(int id, int hours, Competence competence, EmployeeSummary... people) {
        Task task = new Task(id, 1, null, "Opgave " + id, null, hours, FRIDAY, SubProjectStatus.IN_PROGRESS);
        task.setCompetenceId(competence == null ? null : competence.getId());
        openWork.add(new OpenTask(task, SUB_START));
        if (people.length > 0) {
            assignees.put(id, List.of(people));
        }
    }

    /** The open work, its assignees and the competence list (UX-design, Frontend) are what the tests set up. */
    private Workload workloadOn(LocalDate today, List<EmployeeSummary> employees) {
        when(taskRepository.findOpenWork()).thenReturn(openWork);
        lenient().when(taskAssignmentRepository.findAssignees(any())).thenReturn(assignees);
        when(userService.getCompetenceList(Role.MANAGER)).thenReturn(List.of(FRONTEND, UX_DESIGN));
        return serviceOn(today).getThisWeek(Role.MANAGER, employees);
    }

    /** The row for one competence. */
    private static CompetenceLoad row(Workload workload, Competence competence) {
        return workload.getCompetences().stream()
                .filter(c -> c.getCompetence().equals(competence)).findFirst().orElseThrow();
    }

    // ---------- employees ----------

    /** A 20-hour task this week shared by Mads and Carla → 10 hours each. */
    @Test
    void getThisWeek_sharedTask_isSplitBetweenAssignees() {
        // Arrange
        givenTask(1, 20, UX_DESIGN, mads(), carla());

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla()));

        // Assert
        assertEquals(10.0, workload.getEmployee(EMPLOYEE_ID).getHours(), 0.001);
        assertEquals(10.0, workload.getEmployee(CARLA_ID).getHours(), 0.001);
    }

    /** 50 hours this week on Mads, who has 37 → over capacity; Carla with nothing is not. */
    @Test
    void getThisWeek_moreHoursThanCapacity_isMarked() {
        // Arrange
        givenTask(1, 50, null, mads());

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla()));

        // Assert
        assertTrue(workload.getEmployee(EMPLOYEE_ID).isOverCapacity());
        assertEquals("50,0 / 37,0 t", workload.getEmployee(EMPLOYEE_ID).getLabel());
        assertFalse(workload.getEmployee(CARLA_ID).isOverCapacity());
    }

    /** On a Wednesday only 3 of 5 working days are left → 37 hours a week gives 22,2 hours of capacity. */
    @Test
    void getThisWeek_midWeek_capacityIsForTheDaysLeft() {
        // Act
        Workload workload = workloadOn(WEDNESDAY, List.of(mads()));

        // Assert
        assertEquals(22.2, workload.getEmployee(EMPLOYEE_ID).getCapacity(), 0.001);
        assertEquals(WEDNESDAY, workload.getFrom());
        assertEquals(FRIDAY, workload.getTo());
    }

    /** A manager gets no row, and an employee with 0 weekly hours has 0 capacity. */
    @Test
    void getThisWeek_managerAndZeroHours_noRowAndZeroCapacity() {
        // Arrange
        EmployeeSummary away = mads();
        away.setWeeklyHours(0);

        // Act
        Workload workload = workloadOn(MONDAY, List.of(away, lea()));

        // Assert
        assertNull(workload.getEmployee(MANAGER_ID));
        assertEquals(0.0, workload.getEmployee(EMPLOYEE_ID).getCapacity(), 0.001);
    }

    // ---------- competences ----------

    /** An unassigned 10-hour Frontend task → counts in Frontend's demand, but on nobody's hours. */
    @Test
    void getThisWeek_unassignedTask_countsOnlyInDemand() {
        // Arrange
        givenTask(1, 10, FRONTEND);

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla()));

        // Assert
        assertEquals(10.0, row(workload, FRONTEND).getDemand(), 0.001);
        assertEquals(0.0, workload.getEmployee(EMPLOYEE_ID).getHours(), 0.001);
        assertEquals(0.0, workload.getEmployee(CARLA_ID).getHours(), 0.001);
    }

    /**
     * 80 hours of UX-design this week, and only Carla (37 hours) has it → short by 43 hours.
     * Frontend is available from both Mads and Carla: 74 hours.
     */
    @Test
    void getThisWeek_demandAboveAvailable_isShort() {
        // Arrange
        givenTask(1, 80, UX_DESIGN, carla());

        // Act
        Workload workload = workloadOn(MONDAY, List.of(mads(), carla(), lea()));

        // Assert
        CompetenceLoad ux = row(workload, UX_DESIGN);
        assertEquals(80.0, ux.getDemand(), 0.001);
        assertEquals(37.0, ux.getAvailable(), 0.001);
        assertTrue(ux.isShort());
        assertEquals("43,0 t", ux.getShortfallLabel());
        assertEquals(74.0, row(workload, FRONTEND).getAvailable(), 0.001);
        assertFalse(row(workload, FRONTEND).isShort());
    }

    // ---------- access ----------

    /** An employee asks for the workload → ForbiddenException, and nothing is read. */
    @Test
    void getThisWeek_employee_throwsForbidden() {
        // Arrange
        doThrow(new ForbiddenException(UserService.ACCESS_DENIED)).when(userService).requireManager(Role.EMPLOYEE);

        // Act + Assert
        assertThrows(ForbiddenException.class, () -> serviceOn(MONDAY).getThisWeek(Role.EMPLOYEE, List.of()));
        verifyNoInteractions(taskRepository, taskAssignmentRepository);
    }
}