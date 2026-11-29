-- PostgreSQL 18 | Initial Flyway migration | Empty database only
CREATE TABLE departments (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 department_code varchar(30) NOT NULL UNIQUE,
 department_name varchar(150) NOT NULL CHECK (btrim(department_name) <> ''),
 description text, parent_department_id bigint REFERENCES departments(id),
 is_active boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 CHECK (id <> parent_department_id)
);
CREATE TABLE positions (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 position_code varchar(30) NOT NULL UNIQUE, title varchar(150) NOT NULL CHECK (btrim(title) <> ''),
 description text, department_id bigint NOT NULL REFERENCES departments(id),
 reporting_position_id bigint REFERENCES positions(id), is_active boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(), CHECK (id <> reporting_position_id)
);
CREATE TABLE employees (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 employee_id varchar(30) NOT NULL UNIQUE CHECK (btrim(employee_id) <> ''),
 first_name varchar(100) NOT NULL CHECK (btrim(first_name) <> ''), last_name varchar(100) NOT NULL CHECK (btrim(last_name) <> ''),
 email varchar(255) NOT NULL CHECK (email = btrim(email) AND email ~ '^[^[:space:]@]+@[^[:space:]@]+\.[^[:space:]@]+$'),
 phone_number varchar(20), address text, date_of_joining date NOT NULL,
 department_id bigint NOT NULL REFERENCES departments(id), manager_id bigint REFERENCES employees(id),
 employment_status varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (employment_status IN ('ACTIVE','INACTIVE')),
 version bigint NOT NULL DEFAULT 0, created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(), CHECK (id <> manager_id)
);
CREATE UNIQUE INDEX uq_employee_email ON employees(lower(email));
CREATE INDEX idx_employee_department_status ON employees(department_id,employment_status);
CREATE INDEX idx_employee_manager ON employees(manager_id);
CREATE INDEX idx_employee_status ON employees(employment_status);
CREATE INDEX idx_department_parent ON departments(parent_department_id);
CREATE INDEX idx_position_department ON positions(department_id);
CREATE INDEX idx_reporting_position ON positions(reporting_position_id);
CREATE TABLE employee_position_history (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 employee_id bigint NOT NULL REFERENCES employees(id), position_id bigint NOT NULL REFERENCES positions(id),
 start_date date NOT NULL, end_date date, created_at timestamptz NOT NULL DEFAULT now(),
 CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE UNIQUE INDEX uq_active_position_assignment ON employee_position_history(position_id) WHERE end_date IS NULL;
CREATE UNIQUE INDEX uq_active_employee_assignment ON employee_position_history(employee_id) WHERE end_date IS NULL;
CREATE INDEX idx_assignment_employee ON employee_position_history(employee_id,start_date);
CREATE INDEX idx_assignment_position ON employee_position_history(position_id,start_date);
CREATE TABLE roles (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, role_name varchar(50) NOT NULL UNIQUE CHECK (role_name IN ('HR_ADMIN','MANAGER','EMPLOYEE')), description varchar(255)
);
CREATE TABLE users (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, employee_id bigint NOT NULL UNIQUE REFERENCES employees(id),
 username varchar(100) NOT NULL UNIQUE, password_hash varchar(255) NOT NULL, is_enabled boolean NOT NULL DEFAULT true,
 last_login_at timestamptz, created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_username_ci ON users(lower(username));
CREATE TABLE user_roles (user_id bigint NOT NULL REFERENCES users(id), role_id bigint NOT NULL REFERENCES roles(id), PRIMARY KEY(user_id,role_id));
CREATE INDEX idx_user_roles_role ON user_roles(role_id);
CREATE TABLE leave_types (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, code varchar(30) NOT NULL UNIQUE, name varchar(100) NOT NULL,
 annual_days integer NOT NULL CHECK (annual_days >= 0), is_active boolean NOT NULL DEFAULT true
);
CREATE TABLE leave_balances (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, employee_id bigint NOT NULL REFERENCES employees(id), leave_type_id bigint NOT NULL REFERENCES leave_types(id),
 balance_year integer NOT NULL CHECK (balance_year BETWEEN 1900 AND 9999), allocated_days integer NOT NULL CHECK (allocated_days >= 0),
 reserved_days integer NOT NULL DEFAULT 0 CHECK (reserved_days >= 0), consumed_days integer NOT NULL DEFAULT 0 CHECK (consumed_days >= 0),
 available_days integer GENERATED ALWAYS AS (allocated_days-reserved_days-consumed_days) STORED,
 version bigint NOT NULL DEFAULT 0, updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(employee_id,leave_type_id,balance_year), UNIQUE(id,employee_id,leave_type_id,balance_year), CHECK (reserved_days+consumed_days <= allocated_days)
);
CREATE INDEX idx_balance_type ON leave_balances(leave_type_id);
CREATE TABLE approval_workflows (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, workflow_code varchar(30) NOT NULL, version integer NOT NULL CHECK (version > 0),
 name varchar(150) NOT NULL, is_active boolean NOT NULL DEFAULT false, created_at timestamptz NOT NULL DEFAULT now(), UNIQUE(workflow_code,version)
);
CREATE UNIQUE INDEX uq_active_workflow ON approval_workflows(workflow_code) WHERE is_active;
CREATE TABLE approval_steps (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, workflow_id bigint NOT NULL REFERENCES approval_workflows(id),
 step_order integer NOT NULL CHECK (step_order > 0), step_name varchar(150) NOT NULL,
 approver_type varchar(30) NOT NULL CHECK (approver_type IN ('DIRECT_MANAGER','HR_ADMIN')), UNIQUE(workflow_id,step_order)
);
CREATE TABLE leave_requests (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, employee_id bigint NOT NULL REFERENCES employees(id), leave_type_id bigint NOT NULL REFERENCES leave_types(id),
 balance_id bigint NOT NULL, balance_year integer NOT NULL, workflow_id bigint NOT NULL REFERENCES approval_workflows(id),
 start_date date NOT NULL, end_date date NOT NULL, working_days integer NOT NULL CHECK (working_days > 0), reason text NOT NULL CHECK (btrim(reason) <> ''),
 status varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED')),
 version bigint NOT NULL DEFAULT 0, created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(balance_id,employee_id,leave_type_id,balance_year) REFERENCES leave_balances(id,employee_id,leave_type_id,balance_year),
 CHECK (end_date >= start_date), CHECK (extract(year FROM start_date)=balance_year AND extract(year FROM end_date)=balance_year)
);
CREATE INDEX idx_leave_employee_status ON leave_requests(employee_id,status,start_date,end_date);
CREATE INDEX idx_leave_workflow ON leave_requests(workflow_id);
CREATE INDEX idx_leave_balance ON leave_requests(balance_id);
CREATE INDEX idx_leave_type ON leave_requests(leave_type_id);
CREATE TABLE leave_request_steps (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, leave_request_id bigint NOT NULL REFERENCES leave_requests(id),
 step_order integer NOT NULL CHECK (step_order > 0), step_name varchar(150) NOT NULL,
 approver_type varchar(30) NOT NULL CHECK (approver_type IN ('DIRECT_MANAGER','HR_ADMIN')),
 assigned_approver_id bigint REFERENCES employees(id),
 status varchar(20) NOT NULL DEFAULT 'WAITING' CHECK (status IN ('WAITING','PENDING','APPROVED','REJECTED','SKIPPED')),
 acted_at timestamptz, UNIQUE(leave_request_id,step_order), UNIQUE(id,leave_request_id),
 CHECK (approver_type <> 'DIRECT_MANAGER' OR assigned_approver_id IS NOT NULL)
);
CREATE UNIQUE INDEX uq_current_leave_step ON leave_request_steps(leave_request_id) WHERE status='PENDING';
CREATE INDEX idx_step_approver ON leave_request_steps(assigned_approver_id,status);
CREATE INDEX idx_step_role ON leave_request_steps(approver_type,status);
CREATE TABLE approval_history (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, leave_request_id bigint NOT NULL REFERENCES leave_requests(id),
 request_step_id bigint NOT NULL UNIQUE, approver_id bigint NOT NULL REFERENCES employees(id),
 action varchar(20) NOT NULL CHECK (action IN ('APPROVED','REJECTED')), comment text, acted_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(request_step_id,leave_request_id) REFERENCES leave_request_steps(id,leave_request_id),
 CHECK (action <> 'REJECTED' OR (comment IS NOT NULL AND btrim(comment) <> ''))
);
CREATE INDEX idx_history_request ON approval_history(leave_request_id,acted_at);
CREATE INDEX idx_history_approver ON approval_history(approver_id);
CREATE TABLE import_jobs (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, uploaded_by bigint NOT NULL REFERENCES users(id), original_filename varchar(255) NOT NULL,
 storage_key text NOT NULL, status varchar(30) NOT NULL DEFAULT 'QUEUED' CHECK (status IN ('QUEUED','PROCESSING','COMPLETED','COMPLETED_WITH_ERRORS','FAILED')),
 total_rows integer NOT NULL DEFAULT 0 CHECK (total_rows >= 0), successful_rows integer NOT NULL DEFAULT 0 CHECK (successful_rows >= 0), failed_rows integer NOT NULL DEFAULT 0 CHECK (failed_rows >= 0),
 processed_rows integer GENERATED ALWAYS AS (successful_rows+failed_rows) STORED,
 error_message text, created_at timestamptz NOT NULL DEFAULT now(), started_at timestamptz, completed_at timestamptz,
 CHECK (successful_rows+failed_rows <= total_rows)
);
CREATE INDEX idx_import_queue ON import_jobs(status,created_at);
CREATE INDEX idx_import_uploader ON import_jobs(uploaded_by);
CREATE TABLE import_job_rows (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, job_id bigint NOT NULL REFERENCES import_jobs(id), row_number integer NOT NULL CHECK (row_number > 0),
 original_data jsonb NOT NULL, status varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SUCCESS','FAILED')),
 imported_employee_id bigint REFERENCES employees(id), processed_at timestamptz, UNIQUE(job_id,row_number), UNIQUE(id,job_id),
 CHECK (status <> 'SUCCESS' OR imported_employee_id IS NOT NULL)
);
CREATE INDEX idx_import_row_status ON import_job_rows(job_id,status);
CREATE INDEX idx_import_row_employee ON import_job_rows(imported_employee_id);
CREATE TABLE import_errors (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, job_id bigint NOT NULL REFERENCES import_jobs(id), job_row_id bigint NOT NULL,
 error_code varchar(50) NOT NULL, error_reason text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(job_row_id,job_id) REFERENCES import_job_rows(id,job_id)
);
CREATE INDEX idx_import_error_job ON import_errors(job_id,job_row_id);

-- Timestamp maintenance
CREATE FUNCTION touch_updated_at() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN NEW.updated_at := now(); RETURN NEW; END; $$;
DO $$ DECLARE t text; BEGIN FOREACH t IN ARRAY ARRAY['departments','positions','employees','users','leave_balances','leave_requests'] LOOP
 EXECUTE format('CREATE TRIGGER trg_touch_updated_at BEFORE UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION touch_updated_at()',t);
 END LOOP; END; $$;

-- Hierarchy guard. All hierarchy-changing service transactions must acquire
-- pg_advisory_xact_lock(71001) in a separate statement BEFORE reading/writing.
-- Use READ COMMITTED. The trigger is an additional validation layer.
CREATE FUNCTION guard_employee_hierarchy() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.manager_id IS NULL THEN RETURN NEW; END IF;
 IF NOT EXISTS (SELECT 1 FROM employees WHERE id=NEW.manager_id AND employment_status='ACTIVE') THEN RAISE EXCEPTION 'Manager must be active' USING ERRCODE='23514'; END IF;
 IF EXISTS (WITH RECURSIVE ancestors(id,manager_id) AS (SELECT id,manager_id FROM employees WHERE id=NEW.manager_id UNION SELECT e.id,e.manager_id FROM employees e JOIN ancestors a ON e.id=a.manager_id) SELECT 1 FROM ancestors WHERE id=NEW.id) THEN RAISE EXCEPTION 'Circular employee reporting relationship' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END; $$;
CREATE TRIGGER trg_employee_hierarchy BEFORE INSERT OR UPDATE OF manager_id ON employees FOR EACH ROW EXECUTE FUNCTION guard_employee_hierarchy();
CREATE FUNCTION guard_department_hierarchy() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.parent_department_id IS NOT NULL AND EXISTS (WITH RECURSIVE ancestors(id,parent_department_id) AS (SELECT id,parent_department_id FROM departments WHERE id=NEW.parent_department_id UNION SELECT d.id,d.parent_department_id FROM departments d JOIN ancestors a ON d.id=a.parent_department_id) SELECT 1 FROM ancestors WHERE id=NEW.id) THEN RAISE EXCEPTION 'Circular department hierarchy' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END; $$;
CREATE TRIGGER trg_department_hierarchy BEFORE INSERT OR UPDATE OF parent_department_id ON departments FOR EACH ROW EXECUTE FUNCTION guard_department_hierarchy();

-- Read models
CREATE VIEW vacant_positions AS SELECT p.* FROM positions p WHERE p.is_active AND NOT EXISTS (SELECT 1 FROM employee_position_history h WHERE h.position_id=p.id AND h.end_date IS NULL);
CREATE VIEW import_failed_rows AS SELECT r.job_id,r.row_number,r.original_data,e.error_code,e.error_reason FROM import_job_rows r JOIN import_errors e ON e.job_row_id=r.id;

-- Reference seed data. Annual allocations are illustrative, not specified by assignment.
INSERT INTO roles(role_name,description) VALUES ('HR_ADMIN','Organization-wide administration'),('MANAGER','Team management'),('EMPLOYEE','Self-service');
INSERT INTO leave_types(code,name,annual_days) VALUES ('CASUAL','Casual Leave',12),('SICK','Sick Leave',10),('EARNED','Earned Leave',18);
INSERT INTO approval_workflows(workflow_code,version,name,is_active) VALUES ('DEFAULT_LEAVE',1,'Default leave approval',true);
INSERT INTO approval_steps(workflow_id,step_order,step_name,approver_type) SELECT id,1,'Manager approval','DIRECT_MANAGER' FROM approval_workflows WHERE workflow_code='DEFAULT_LEAVE' AND version=1;
INSERT INTO approval_steps(workflow_id,step_order,step_name,approver_type) SELECT id,2,'HR approval','HR_ADMIN' FROM approval_workflows WHERE workflow_code='DEFAULT_LEAVE' AND version=1;
