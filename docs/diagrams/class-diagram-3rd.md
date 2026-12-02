## Klassediagram

```mermaid
classDiagram
direction RL
    namespace Config {
        class LoginInterceptor {
            +PreHandle()
        }
        class SecurityConfig {
            +Passwordencoder()
        }
        class WebConfig {
            +addInterceptors()
        }
    }

    namespace Exceptions {
        class ExceptionTypes["Exceptions"] {
            +InvalidInputException
            +InvalidLoginException
			+ForbiddenException
            +NotFoundException
        }
        class GlobalExceptionHandler {
            +handleNotFound()
			+handleForbidden()
            +handleDatabaseError()
        }
    }
    namespace Model {
		class Project {
		- id : Integer 
    	- managerId Integer 
    	- name : String
    	- description : Integer 
    	- startDate : LocalDate
    	- deadline : LocalDate
		}
		class Role {
            -MANAGER : ENUM
            -EMPLOYEE : ENUM
        }
		class SubProject {
		- id : Integer 
    	- projectId Integer 
    	- name : String
    	- status : Integer 
		- hours : Integer 
    	- startDate : LocalDate
    	- deadline : LocalDate
		}
        class User {
            -id : Integer
            -name : String
            -email : String
            -passwordHash : String
            -role : Role
        }
       
    }
    namespace Controllers {
        class HomeController {
            +index() GET
			+health() GET
        }
		class ProjectController {
			+list() GET
			+showCreateForm() GET
			+create() POST
		}
        class UserController {
            +showLoginForm() GET
            +showEmployeeForm() GET
            +createEmployee() POST
            +login() POST
            +logout() POST
        }
    }

    namespace Service {
		class HealthService {
			+databaseStatus()
		}
		class ProjectService{
			+requireCanCreate()
			+create()
			+getProjects()
		}
		class SubProjectService{
			+create()
		}
        class UserService {
            +login()
            +requireManager()
			+createEmployee()
        }
    }

    namespace Repository {
        class HealthRepository {
			+isDatabaseUp()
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
    }
