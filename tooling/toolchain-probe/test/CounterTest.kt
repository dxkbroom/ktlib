package probe

import kotlin.test.Test
import kotlin.test.assertEquals

class CounterTest {
    @Test
    fun increment() {
        assertEquals(3, next(2))
    }
}
