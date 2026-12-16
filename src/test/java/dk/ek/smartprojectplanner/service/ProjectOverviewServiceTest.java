package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.model.Project;
import dk.ek.smartprojectplanner.model.SubProject;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.WorkStatus;
import dk.ek.smartprojectplanner.model.view.DailyNeed;
import dk.ek.smartprojectplanner.model.view.ProjectOverview;
import dk.ek.smartprojectplanner.model.view.SubProjectOverview;
import dk.ek.smartprojectplanner.model.view.TaskOverview;
import dk.ek.smartprojectplanner.repository.SubProjectRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static dk.ek.smartprojectplanner.TestData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/** Unit tests for ProjectOverviewService: the project tree with hours, remaining hours and hours per day. */
@ExtendWith(MockitoExtension.class)
class ProjectOverviewServiceTest {

    private static final LocalDate SUB_START = LocalDate.of(2027, 3, 1);
    private static final LocalDate SUB_DEADLINE = LocalDate.of(2027, 3, 20);
    private static final LocalDate TASK_DEADLINE = LocalDate.of(2027, 3, 10);
    private static final LocalDate SUBTASK_DEADLINE = LocalDate.of(2027, 3, 5);
    private static final int CHECKOUT_SUBPROJECT_ID = 2;
    private static final DailyNeed NEED = DailyNeed.perDay(1.0);

    @Mock
    private SubProjectRepository subProjectRepository;

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private DailyNeedCalculator dailyNeedCalculator;

    @InjectMocks
    private ProjectOverviewService service;

    /**
     * The project from TestData with two subprojects: task 1 (16 t of its own) has subtasks 101 (4 t, open)
     * and 102 (6 t, "Færdig"); task 2 (8 t) has none and is open. The second subproject has no tasks.
     */
    private Project givenProjectWithTree() {
        Project project = new Project(PROJECT_ID, MANAGER_ID, PROJECT_NAME, null, START, DEADLINE);
        when(subProjectRepository.findByProjectId(PROJECT_ID)).thenReturn(List.of(
                new SubProject(DESIGN_SUBPROJECT_ID, PROJECT_ID, DESIGN_SUBPROJECT_NAME, WorkStatus.IN_PROGRESS, SUB_START, SUB_DEADLINE),
                new SubProject(CHECKOUT_SUBPROJECT_ID, PROJECT_ID, CHECKOUT_SUBPROJECT_NAME, WorkStatus.NOT_STARTED,
                        SUB_DEADLINE.plusDays(1), DEADLINE)));
        when(taskRepository.findByProjectId(PROJECT_ID)).thenReturn(List.of(
                task(101, 1, 4, SUBTASK_DEADLINE, WorkStatus.NOT_STARTED),
                task(102, 1, 6, SUBTASK_DEADLINE, WorkStatus.DONE),
                task(1, null, 16, TASK_DEADLINE, WorkStatus.IN_PROGRESS),
                task(2, null, 8, SUB_DEADLINE, WorkStatus.NOT_STARTED)));
        when(dailyNeedCalculator.calculate(anyInt(), any(), any())).thenReturn(NEED);
        return project;
    }

    /** A task (parentTaskId null) or subtask in the design subproject. */
    private Task task(int id, Integer parentTaskId, int hours, LocalDate deadline, WorkStatus status) {
        return new Task(id, DESIGN_SUBPROJECT_ID, parentTaskId, "Opgave " + id, null, hours, deadline, status);
    }

    // ---------- the tree ----------

    /** Tasks land under their subproject and subtasks under their task, in the order the query returns them. */
    @Test
    void getProjectOverview_tasksAndSubtasks_buildsTree() {
        // Arrange
        Project project = givenProjectWithTree();

        // Act
        ProjectOverview overview = service.getProjectOverview(project);

        // Assert
        assertSame(project, overview.getProject());
        assertEquals(2, overview.getSubProjects().size());
        SubProjectOverview design = overview.getSubProjects().getFirst();
        assertEquals(List.of(1, 2), design.getTasks().stream().map(t -> t.getTask().getId()).toList());
        assertEquals(List.of(101, 102), design.getTasks().getFirst().getSubtasks().stream()
                .map(t -> t.getTask().getId()).toList());
        assertTrue(design.getTasks().get(1).getSubtasks().isEmpty());
        assertTrue(overview.getSubProjects().get(1).getTasks().isEmpty());
    }

