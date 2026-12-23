#!/usr/bin/env bash
# Compila ed esegue davvero sulla JVM i test unitari del dominio Kotlin (LimitEngineTest.kt)
# senza dipendere dal daemon Gradle.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
TC="$HOME/workspace/toolchain"
export JAVA_HOME="$TC/jdk"
export PATH="$JAVA_HOME/bin:$PATH"

OUT="$APP_ROOT/build-manual/unit-tests"
rm -rf "$OUT"
mkdir -p "$OUT/stub" "$OUT/classes"

# Stub minimo per org.junit.Test e org.junit.Assert (usa esattamente il file LimitEngineTest.kt!)
cat > "$OUT/stub/JUnitStub.kt" <<'EOF'
package org.junit

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Test

object Assert {
    @JvmStatic fun assertEquals(expected: Any?, actual: Any?) {
        if (expected != actual) throw AssertionError("Atteso: <$expected>, ricevuto: <$actual>")
    }
    @JvmStatic fun assertNotEquals(unexpected: Any?, actual: Any?) {
        if (unexpected == actual) throw AssertionError("Valore inatteso uguale a: <$actual>")
    }
    @JvmStatic fun assertTrue(condition: Boolean) {
        if (!condition) throw AssertionError("Atteso true, ricevuto false")
    }
    @JvmStatic fun assertFalse(condition: Boolean) {
        if (condition) throw AssertionError("Atteso false, ricevuto true")
    }
    @JvmStatic fun assertNull(actual: Any?) {
        if (actual != null) throw AssertionError("Atteso null, ricevuto: <$actual>")
    }
}
EOF

cat > "$OUT/stub/Runner.kt" <<'EOF'
package it.mereu.tempofamiglia

import org.junit.Test
import java.lang.reflect.InvocationTargetException

fun main() {
    val cls = LimitEngineTest::class.java
    val instance = cls.getDeclaredConstructor().newInstance()
    val methods = cls.declaredMethods.filter { it.isAnnotationPresent(Test::class.java) }.sortedBy { it.name }
    var passed = 0
    var failed = 0
    for (m in methods) {
        try {
            m.invoke(instance)
            println("✔ ${m.name}")
            passed++
        } catch (e: InvocationTargetException) {
            val cause = e.cause ?: e
            println("✖ ${m.name}: ${cause.javaClass.simpleName}: ${cause.message}")
            failed++
        }
    }
    println("\nTotale test JVM: ${passed + failed} | pass: $passed | fail: $failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
EOF

L="$TC/deps/lib"
K="$TC/kotlinc/lib"
DOMAIN_FILES=("$APP_ROOT"/app/src/main/java/it/mereu/tempofamiglia/domain/*.kt)
TEST_FILE="$APP_ROOT/app/src/test/java/it/mereu/tempofamiglia/LimitEngineTest.kt"

java -Xmx1024m -cp "$L/kotlin-compiler-embeddable-2.0.21.jar:$L/kotlin-stdlib-2.0.21.jar:$L/annotations-13.0.jar:$L/kotlinx-coroutines-core-jvm-1.7.3.jar:$K/trove4j.jar" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect \
  -cp "$L/kotlin-stdlib-2.0.21.jar:$L/annotations-13.0.jar" \
  -jvm-target 17 \
  -d "$OUT/classes" \
  "${DOMAIN_FILES[@]}" "$OUT/stub/JUnitStub.kt" "$TEST_FILE" "$OUT/stub/Runner.kt"

java -cp "$OUT/classes:$L/kotlin-stdlib-2.0.21.jar" it.mereu.tempofamiglia.RunnerKt
