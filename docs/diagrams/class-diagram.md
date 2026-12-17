## Klasse-diagram

```mermaid
classDiagram
    namespace controller {
        class ProjectController {
            +create(...) String
            +list(...) String
        }
        class SubProjectController {
            +create(...) String
        }
        class UserController {
            +login(String email, String password, HttpSession, Model) String
        }
    }

    namespace service {
        class ProjectService {
            -ProjectRepository projectRepository
            +create(...) Project
        }
        class SubProjectService {
            -SubProjectRepository subProjectRepository
            -ProjectRepository projectRepository
            +create(...) SubProject
        }
        class UserService {
            -UserRepository userRepository
            -PasswordEncoder passwordEncoder
            +login(String email, String rawPassword) User
        }
        class RoleCheck {
            <<utility>>
            +requireManager(Role role)$ void
        }
        class InputRules {
            <<utility>>
            +clean(String input)$ String
            +requireName(String name, String message)$ void
            +requireDescription(String description)$ void
            +requirePeriod(LocalDate start, LocalDate deadline)$ void
        }
    }

    namespace repository {
        class ProjectRepository {
            +save(Project project) Project
        }
        class SubProjectRepository {
            +save(SubProject subProject) SubProject
        }
        class UserRepository {
            +findByEmail(String cleanEmail) Optional~User~
            +findPasswordHash(Integer userId) Optional~String~
        }
    }

    namespace model {
        class Project {
            -Integer id
            -String name
            -LocalDate startDate
            -LocalDate deadline
        }
        class SubProject {
            -Integer id
            -Integer projectId
            -String name
            -LocalDate startDate
            -LocalDate deadline
            -WorkStatus status
        }
        class Task {
            -Integer id
            -Integer subProjectId
            -Integer parentTaskId
            -String name
            -String description
            -Integer hours
            -LocalDate deadline
            -WorkStatus status
            -Integer competenceId
        }
        class WorkStatus {
            <<enumeration>>
            NOT_STARTED
            IN_PROGRESS
            DONE
            -String label
            +getLabel() String
        }
        class User {
            -Integer id
            -String name
            -String email
            -Role role
        }
        class Role {
            <<enumeration>>
            MANAGER
            EMPLOYEE
        }
    }

    ProjectController --> ProjectService
    SubProjectController --> SubProjectService
    UserController --> UserService

    ProjectService --> ProjectRepository
    SubProjectService --> SubProjectRepository
    SubProjectService --> ProjectRepository
    UserService --> UserRepository

    ProjectService ..> RoleCheck
    SubProjectService ..> RoleCheck
    ProjectService ..> InputRules
    SubProjectService ..> InputRules
    UserService ..> InputRules

    SubProject --> Project : tilhører
    Task --> SubProject : tilhører
    Task --> Task : Subtask
    SubProject --> WorkStatus
    Task --> WorkStatus
    User --> Role
````
