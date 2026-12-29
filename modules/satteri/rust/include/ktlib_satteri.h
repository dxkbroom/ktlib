#ifndef KTLIB_SATTERI_H
#define KTLIB_SATTERI_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif

/* All results are owned buffers. Status=0 success, status=1 UTF-8 diagnostic.
 * Free with the exact returned length, even for empty results. */
uint8_t *ktlib_satteri_alloc(size_t len);
void ktlib_satteri_free(uint8_t *ptr, size_t len);
uint8_t *ktlib_satteri_parse(const uint8_t *input, size_t input_len, uint32_t flags, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_close(uint32_t handle, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_walk(uint32_t handle, const uint8_t *input, size_t input_len, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_get_nodes(uint32_t handle, const uint8_t *input, size_t input_len, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_apply(uint32_t handle, const uint8_t *input, size_t input_len, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_convert(uint32_t handle, const uint8_t *options, size_t options_len, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_render(uint32_t handle, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_apply_convert(uint32_t handle, const uint8_t *input, size_t input_len, const uint8_t *options, size_t options_len, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_apply_render(uint32_t handle, const uint8_t *input, size_t input_len, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_materialize(uint32_t handle, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_parse_render(const uint8_t *input, size_t input_len, uint32_t flags, const uint8_t *options, size_t options_len, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_compile(uint32_t handle, const uint8_t *options, size_t options_len, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_apply_compile(uint32_t handle, const uint8_t *input, size_t input_len, const uint8_t *options, size_t options_len, size_t *out_len, uint32_t *status);

uint8_t *ktlib_satteri_relation(uint32_t handle, const uint8_t *input, size_t input_len, size_t *out_len, uint32_t *status);
uint8_t *ktlib_satteri_text_content(uint32_t handle, const uint8_t *input, size_t input_len, size_t *out_len, uint32_t *status);

uint8_t *ktlib_satteri_frontmatter(uint32_t handle, size_t *out_len, uint32_t *status);

#ifdef __cplusplus
}
#endif
#endif
