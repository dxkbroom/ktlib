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

/*
 * Input is UTF-8; gfm is 0 or 1. Returns an owned buffer (not NUL-terminated).
 * status=0: MDAST JSON. status=1: UTF-8 error message.
 * out_len and status must point to writable storage; may be unaligned.
 * Free returned buffer with ktlib_satteri_free(ptr, out_len).
 */
uint8_t *ktlib_satteri_parse(const uint8_t *input, size_t len, uint32_t gfm,
                            size_t *out_len, uint32_t *status);

#ifdef __cplusplus
}
#endif
#endif
