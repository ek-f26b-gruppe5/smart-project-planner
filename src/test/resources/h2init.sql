-- Test schema for H2: drops and recreates the tables before each repository test, then adds the test data.
-- The CREATE TABLE statements are a copy of src/main/resources/schema.sql: change both when a table changes.
DROP TABLE IF EXISTS employee_competence;
DROP TABLE IF EXISTS task_user;
DROP TABLE IF EXISTS task;
DROP TABLE IF EXISTS competence;
DROP TABLE IF EXISTS sub_project;
DROP TABLE IF EXISTS project;
DROP TABLE IF EXISTS app_user;

CREATE TABLE app_user (
                          id            INT AUTO_INCREMENT PRIMARY KEY,
                          name          VARCHAR(100) NOT NULL,
                          email         VARCHAR(255) NOT NULL UNIQUE,
                          password_hash VARCHAR(100) NOT NULL,
                          role          VARCHAR(20)  NOT NULL DEFAULT 'EMPLOYEE',
                          weekly_hours  INT          NOT NULL DEFAULT 37,   -- US16: capacity; Lea and Mads get the default
                          CONSTRAINT chk_app_user_role CHECK (role IN ('MANAGER', 'EMPLOYEE')),
                          CONSTRAINT chk_app_user_weekly_hours CHECK (weekly_hours BETWEEN 0 AND 60)
);

-- Same people, project, subprojects and tasks as TestData.java
INSERT INTO app_user (id, name, email, password_hash, role) VALUES
                                                                (1, 'Lea Leder',        'lea.leder@example.com',        'hash', 'MANAGER'),
                                                                (2, 'Mads Medarbejder', 'mads.medarbejder@example.com', 'hash', 'EMPLOYEE');

ALTER TABLE app_user ALTER COLUMN id RESTART WITH 100;

CREATE TABLE project (
                         id          INT AUTO_INCREMENT PRIMARY KEY,
                         manager_id  INT           NOT NULL,
                         name        VARCHAR(100)  NOT NULL,
                         description VARCHAR(1000),
                         start_date  DATE          NOT NULL,
                         deadline    DATE          NOT NULL,
                         CONSTRAINT fk_project_manager FOREIGN KEY (manager_id) REFERENCES app_user (id),
                         CONSTRAINT chk_project_dates  CHECK (deadline >= start_date)
);

INSERT INTO project (id, manager_id, name, description, start_date, deadline) VALUES
    (1, 1, 'Ny webshop', 'Redesign af kundens webshop med ny checkout', '2027-03-01', '2027-05-28');

ALTER TABLE project ALTER COLUMN id RESTART WITH 100;

-- SubProject table
CREATE TABLE sub_project (
                             id         INT AUTO_INCREMENT PRIMARY KEY,
                             project_id INT          NOT NULL,
                             name       VARCHAR(100) NOT NULL,
                             status     VARCHAR(30)  NOT NULL DEFAULT 'NOT_STARTED',
                             start_date DATE         NOT NULL,
                             deadline   DATE         NOT NULL,
                             CONSTRAINT fk_sub_project_project
                                 FOREIGN KEY (project_id) REFERENCES project (id) ON DELETE CASCADE,
                             CONSTRAINT chk_sub_project_dates
                                 CHECK (deadline >= start_date),
                             CONSTRAINT chk_sub_project_status
                                 CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'DONE'))
);

-- SubProject data: two phases of the webshop project
INSERT INTO sub_project (id, project_id, name, status, start_date, deadline) VALUES
                                                                                 (1, 1, 'Design og prototype',   'NOT_STARTED', '2027-03-01', '2027-03-20'),
                                                                                 (2, 1, 'Udvikling af checkout', 'IN_PROGRESS', '2027-03-21', '2027-04-25');

ALTER TABLE sub_project ALTER COLUMN id RESTART WITH 100;

-- The shared list of competences (US14), the same as in schema.sql.
-- Created before task, because a task can require a competence (US15)
CREATE TABLE competence (
                            id   INT AUTO_INCREMENT PRIMARY KEY,
                            name VARCHAR(100) NOT NULL,
                            CONSTRAINT uq_competence_name UNIQUE (name)
);

INSERT INTO competence (id, name) VALUES
                                      (1, 'Projektledelse'),
                                      (2, 'UX-design'),
                                      (3, 'Frontend'),
                                      (4, 'Integration'),
                                      (5, 'Test');

ALTER TABLE competence ALTER COLUMN id RESTART WITH 100;

-- Task table: a task has parent_task_id NULL; a subtask points to its task
CREATE TABLE task (
                      id             INT AUTO_INCREMENT PRIMARY KEY,
                      sub_project_id INT           NOT NULL,
                      parent_task_id INT,
                      name           VARCHAR(100)  NOT NULL,
                      description    VARCHAR(1000),
                      hours          INT           NOT NULL DEFAULT 0,
                      deadline       DATE          NOT NULL,
                      status         VARCHAR(30)   NOT NULL DEFAULT 'NOT_STARTED',
                      competence_id  INT,
                      CONSTRAINT fk_task_sub_project
                          FOREIGN KEY (sub_project_id) REFERENCES sub_project (id) ON DELETE CASCADE,
                      CONSTRAINT fk_task_parent
                          FOREIGN KEY (parent_task_id) REFERENCES task (id) ON DELETE CASCADE,
                      CONSTRAINT fk_task_competence
                          FOREIGN KEY (competence_id) REFERENCES competence (id) ON DELETE SET NULL,
                      CONSTRAINT chk_task_hours
                          CHECK (hours >= 0),
                      CONSTRAINT chk_task_status
                          CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'DONE'))
);

-- Task data: two tasks in "Design og prototype" (01.03–20.03); status left out, so the default is used.
-- US15: task 1 requires UX-design, which its assignee Mads lacks (he has Frontend and Test); task 2 requires nothing
INSERT INTO task (id, sub_project_id, parent_task_id, name, hours, deadline, competence_id) VALUES
                                                                                                (1, 1, NULL, 'Skitser af checkout-flow', 16, '2027-03-10', 2),
                                                                                                (2, 1, NULL, 'Brugertest af prototype',   8, '2027-03-20', NULL);

ALTER TABLE task ALTER COLUMN id RESTART WITH 100;

-- Which employees are assigned to which tasks (US13)
CREATE TABLE task_user (
                           task_id INT NOT NULL,
                           user_id INT NOT NULL,
                           CONSTRAINT pk_task_user
                               PRIMARY KEY (task_id, user_id),
                           CONSTRAINT fk_task_user_task
                               FOREIGN KEY (task_id) REFERENCES task (id) ON DELETE CASCADE,
                           CONSTRAINT fk_task_user_user
                               FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
);

-- Mads (employee) is assigned to task 1; task 2 has no assignees
INSERT INTO task_user (task_id, user_id) VALUES
    (1, 2);

-- Which employees have which competences (US14)
CREATE TABLE employee_competence (
                                     user_id       INT NOT NULL,
                                     competence_id INT NOT NULL,
                                     CONSTRAINT pk_employee_competence
                                         PRIMARY KEY (user_id, competence_id),
                                     CONSTRAINT fk_employee_competence_user
                                         FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
                                     CONSTRAINT fk_employee_competence_competence
                                         FOREIGN KEY (competence_id) REFERENCES competence (id) ON DELETE CASCADE
);

-- Mads (employee) has Frontend and Test; Lea (manager) has none
INSERT INTO employee_competence (user_id, competence_id) VALUES
                                                             (2, 3),
                                                             (2, 5);