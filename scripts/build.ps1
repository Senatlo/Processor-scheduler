param(
    [Parameter(Position = 0)]
    [string]$Target = 'test',

    [Parameter(Position = 1)]
    [string]$Filter = ''
)
# Build wrapper (DEL-02 §4). It only lists source files and calls the JDK tools javac, java and jar.
# Usage: powershell -ExecutionPolicy Bypass -File scripts\build.ps1 [clean|compile|test|package|run|dist] [test-filter]
$ErrorActionPreference = 'Stop'
$ReleaseVersion = '1.0.0'   # name of the dist source archive (DEL-02 §5)
$projectRoot = Split-Path -Parent $PSScriptRoot
# Relative paths keep the space in the project folder name out of the javac argument files (DEL-02 §1).
Set-Location -LiteralPath $projectRoot
$javacOptions = @('--release', '17', '-encoding', 'UTF-8', '-Xlint:all,-serial', '-Werror')
$classPath = 'build\classes;build\test-classes'
$script:testExitCode = 0

function Invoke-Jdk([string]$Tool, [string[]]$Arguments) {
    # JDK tools print notices such as "Picked up _JAVA_OPTIONS" on stderr; only the exit code decides success.
    $ErrorActionPreference = 'Continue'
    & $Tool @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Tool exited with code $LASTEXITCODE" }
}

function Write-JavacVersion {
    $ErrorActionPreference = 'Continue'
    # Keep only the version line; notices such as "Picked up _JAVA_OPTIONS" can appear on either stream.
    $version = & javac -version 2>&1 | ForEach-Object { "$_" } | Where-Object { $_ -match '^javac ' } |
        Select-Object -First 1
    Write-Output "Using $version"
    if ($version -notmatch '^javac 17\.') {
        Write-Warning 'The recorded evidence uses JDK 17 (DEL-02 section 1); this javac is a different version.'
    }
}

function Invoke-Clean {
    foreach ($folder in 'build', 'dist') {
        if (Test-Path -LiteralPath $folder) { Remove-Item -LiteralPath $folder -Recurse -Force }
    }
}

function Invoke-Compile {
    if (Test-Path -LiteralPath 'build') { Remove-Item -LiteralPath 'build' -Recurse -Force }
    New-Item -ItemType Directory -Force -Path 'build\classes', 'build\test-classes' | Out-Null
    Write-JavacVersion
    Get-ChildItem -LiteralPath 'src' -Recurse -Filter *.java | Resolve-Path -Relative |
        Set-Content -Encoding ascii 'build\sources.txt'
    Invoke-Jdk 'javac' ($javacOptions + @('-d', 'build\classes', '@build\sources.txt'))
    Get-ChildItem -LiteralPath 'test' -Recurse -Filter *.java | Resolve-Path -Relative |
        Set-Content -Encoding ascii 'build\test-sources.txt'
    Invoke-Jdk 'javac' ($javacOptions + @('-cp', 'build\classes', '-d', 'build\test-classes',
            '@build\test-sources.txt'))
}

function Invoke-Tests {
    Invoke-Compile
    $runnerArguments = @('-cp', $classPath, 'scheduler.testing.TestRunner')
    if ($Filter) { $runnerArguments += $Filter }
    $ErrorActionPreference = 'Continue'
    & java @runnerArguments
    $script:testExitCode = $LASTEXITCODE
}

function Invoke-Package {
    Invoke-Tests
    if ($script:testExitCode -ne 0) { exit $script:testExitCode }
    if (-not (Test-Path -LiteralPath 'build\classes\scheduler\Main.class')) {
        [Console]::Error.WriteLine('Cannot package: scheduler.Main does not exist yet. ' +
            'The runnable application is planned for Phase D (DEL-05).')
        exit 1
    }
    New-Item -ItemType Directory -Force -Path 'dist' | Out-Null
    Invoke-Jdk 'jar' @('--create', '--file', 'dist\cpu-scheduling-simulator.jar', '--main-class', 'scheduler.Main',
        '-C', 'build\classes', '.')
    Copy-Item -LiteralPath 'dist\cpu-scheduling-simulator.jar' -Destination 'dist\cpu-scheduling-simulator-cpu-memory.jar'
}

try {
    switch ($Target) {
        'clean' { Invoke-Clean }
        'compile' { Invoke-Compile }
        'test' { Invoke-Tests; exit $script:testExitCode }
        'package' { Invoke-Package }
        'run' {
            Invoke-Package
            $ErrorActionPreference = 'Continue'
            & java -jar 'dist\cpu-scheduling-simulator.jar'
            exit $LASTEXITCODE
        }
        'dist' {
            Invoke-Package
            $archive = "dist\cpu-scheduling-simulator-$ReleaseVersion-src.zip"
            Invoke-Jdk 'jar' @('--create', '--no-manifest', '--file', $archive,
                'README.md', 'CHANGELOG.md', 'AGENTS.md', 'src', 'test', 'examples', 'scripts', 'docs')
        }
        default {
            [Console]::Error.WriteLine('usage: scripts\build.ps1 [clean|compile|test|package|run|dist] [test-filter]')
            exit 2
        }
    }
    exit 0
} catch {
    [Console]::Error.WriteLine('build.ps1: ' + $_.Exception.Message)
    exit 1
}
