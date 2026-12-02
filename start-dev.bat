@echo off
setlocal
cd /d "%~dp0"

if not exist .env (
  echo Please copy .env.example to .env and configure the development database.
  exit /b 1
)

docker compose -f docker-compose.dev.yml up -d postgres
if errorlevel 1 exit /b 1

echo The database must already contain the application schema. See QUICKSTART.md.
cd backend_spring
start "LoveZs Spring" cmd /k "mvn spring-boot:run -Dspring-boot.run.arguments=--spring.config.import=optional:file:../.env[.properties]"
cd ..\frontend_vue
start "LoveZs Vue" cmd /k "npm run dev"

endlocal
