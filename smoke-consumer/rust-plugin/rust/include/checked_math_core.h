#ifndef CHECKED_MATH_CORE_H
#define CHECKED_MATH_CORE_H

#include <stdint.h>

/* Returns -1 if the square cannot fit in a signed 32-bit integer. */
int32_t checked_square(int32_t value);

#endif
