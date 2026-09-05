DO $$ BEGIN
  CREATE TYPE user_role AS ENUM ('citizen','student','prof','csr');
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;
DO $$ BEGIN
  CREATE TYPE task_status AS ENUM ('todo','doing','done');
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;
CREATE TABLE IF NOT EXISTS users (id TEXT PRIMARY KEY, role user_role NOT NULL, verified BOOLEAN DEFAULT false, district TEXT, created_at TIMESTAMPTZ DEFAULT now());
CREATE TABLE IF NOT EXISTS tasks (id UUID PRIMARY KEY DEFAULT gen_random_uuid(), challenge_id UUID REFERENCES challenges(id) ON DELETE CASCADE, title TEXT NOT NULL, status task_status DEFAULT 'todo', assignee TEXT REFERENCES users(id), created_by TEXT REFERENCES users(id), created_at TIMESTAMPTZ DEFAULT now());
CREATE INDEX IF NOT EXISTS idx_tasks_challenge ON tasks(challenge_id);
CREATE INDEX IF NOT EXISTS idx_tasks_status ON tasks(status);
INSERT INTO users (id, role, verified, district) VALUES ('prof-01','prof',true,'Bokaro'),('student-01','student',true,'Bokaro'),('csr-01','csr',true,'Bokaro'),('citizen-01','citizen',true,'Bokaro') ON CONFLICT DO NOTHING;
