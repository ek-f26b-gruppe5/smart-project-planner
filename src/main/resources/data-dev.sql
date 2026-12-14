INSERT
IGNORE INTO app_user (id, name, email, password_hash, role) VALUES
    (1, 'Manager',  'manager@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'MANAGER'),
    (2, 'Employee', 'employee@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE');

-- Demo data, so a fresh dev database has something to click through.
-- Runs on every start, and INSERT IGNORE skips rows that are already there.
-- The ids start at 100, so they don't collide with rows you create by hand (those start at 1).

-- Two more employees (same password as the users above), so tasks can have several assignees
INSERT IGNORE INTO app_user (id, name, email, password_hash, role) VALUES
    (100, 'Anna Andersen', 'anna@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE'),
    (101, 'Bo Berg',       'bo@spp.dk',   '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE');

INSERT IGNORE INTO project (id, manager_id, name, description, start_date, deadline) VALUES
    (100, 1, 'Demo: Ny webshop', 'Redesign af kundens webshop med ny checkout', '2027-01-04', '2027-03-26');

INSERT IGNORE INTO sub_project (id, project_id, name, status, start_date, deadline) VALUES
    (100, 100, 'Design og prototype',   'IN_PROGRESS', '2027-01-04', '2027-01-29'),
    (101, 100, 'Udvikling af checkout', 'NOT_STARTED', '2027-02-01', '2027-03-19');

-- A task with two subtasks, a task without, and a task in the second subproject.
-- US15 required competence (ids: 1 Projektledelse, 2 UX-design, 3 Frontend, 4 Integration, 5 Test):
-- "Skitser af checkout-flow" needs UX-design, which Employee lacks, and "Skitse af betaling" needs Frontend,
-- which Bo lacks, so both show the warning. "Byg kurven" needs Integration, which Bo has, so no warning
INSERT IGNORE INTO task (id, sub_project_id, parent_task_id, name, description, hours, deadline, competence_id) VALUES
    (100, 100, NULL, 'Skitser af checkout-flow', NULL, 16, '2027-01-15', 2),
    (101, 100, 100,  'Skitse af kurven',         NULL,  6, '2027-01-12', NULL),
    (102, 100, 100,  'Skitse af betaling',       NULL, 10, '2027-01-15', 3),
    (103, 100, NULL, 'Brugertest af prototype',  NULL,  8, '2027-01-29', 5),
    (104, 101, NULL, 'Byg kurven',               NULL, 24, '2027-02-26', 4);

-- US13: assignees on tasks and subtasks. "Brugertest af prototype" has nobody, to show the dash
INSERT IGNORE INTO task_user (task_id, user_id) VALUES
    (100, 2),
    (101, 100),
    (102, 2),
    (102, 101),
    (104, 101);

-- US14: the employees from the case (Alpha Solutions, iteration 2), with the competences from the report's figure.
-- Same password as the users above. Ids from 102, after Anna and Bo
-- US16: everyone gets the default 37 hours a week, except Line, who works part-time (20)
INSERT IGNORE INTO app_user (id, name, email, password_hash, role, weekly_hours) VALUES
    (102, 'Henrik', 'henrik@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 37),
    (103, 'Line',   'line@spp.dk',   '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 20),
    (104, 'Tobias', 'tobias@spp.dk', '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 37),
    (105, 'Sara',   'sara@spp.dk',   '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 37),
    (106, 'Malik',  'malik@spp.dk',  '$2a$10$LPFX4.jRD2abJ5JC32lbjOi0DDp0lVfaModAeJah9oA0fdE3tT2jC', 'EMPLOYEE', 37);

-- Competence ids: 1 Projektledelse, 2 UX-design, 3 Frontend, 4 Integration, 5 Test (seeded in schema.sql).
-- Employee, Anna and Bo get one each, so every demo employee shows something
INSERT IGNORE INTO employee_competence (user_id, competence_id) VALUES
    (102, 1),
    (103, 2),
    (103, 3),
    (104, 3),
    (104, 5),
    (105, 4),
    (106, 5),
    (2, 3),
    (100, 2),
    (101, 4);