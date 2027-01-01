package io.github.dxkbroom.examples.uikit.gallery

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

val JsonNodeTest by testSuite {
    test("JSON pointers escape object keys and distinguish equal siblings") {
        val node = JsonNode("root", "", Json.parseToJsonElement("""{"a~/b":["kt","kt"]}"""))
        assertEquals(
            listOf("/a~0~1b/0", "/a~0~1b/1"),
            node.children.single().children.map { it.pointer },
        )
    }
}
