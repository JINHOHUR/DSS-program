@echo off
title DSS 내자·외자 업무 (웹) - 빌드
cd /d "%~dp0"
set "JAVA_HOME=C:\Users\허진호\tools\jdk17\jdk-17.0.20.1+1"
set "PATH=%JAVA_HOME%\bin;C:\Users\허진호\tools\apache-maven-3.9.9\bin;%PATH%"
call mvn -q -DskipTests package
if errorlevel 1 (
  echo.
  echo [오류] 빌드 실패. 위 메시지를 확인하세요.
) else (
  echo.
  echo 빌드 완료: target\biz-web.jar   -> 실행.bat 으로 시작하세요.
)
pause
