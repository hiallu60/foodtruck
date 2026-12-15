Set-Location $PSScriptRoot
$jdk = Join-Path $PSScriptRoot '..\..\work\jdk21.0.13_1'
if(Test-Path "$jdk\bin\java.exe"){
 $env:JAVA_HOME=(Resolve-Path $jdk).Path
 $env:GRADLE_USER_HOME=[IO.Path]::GetFullPath("$jdk\..\gradle")
 $env:JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStoreType=Windows-ROOT -Djavax.net.ssl.trustStore=NONE"
}
$env:ADMIN_PIN=Read-Host 'Set admin PIN for this run'
if(!$env:ADMIN_PIN){throw 'PIN required'}
$env:SPRING_PROFILES_ACTIVE='local'
$env:SERVER_ADDRESS='127.0.0.1'
.\gradlew.bat bootRun
