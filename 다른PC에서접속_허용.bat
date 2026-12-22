@echo off
chcp 949 >nul
title DSS 업무 웹 - 다른 PC 접속 허용 (방화벽)
echo.
echo  이 PC 의 8080 포트를 사내망에 열어 다른 PC 에서 접속할 수 있게 합니다.
echo  (관리자 권한으로 실행해야 합니다 - 파일 우클릭 ^> 관리자 권한으로 실행)
echo.
netsh advfirewall firewall delete rule name="DSS 업무 웹 8080" >nul 2>&1
netsh advfirewall firewall add rule name="DSS 업무 웹 8080" dir=in action=allow protocol=TCP localport=8080 profile=any
if errorlevel 1 (
  echo.
  echo  [오류] 규칙을 추가하지 못했습니다 - 관리자 권한으로 다시 실행하세요.
  pause
  goto :eof
)
echo.
echo  방화벽 허용 완료.
echo.
powershell -NoProfile -Command "Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' } | ForEach-Object { '  다른 PC 주소 : http://' + $_.IPAddress + ':8080' }"
echo    컴퓨터 이름으로도 됩니다 : http://%COMPUTERNAME%:8080
echo.
echo  ※ 이 PC 와 실행.bat 이 켜져 있어야 다른 PC 에서 보입니다.
echo.
pause