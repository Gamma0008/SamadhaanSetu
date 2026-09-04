# SamadhaanSetu Backend - No Docker

## Prereqs (macOS)

brew install postgresql@15 postgis redis
brew services start postgresql@15
brew services start redis
createdb sicp
psql sicp -c "CREATE EXTENSION postgis; CREATE EXTENSION pgcrypto;"

## Run

cd backend
uv venv --python 3.11
source .venv/bin/activate
uv pip install -e ".[dev]"
cp .env.example .env  # fill R2 keys
uvicorn app.main:app --reload --port 8000

## Verify

psql sicp -c "SELECT PostGIS_Version();"
redis-cli ping  # -> PONG
pytest -v
