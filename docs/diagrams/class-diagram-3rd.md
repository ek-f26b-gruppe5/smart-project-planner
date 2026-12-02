### 1. Domænemodel og relationer

```mermaid
classDiagram
    direction LR

    class User {
        -id : Integer
        -name : String
        -email : String
        -role : Role
    }

    class Role {
        <<enumeration>>
        MANAGER
        EMPLOYEE
    }

    class Project {
        -id : Integer
        -managerId : Integer
        -name : String
        -startDate : LocalDate
        -deadline : LocalDate
    }

    class SubProject {
        -id : Integer
        -projectId : Integer
        -name : String
        -status : String
        -hours : Integer
        -startDate : LocalDate
        -deadline : LocalDate
    }

    User --> Role : has role
    User "1" --> "0..*" Project : manages
    Project "1" --> "0..*" SubProject : contains
```

### 2. Controller, Service og Repository
```mermaid
classDiagram
    direction LR

    class ProjectController {
        +list()
        +showCreateForm()
        +create()
    }
    class UserController {
        +showLoginForm()
        +createEmployee()
        +login()
    }
    class HomeController {
        +index()
        +health()
    }

    class ProjectService {
        +requireCanCreate()
        +create()
        +getProjects()
    }
    class SubProjectService {
        +create()
    }
    class UserService {
        +login()
        +requireManager()
        +createEmployee()
    }
    class HealthService {
        +databaseStatus()
    }

    class ProjectRepository {
        +save()
        +findByManagerId()
    }
    class SubProjectRepository {
        +save()
        +findSubProjectByProjectId()
    }
    class UserRepository {
        +findByEmail()
        +save()
    }
    class HealthRepository {
        +isDatabaseUp()
    }

    ProjectController --> ProjectService
    UserController --> UserService
    HomeController --> HealthService

    ProjectService --> ProjectRepository
    SubProjectService --> SubProjectRepository
    SubProjectService --> ProjectRepository
    UserService --> UserRepository
    HealthService --> HealthRepository
```

        
