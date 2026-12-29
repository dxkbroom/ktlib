#ifndef KTLIB_SATTERI_H
#define KTLIB_SATTERI_H
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Allocate a zeroed buffer of size len, then release it with the same len. */
uint8_t *ktlib_satteri_alloc(size_t len);
void ktlib_satteri_free(uint8_t *ptr, size_t len);

/* Binary operation on a native arena handle (see native protocol documentation).
 * status=0: operation-specific binary result; status=1: UTF-8 error message.
 * Returned buffer is owned by caller and must be freed with its exact length.
 */
uint8_t *ktlib_satteri_arena_op(uint32_t op, uint32_t handle,
                               const uint8_t *input, size_t len,
                               size_t *out_len, uint32_t *status);

#ifdef __cplusplus
}
#endif
#endif
