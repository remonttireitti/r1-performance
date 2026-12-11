#pragma once
#include <openssl/evp.h>
static inline int mbedtls_pkcs5_pbkdf2_hmac_ext(int md, const unsigned char *pw, size_t pwlen, const unsigned char *salt,
                                                size_t slen, unsigned int iter, unsigned int klen, unsigned char *out)
{ return PKCS5_PBKDF2_HMAC((const char *)pw, pwlen, salt, slen, iter, EVP_sha256(), klen, out) == 1 ? 0 : -1; }
