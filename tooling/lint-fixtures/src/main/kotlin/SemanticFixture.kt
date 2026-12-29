package io.github.dxkbroom.tooling.lint.fixture

import de.infix.testBalloon.framework.core.testSuite
import kotlin.io.println as emit
import org.junit.jupiter.api.Test as JupiterTest

class Output {
    fun println(value: String): String = value
}

fun fixture(output: Output) {
    emit("aliased Kotlin stdout") // lint: report NoImplicitStdout
    kotlin.io.println("fully qualified Kotlin stdout") // lint: report NoImplicitStdout
    output.println("receiver method; allowed")
    fun println(value: String): String = value
    println("local declaration; allowed")
}

@JupiterTest // lint: report NoJupiterTest
fun aliasedJupiterAnnotation() = Unit

@org.junit.jupiter.api.Test // lint: report NoJupiterTest
fun qualifiedJupiterAnnotation() = Unit

annotation class Test

@Test fun shadowedTestAnnotation() = Unit

val LegitimateTestBalloonSuite by testSuite {
    test("uses TestBalloon's test DSL") { check(1 + 1 == 2) }
}
