CREATE TABLE IF NOT EXISTS company (id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::text, name TEXT NOT NULL CHECK(length(trim(name)) > 0));
CREATE TABLE IF NOT EXISTS vacancy (id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::text, company_id TEXT NOT NULL REFERENCES company(id), title TEXT NOT NULL CHECK(length(trim(title)) > 0), specialization TEXT NOT NULL CHECK(length(trim(specialization)) > 0), min_experience_years INTEGER NOT NULL CHECK(min_experience_years >= 0), salary_budget_max NUMERIC NOT NULL CHECK(salary_budget_max > 0), status TEXT NOT NULL CHECK(status IN ('OPEN','CLOSED')));
CREATE TABLE IF NOT EXISTS candidate (id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::text, name TEXT NOT NULL CHECK(length(trim(name)) > 0), specialization TEXT NOT NULL CHECK(length(trim(specialization)) > 0), experience_years INTEGER NOT NULL CHECK(experience_years >= 0), salary_expectation NUMERIC NOT NULL CHECK(salary_expectation > 0));
CREATE TABLE IF NOT EXISTS application (id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::text, vacancy_id TEXT NOT NULL REFERENCES vacancy(id), candidate_id TEXT NOT NULL REFERENCES candidate(id), status TEXT NOT NULL CHECK(status IN ('PROPOSED','ACCEPTED','REJECTED','OFFER_CONFIRMED','STARTED')), UNIQUE(vacancy_id,candidate_id));
CREATE TABLE IF NOT EXISTS application_history (id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::text, application_id TEXT NOT NULL REFERENCES application(id), from_status TEXT CHECK(from_status IN ('PROPOSED','ACCEPTED','REJECTED','OFFER_CONFIRMED','STARTED')), to_status TEXT NOT NULL CHECK(to_status IN ('PROPOSED','ACCEPTED','REJECTED','OFFER_CONFIRMED','STARTED')), actor_role TEXT NOT NULL CHECK(actor_role IN ('RECRUITER','COMPANY')), changed_at TIMESTAMP WITH TIME ZONE NOT NULL, reason TEXT);
CREATE TABLE IF NOT EXISTS relocation_item (id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::text, application_id TEXT NOT NULL REFERENCES application(id), item_name TEXT NOT NULL CHECK(length(trim(item_name)) > 0), completed BOOLEAN NOT NULL, UNIQUE(application_id,item_name));
CREATE INDEX IF NOT EXISTS idx_vacancy_company ON vacancy(company_id);
CREATE INDEX IF NOT EXISTS idx_application_candidate ON application(candidate_id);
CREATE INDEX IF NOT EXISTS idx_history_application ON application_history(application_id,changed_at,id);

ALTER TABLE company ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;
ALTER TABLE vacancy ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;
ALTER TABLE candidate ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;
ALTER TABLE application ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;
ALTER TABLE application_history ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;
ALTER TABLE relocation_item ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;
