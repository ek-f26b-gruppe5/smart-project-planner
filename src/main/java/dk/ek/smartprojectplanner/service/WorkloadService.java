package dk.ek.smartprojectplanner.service;

import dk.ek.smartprojectplanner.model.Competence;
import dk.ek.smartprojectplanner.model.CompetenceLoad;
import dk.ek.smartprojectplanner.model.EmployeeLoad;
import dk.ek.smartprojectplanner.model.EmployeeSummary;
import dk.ek.smartprojectplanner.model.OpenTask;
import dk.ek.smartprojectplanner.model.Role;
import dk.ek.smartprojectplanner.model.Task;
import dk.ek.smartprojectplanner.model.Workload;
import dk.ek.smartprojectplanner.repository.TaskAssignmentRepository;
import dk.ek.smartprojectplanner.repository.TaskRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out the workload for the rest of this week (US16): per employee, the hours of their open work
 * against their capacity, and per competence, the hours needed against the hours available.
 * <p>
 *     Rules (decision log): a task's hours are spread as in US10 ({@link DailyNeedCalculator#hoursInPeriod}),
 *     only tasks without subtasks and subtasks count, a shared task is split evenly between its assignees,
 *     and a week's capacity is weekly_hours, in proportion to the working days left in the week.
 *     It is a separate service, so TaskService doesn't grow further; it only reads.
 * </p>
 */
@Service
public class WorkloadService {

    private static final int WORKING_DAYS_PER_WEEK = 5;

    private final TaskRepository taskRepository;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final UserService userService;
    private final DailyNeedCalculator dailyNeedCalculator;
    private final Clock clock;

    /**
     * @param taskRepository           finds the open work
     * @param taskAssignmentRepository finds who is assigned to it
     * @param userService              owns the "only managers" rule and the competence list
     * @param dailyNeedCalculator      spreads a task's hours over working days (US10), reused here
     * @param clock                    tells what day it is; a fixed one in tests
     */
    public WorkloadService(TaskRepository taskRepository, TaskAssignmentRepository taskAssignmentRepository,
                           UserService userService, DailyNeedCalculator dailyNeedCalculator, Clock clock) {
        this.taskRepository = taskRepository;
        this.taskAssignmentRepository = taskAssignmentRepository;
        this.userService = userService;
        this.dailyNeedCalculator = dailyNeedCalculator;
        this.clock = clock;
    }

    /**
     * The workload from today to Friday. On a Saturday or Sunday it is the next week.
     * Only managers may see it.
     *
     * @param role      the logged-in user's role; checked first
     * @param employees the users already shown on the page, with competences and weekly hours,
     *                  so they aren't read a second time
     * @return a row per employee (not managers) and a row per competence in the list
     * @throws dk.ek.smartprojectplanner.exception.ForbiddenException if the role isn't MANAGER
     */
    public Workload getThisWeek(Role role, List<EmployeeSummary> employees) {
        userService.requireManager(role);

        // 1. The period: from the first working day from today, to that week's Friday
        LocalDate from = DailyNeedCalculator.nextWorkingDay(LocalDate.now(clock));
        LocalDate to = from.with(DayOfWeek.FRIDAY);
        double weekShare = (double) DailyNeedCalculator.countWorkingDays(from, to) / WORKING_DAYS_PER_WEEK;

        // 2. The open work and its assignees, in two queries for the whole page
        List<OpenTask> openWork = taskRepository.findOpenWork();
        List<Integer> taskIds = new ArrayList<>();
        for (OpenTask work : openWork) {
            taskIds.add(work.getTask().getId());
        }
        Map<Integer, List<EmployeeSummary>> assignees = taskAssignmentRepository.findAssignees(taskIds);

        // 3. Each task's hours in the period go to its assignees (split evenly) and to its competence's demand
        Map<Integer, Double> hoursByEmployee = new HashMap<>();
        Map<Integer, Double> demandByCompetence = new HashMap<>();
        for (OpenTask work : openWork) {
            Task task = work.getTask();
            double hours = dailyNeedCalculator.hoursInPeriod(task.getHours(), work.getSubProjectStart(),
                    task.getDeadline(), from, to);
            if (hours == 0) {
                continue;
            }
            if (task.getCompetenceId() != null) {
                demandByCompetence.merge(task.getCompetenceId(), hours, Double::sum);
            }
            List<EmployeeSummary> people = assignees.getOrDefault(task.getId(), List.of());
            for (EmployeeSummary person : people) {
                hoursByEmployee.merge(person.getId(), hours / people.size(), Double::sum);
            }
        }

        // 4. A row per employee, with the capacity left in the week
        Map<Integer, EmployeeLoad> employeeLoads = new HashMap<>();
        for (EmployeeSummary employee : employees) {
            if (employee.getRole() == Role.EMPLOYEE) {
                employeeLoads.put(employee.getId(), new EmployeeLoad(
                        hoursByEmployee.getOrDefault(employee.getId(), 0.0), employee.getWeeklyHours() * weekShare));
            }
        }

        // 5. A row per competence: demand against the capacity of the employees who have it
        List<CompetenceLoad> competenceLoads = new ArrayList<>();
        for (Competence competence : userService.getCompetenceList(role)) {
            double available = 0;
            for (EmployeeSummary employee : employees) {
                if (employee.getRole() == Role.EMPLOYEE && employee.getCompetences().contains(competence)) {
                    available += employee.getWeeklyHours() * weekShare;
                }
            }
            competenceLoads.add(new CompetenceLoad(competence,
                    demandByCompetence.getOrDefault(competence.getId(), 0.0), available));
        }

        return new Workload(from, to, employeeLoads, competenceLoads);
    }
}