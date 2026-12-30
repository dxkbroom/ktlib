package io.github.dxkbroom.tooling.lint

import de.infix.testBalloon.framework.core.testSuite
import dev.detekt.api.Config
import io.github.dxkbroom.tooling.detekt.testballoon.detektFixture
import kotlin.test.assertEquals

val NoRedundantPublicTest by testSuite {
    detektFixture().asParameterForEach {
        test(
            "ordinary declarations, type aliases, objects, constructors and constructor properties",
        ) { detekt ->
            val findings =
                detekt.lint(
                    NoRedundantPublic(Config.empty),
                    """
                    public typealias Name = String
                    public class Example public constructor(public val name: Name) {
                        public companion object {
                            public fun create() = Example("a")
                        }
                        public var value: Int = 0
                            public set
                    }
                    public object Singleton
                    public fun topLevel(): Int = 1
                    """
                        .trimIndent(),
                )
            assertEquals(10, findings.size)
        }

        test("public overrides are redundant but widening protected and internal is meaningful") {
            detekt ->
            val findings =
                detekt.lint(
                    NoRedundantPublic(Config.empty),
                    """
                    open class Base {
                        open fun normal(): Int = 1
                        protected open fun widen(): Int = 2
                        internal open fun widenInternal(): Int = 3
                        open val value: Int = 4
                    }
                    class Derived : Base() {
                        public override fun normal(): Int = 1
                        public override fun widen(): Int = 2
                        public override fun widenInternal(): Int = 3
                        public override val value: Int = 4
                    }
                    """
                        .trimIndent(),
                )
            assertEquals(2, findings.size)
        }

        test("comments strings and meaningful visibility are unchanged") { detekt ->
            val findings =
                detekt.lint(
                    NoRedundantPublic(Config.empty),
                    """
                    private class Hidden
                    internal class ModuleOnly
                    val literal = "public fun fake() = Unit"
                    open class Parent {
                        protected open fun member(): Int = 1
                    }
                    class Child : Parent() {
                        override fun member(): Int = 2
                    }
                    """
                        .trimIndent(),
                )
            assertEquals(0, findings.size)
        }
    }
}