    /** All tasks come from one query per project (F10), never one per subproject or task. */
    @Test
    void getProjectOverview_readsTasksInOneQuery() {
        // Arrange
        Project project = givenProjectWithTree();

        // Act
        service.getProjectOverview(project);

        // Assert
        verify(taskRepository, times(1)).findByProjectId(PROJECT_ID);
        verifyNoMoreInteractions(taskRepository);
    }

    // ---------- US9: hours ----------

    /** A task with subtasks counts as their sum, not its own hours; the levels above add up their children. */
    @Test
    void getProjectOverview_taskWithSubtasks_countsTheirSum() {
        // Arrange
        Project project = givenProjectWithTree();

        // Act
        ProjectOverview overview = service.getProjectOverview(project);

        // Assert: task 1 = 4 + 6 (not 16), task 2 = 8, the design subproject and the project = 18
        SubProjectOverview design = overview.getSubProjects().getFirst();
        assertEquals(10, design.getTasks().getFirst().getHours());
        assertEquals(8, design.getTasks().get(1).getHours());
        assertEquals(18, design.getHours());
        assertEquals(0, overview.getSubProjects().get(1).getHours());
        assertEquals(18, overview.getHours());
    }

    // ---------- US10: remaining hours and hours per day ----------

    /** "Færdig" work counts as 0 remaining; a task with subtasks counts only the open ones. */
    @Test
    void getProjectOverview_doneWork_isNotRemaining() {
        // Arrange
        Project project = givenProjectWithTree();

        // Act
        ProjectOverview overview = service.getProjectOverview(project);

        // Assert: subtask 102 is "Færdig", so task 1 has 4 left; task 2 has 8; the project 12
        TaskOverview task1 = overview.getSubProjects().getFirst().getTasks().getFirst();
        assertEquals(4, task1.getSubtasks().getFirst().getRemainingHours());
        assertEquals(0, task1.getSubtasks().get(1).getRemainingHours());
        assertEquals(4, task1.getRemainingHours());
        assertEquals(12, overview.getRemainingHours());
    }

    /** Each level gets its hours per day from its remaining hours, from the subproject's start to its own deadline. */
    @Test
    void getProjectOverview_eachLevel_getsItsOwnDailyNeed() {
        // Arrange
        Project project = givenProjectWithTree();

        // Act
        ProjectOverview overview = service.getProjectOverview(project);

        // Assert
        verify(dailyNeedCalculator).calculate(12, START, DEADLINE);                  // the project
        verify(dailyNeedCalculator).calculate(12, SUB_START, SUB_DEADLINE);          // the design subproject
        verify(dailyNeedCalculator).calculate(4, SUB_START, TASK_DEADLINE);          // task 1
        verify(dailyNeedCalculator).calculate(4, SUB_START, SUBTASK_DEADLINE);       // subtask 101
        verify(dailyNeedCalculator).calculate(0, SUB_START, SUBTASK_DEADLINE);       // subtask 102, "Færdig"
        assertSame(NEED, overview.getDailyNeed());
        assertSame(NEED, overview.getSubProjects().getFirst().getTasks().getFirst().getSubtasks().getFirst().getDailyNeed());
    }

    // ---------- the dashboard ----------

    /** Several projects → one overview each, in the same order. */
    @Test
    void getProjectOverviews_severalProjects_returnsOneEachInOrder() {
        // Arrange
        Project first = givenProjectWithTree();
        Project empty = new Project(99, MANAGER_ID, "Tomt projekt", null, START, DEADLINE);
        when(subProjectRepository.findByProjectId(99)).thenReturn(List.of());
        when(taskRepository.findByProjectId(99)).thenReturn(List.of());

        // Act
        List<ProjectOverview> overviews = service.getProjectOverviews(List.of(first, empty));

        // Assert
        assertEquals(List.of(first, empty), overviews.stream().map(ProjectOverview::getProject).toList());
        assertEquals(18, overviews.getFirst().getHours());
        assertEquals(0, overviews.get(1).getHours());
    }
}
