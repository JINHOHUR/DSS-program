@echo off
title DSS 수출입 관리 (웹)
cd /d "%~dp0"
set "JAVA_HOME=C:\Users\허진호\tools\jdk17\jdk-17.0.20.1+1"
set "PATH=%JAVA_HOME%\bin;%PATH%"
if not exist target\biz-web.jar (
  echo 빌드된 파일이 없습니다. 먼저 빌드.bat 을 실행하세요.
  pause
  goto :eof
)
echo 서버를 시작합니다. 브라우저에서 http://localhost:8080 을 여세요.  (종료: 이 창에서 Ctrl+C)
start "" http://localhost:8080
java -Dfile.encoding=UTF-8 -jar target\biz-web.jar
pause
