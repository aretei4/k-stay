@echo off
rem Starts the K-Stay licence and backup service on Windows, for local use.
rem
rem Same job as run.sh: change into this script's own directory first, so the
rem application finds the .env sitting beside the jar. Started from anywhere
rem else it comes up with no admin key and no database URL, and says so only in
rem its startup log.

setlocal
cd /d "%~dp0"

if not defined TZ set TZ=Asia/Kolkata

for %%f in (hotelbook-backend-*.jar) do set JAR=%%f

if not defined JAR (
  echo no hotelbook-backend-*.jar in %CD% 1>&2
  exit /b 1
)

if not exist ".env" (
  echo warning: no .env in %CD% 1>&2
  if not defined ADMIN_API_KEY (
    echo warning: ADMIN_API_KEY is not set either, so administration will 1>&2
    echo          answer 401 to every request, including yours. 1>&2
  )
)

echo starting %JAR% from %CD%
java -jar "%JAR%" %*
