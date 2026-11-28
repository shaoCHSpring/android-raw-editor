#!/bin/sh

# ----------------------------------------------------------------------------
# Gradle 启动脚本（POSIX，功能等效于官方 wrapper 脚本）
# ----------------------------------------------------------------------------

# 解析应用目录（支持符号链接）
APP_HOME=$(cd "$(dirname "$0")" >/dev/null && pwd)

CLASSPATH=$APP_HOME/gradle/wrapper/gradle-wrapper.jar

# 确定 Java 命令
if [ -n "$JAVA_HOME" ]; then
    if [ -x "$JAVA_HOME/jre/sh/java" ]; then
        JAVACMD=$JAVA_HOME/jre/sh/java
    else
        JAVACMD=$JAVA_HOME/bin/java
    fi
    if [ ! -x "$JAVACMD" ]; then
        echo "ERROR: JAVA_HOME is set to an invalid directory: $JAVA_HOME" >&2
        exit 1
    fi
else
    JAVACMD=java
    if ! command -v java >/dev/null 2>&1; then
        echo "ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH." >&2
        exit 1
    fi
fi

DEFAULT_JVM_OPTS='"-Dfile.encoding=UTF-8" "-Xmx64m" "-Xms64m"'

# 执行 Gradle（用 eval 以支持带引号的 JVM 参数）
eval "exec \"$JAVACMD\" $DEFAULT_JVM_OPTS $JAVA_OPTS $GRADLE_OPTS \
    \"-Dorg.gradle.appname=$(basename "$0")\" \
    -classpath \"$CLASSPATH\" \
    org.gradle.wrapper.GradleWrapperMain \"\$@\""
