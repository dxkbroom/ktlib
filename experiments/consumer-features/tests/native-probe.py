"""Probe the actual exported Rust ABI, bypassing the Kotlin catalog."""
import ctypes
import json
import pathlib
import sys

SAMPLES = {
    "json": '{"name":"ktlib","enabled":true}',
    "kotlin": 'val greeting = "Hola"',
    "blood": "fn main() { let answer = 42; }",
}
PROFILES = {"json": {"json"}, "kotlin-blood": {"kotlin", "blood"}}


def verify(profile, library):
    native = ctypes.CDLL(str(pathlib.Path(library).resolve()))
    request = native.ktlib_lumis_request
    request.argtypes = [
        ctypes.c_char_p, ctypes.c_size_t,
        ctypes.c_char_p, ctypes.c_size_t,
        ctypes.c_char_p, ctypes.c_size_t,
        ctypes.POINTER(ctypes.c_size_t),
    ]
    request.restype = ctypes.c_void_p
    free = native.ktlib_lumis_free
    free.argtypes = [ctypes.c_void_p, ctypes.c_size_t]
    free.restype = None
    for language, source in SAMPLES.items():
        op = b"highlight"
        lang = language.encode()
        data = source.encode()
        length = ctypes.c_size_t()
        pointer = request(op, len(op), lang, len(lang), data, len(data), ctypes.byref(length))
        try:
            result = json.loads(ctypes.string_at(pointer, length.value))
        finally:
            free(pointer, length.value)
        assert ("value" in result) == (language in PROFILES[profile]), result
        print(profile, language, "supported" if "value" in result else "absent")


if __name__ == "__main__":
    verify("json", sys.argv[1])
    verify("kotlin-blood", sys.argv[2])
