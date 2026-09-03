CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS "pgcrypto";
CREATE TABLE challenges (id uuid PRIMARY KEY DEFAULT gen_random_uuid(), client_request_id text UNIQUE NOT NULL, title text NOT NULL, description text, category text CHECK(category IN ('governance','livelihood')), geom geography(Point,4326) NOT NULL, status text NOT NULL CHECK(status IN ('processing','awaiting_verify','verified','claimed','funded','completed')) DEFAULT 'processing', tags text[] DEFAULT '{}', media_key text, upvotes int DEFAULT 0, verifications int DEFAULT 0, created_at timestamptz DEFAULT now());
CREATE INDEX idx_challenges_geom ON challenges USING GIST(geom);
CREATE TABLE universities (id uuid PRIMARY KEY DEFAULT gen_random_uuid(), name text NOT NULL, geom geography(Point,4326) NOT NULL);
INSERT INTO universities (name, geom) VALUES ('BIT Mesra', ST_MakePoint(85.43,23.41)::geography), ('Ranchi Univ', ST_MakePoint(85.30,23.35)::geography);
CREATE TABLE audit_log (id uuid PRIMARY KEY DEFAULT gen_random_uuid(), challenge_id uuid REFERENCES challenges(id), actor_id text NOT NULL, actor_type text NOT NULL, action text NOT NULL, payload jsonb, created_at timestamptz DEFAULT now());
-- Append-only rule: REVOKE UPDATE, DELETE on audit_log from app user
CREATE TABLE verifications (challenge_id uuid REFERENCES challenges(id), verifier_id text NOT NULL, verifier_type text NOT NULL, created_at timestamptz DEFAULT now(), PRIMARY KEY(challenge_id, verifier_id));
CREATE TABLE claims (challenge_id uuid REFERENCES challenges(id), claimer_id text NOT NULL, claimed_at timestamptz DEFAULT now(), expires_at timestamptz DEFAULT now() + interval '72 hours', status text DEFAULT 'active');
CREATE TABLE escrow (id uuid PRIMARY KEY DEFAULT gen_random_uuid(), challenge_id uuid REFERENCES challenges(id), funder_id text NOT NULL, amount numeric NOT NULL, milestones jsonb NOT NULL, released bool DEFAULT false, locked_at timestamptz DEFAULT now());
CREATE TABLE osm_cache (query text PRIMARY KEY, response jsonb, cached_at timestamptz DEFAULT now()); -- For OSM Nominatim cache - respect usage policy 1 req/sec
-- Append-only enforcement (implements the REVOKE intent above for every role:
-- REVOKE alone does not constrain the table owner / localhost superuser).
CREATE OR REPLACE FUNCTION reject_audit_log_mutation() RETURNS trigger AS $$
BEGIN
  RAISE EXCEPTION 'audit_log is append-only: % not allowed', TG_OP;
  RETURN NULL;
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_audit_log_no_update ON audit_log;
CREATE TRIGGER trg_audit_log_no_update BEFORE UPDATE OR DELETE ON audit_log
  FOR EACH ROW EXECUTE FUNCTION reject_audit_log_mutation();
