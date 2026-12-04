@if "%DEBUG%"=="" @echo off
if "%OS%"=="Windows_NT" setlocal
set DIRNAME=%~dp0
if "%DIRNAME%"=="" set DIRNAME=.
set APP_BASE_NAME=%~n0
set APP_HOME=%DIRNAME%
for %%i in ("%APP_HOME%") do set APP_HOME=%%~fi
set DEFAULT_JVM_OPTS="-Xmx64m" "-Xms64m"
if defined JAVA_HOME goto findJavaFromJavaHome
set JAVA_EXE=java.exe
goto execute
:findJavaFromJavaHome
set JAVA_HOME=%JAVA_HOME:"=%
set JAVA_EXE=%JAVA_HOME%/bin/java.exe
:execute
set CLASSPATH=%APP_HOME%\gradle\wrapper\gradle-wrapper.jar
if not exist "%CLASSPATH%" (
    where gradle >nul 2>nul
    if not errorlevel 1 (
        echo Bootstrapping gradle\wrapper\gradle-wrapper.jar for Gradle 8.7...
        pushd "%APP_HOME%"
        call gradle wrapper --gradle-version 8.7
        popd
        if errorlevel 1 exit /b 1
    ) else (
        echo ERROR: Missing %CLASSPATH% 1>&2
        echo Run "gradle wrapper --gradle-version 8.7" once, or open FinderX in Android Studio. 1>&2
        exit /b 1
    )
)
"%JAVA_EXE%" %DEFAULT_JVM_OPTS% %JAVA_OPTS% %GRADLE_OPTS% "-Dorg.gradle.appname=%APP_BASE_NAME%" -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %*
if "%OS%"=="Windows_NT" endlocal
