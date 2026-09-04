ALTER TABLE challenges ADD COLUMN IF NOT EXISTS lang TEXT CHECK(lang IN ('en','hi','bn')) DEFAULT 'en';
ALTER TABLE challenges ADD COLUMN IF NOT EXISTS title_hi TEXT;
ALTER TABLE challenges ADD COLUMN IF NOT EXISTS title_bn TEXT;
CREATE INDEX IF NOT EXISTS idx_challenges_lang ON challenges(lang);
