DROP TABLE IF EXISTS sub_project;
DROP TABLE IF EXISTS project;
DROP TABLE IF EXISTS app_user;

CREATE TABLE app_user (
                          id            INT AUTO_INCREMENT PRIMARY KEY,
                          name          VARCHAR(100) NOT NULL,
                          email         VARCHAR(255) NOT NULL UNIQUE,
                          password_hash VARCHAR(100) NOT NULL,
                          role          VARCHAR(20)  NOT NULL DEFAULT 'EMPLOYEE',
                          CONSTRAINT chk_app_user_role CHECK (role IN ('MANAGER', 'EMPLOYEE'))
);

-- Same people, project and subprojects as TestData.java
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
                             hours      INT          NOT NULL DEFAULT 0,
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
INSERT INTO sub_project (id, project_id, name, status, hours, start_date, deadline) VALUES
                                                                                        (1, 1, 'Design og prototype',   'NOT_STARTED', 24, '2027-03-01', '2027-03-20'),
                                                                                        (2, 1, 'Udvikling af checkout', 'IN_PROGRESS', 60, '2027-03-21', '2027-04-25');

ALTER TABLE sub_project ALTER COLUMN id RESTART WITH 100;
