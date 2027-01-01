#ifndef KTLIB_LUMIS_NIEVE_H
#define KTLIB_LUMIS_NIEVE_H
#include <stddef.h>
#include <stdint.h>
uint8_t *ktlib_lumis_nieve_request(const uint8_t *operation, size_t operation_len,
                            const uint8_t *language, size_t language_len,
                            const uint8_t *input, size_t input_len, size_t *output_len);
void ktlib_lumis_nieve_free(uint8_t *pointer, size_t length);
#endif
