#!/usr/bin/env bash
# Build wrapper (DEL-02 §4). It only lists source files and calls the JDK tools javac, java and jar.
# Usage: scripts/build.sh [clean|compile|test|package|run|dist] [test-filter]
set -euo pipefail

cd "$(dirname "$0")/.."
target="${1:-test}"
filter="${2:-}"
release_version="1.0.0"   # name of the dist source archive (DEL-02 §5)
javac_options=(--release 17 -encoding UTF-8 -Xlint:all,-serial -Werror)

# The Windows JDK needs ';' as the class-path separator, also when it is called from Git Bash (DEL-02 §3.1).
case "$(uname -s)" in
    MINGW* | MSYS* | CYGWIN*) separator=';' ;;
    *) separator=':' ;;
esac
classpath="build/classes${separator}build/test-classes"

clean() {
    rm -rf build dist
}

compile() {
    rm -rf build
    mkdir -p build/classes build/test-classes
    local version
    # Keep only the version line; notices such as "Picked up _JAVA_OPTIONS" can appear on either stream.
    version="$(javac -version 2>&1 | grep '^javac ' | head -n 1 || true)"
    echo "Using ${version}"
    case "${version}" in
        "javac 17."*) ;;
        *) echo "warning: the recorded evidence uses JDK 17 (DEL-02 section 1);" \
               "this javac is a different version." >&2 ;;
    esac
    find src -name "*.java" > build/sources.txt
    javac "${javac_options[@]}" -d build/classes @build/sources.txt
    find test -name "*.java" > build/test-sources.txt
    javac "${javac_options[@]}" -cp build/classes -d build/test-classes @build/test-sources.txt
}

run_tests() {
    compile
    local arguments=(-cp "${classpath}" scheduler.testing.TestRunner)
    if [ -n "${filter}" ]; then
        arguments+=("${filter}")
    fi
    java "${arguments[@]}"
}

package() {
    run_tests
    if [ ! -f build/classes/scheduler/Main.class ]; then
        echo "Cannot package: scheduler.Main does not exist yet." \
             "The runnable application is planned for Phase D (DEL-05)." >&2
        exit 1
    fi
    mkdir -p dist
    jar --create --file dist/cpu-scheduling-simulator.jar --main-class scheduler.Main -C build/classes .
    cp -- dist/cpu-scheduling-simulator.jar dist/cpu-scheduling-simulator-cpu-memory.jar
}

case "${target}" in
    clean) clean ;;
    compile) compile ;;
    test) run_tests ;;
    package) package ;;
    run) package; java -jar dist/cpu-scheduling-simulator.jar ;;
    dist)
        package
        jar --create --no-manifest --file "dist/cpu-scheduling-simulator-${release_version}-src.zip" \
            README.md CHANGELOG.md AGENTS.md src test examples scripts docs
        ;;
    *)
        echo "usage: scripts/build.sh [clean|compile|test|package|run|dist] [test-filter]" >&2
        exit 2
        ;;
esac
