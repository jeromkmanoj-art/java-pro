$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$TomcatHome = "C:\Program Files\Apache Software Foundation\apache-tomcat-10.1.60"
$TomcatBase = Join-Path $ProjectRoot "tomcat-base"
$JavaHome = "C:\Program Files (x86)\java\jdk-26.0.2.1"
$AppUrl = "http://localhost:8080/cam/"

Write-Host "`nBuilding Camera Rental System..." -ForegroundColor Cyan

if (!(Test-Path "$TomcatHome\bin\startup.bat")) {
    throw "Tomcat was not found at $TomcatHome"
}
if (!(Test-Path "$JavaHome\bin\java.exe")) {
    throw "Java was not found at $JavaHome"
}

Push-Location $ProjectRoot
try {
    & mvn package -DskipTests
    if ($LASTEXITCODE -ne 0) {
        throw "Maven could not build target\cam.war"
    }
} finally {
    Pop-Location
}

$env:JAVA_HOME = $JavaHome
$env:CATALINA_HOME = $TomcatHome
$env:CATALINA_BASE = $TomcatBase

foreach ($Directory in @("conf", "logs", "temp", "work", "webapps")) {
    New-Item -ItemType Directory -Force -Path (Join-Path $TomcatBase $Directory) | Out-Null
}

$BaseServerXml = Join-Path $TomcatBase "conf\server.xml"
if (!(Test-Path $BaseServerXml)) {
    Copy-Item "$TomcatHome\conf\*" (Join-Path $TomcatBase "conf") -Recurse -Force
}

$ServerXml = Get-Content $BaseServerXml -Raw
if ($ServerXml -match '<Server\s+port="8005"') {
    $ServerXml = $ServerXml -replace '<Server\s+port="8005"', '<Server port="18005"'
    Set-Content -Path $BaseServerXml -Value $ServerXml -Encoding UTF8
}

$WarPath = Join-Path $ProjectRoot "target\cam.war"
Copy-Item $WarPath (Join-Path $TomcatBase "webapps\cam.war") -Force

$ManagerApp = Join-Path $TomcatBase "webapps\manager"
if (!(Test-Path (Join-Path $ManagerApp "WEB-INF\web.xml"))) {
    Copy-Item (Join-Path $TomcatHome "webapps\manager") $ManagerApp -Recurse -Force
}

$Port = Test-NetConnection localhost -Port 8080 -InformationLevel Quiet
if (!$Port) {
    Write-Host "Starting Tomcat..." -ForegroundColor Yellow
    Start-Process -FilePath "$TomcatHome\bin\startup.bat" -WorkingDirectory "$TomcatHome\bin"
} else {
    Write-Host "Tomcat is already running; the WAR has been deployed to its writable Tomcat base." -ForegroundColor Green
}

$Ready = $false
for ($i = 1; $i -le 30; $i++) {
    Start-Sleep -Seconds 1
    try {
        $Response = Invoke-WebRequest -Uri $AppUrl -UseBasicParsing -TimeoutSec 3
        if ($Response.StatusCode -eq 200) {
            $Ready = $true
            break
        }
    } catch {
        # Keep waiting while Tomcat deploys the WAR.
    }
}

if (!$Ready) {
    throw "Tomcat did not make $AppUrl available. Check $TomcatBase\logs."
}

Write-Host "`nCamera Rental System is ready: $AppUrl" -ForegroundColor Green
Start-Process $AppUrl
