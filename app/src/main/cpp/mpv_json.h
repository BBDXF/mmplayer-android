// Growable UTF-8 text buffer + mpv_node -> JSON encoder.
//
// Pure C, no JNI: bridge.c and mpv_events.c build JSON into js_buf and hand
// the resulting NUL-terminated strings to NewStringUTF.
//
// Node encoding rules (docs/JNI_CONTRACT.md "node -> JSON 编码"):
//   FLAG -> true/false, INT64 -> number, DOUBLE -> number (non-finite -> null,
//   always with a '.' or exponent so Gson reads it back as a double),
//   STRING/OSD_STRING -> JSON string (escaped, UTF-8 passthrough),
//   NODE_ARRAY -> array, NODE_MAP -> object (string keys),
//   NONE / unknown formats (incl. BYTE_ARRAY) -> null. Depth cap 64.
#ifndef MPV_JSON_H
#define MPV_JSON_H

#include <stddef.h>

#include <mpv/client.h>

#define MPV_JSON_MAX_DEPTH 64

typedef struct {
    char *data;   // NUL-terminated when non-NULL
    size_t len;   // bytes used, excluding the NUL
    size_t cap;   // allocated bytes, including the NUL slot
    int failed;   // sticky allocation-failure flag
} js_buf;

void js_buf_init(js_buf *b);
void js_buf_free(js_buf *b);
void js_buf_putc(js_buf *b, char c);
void js_buf_puts(js_buf *b, const char *s);            // raw bytes, no escaping
void js_buf_printf(js_buf *b, const char *fmt, ...);   // printf-style append
void js_buf_escape(js_buf *b, const char *s);          // quoted + escaped; NULL -> ""

// Encode one node (recursively). depth >= MPV_JSON_MAX_DEPTH encodes as null.
void mpv_node_to_json(js_buf *b, const mpv_node *node, int depth);

// Convenience wrapper: malloc'd JSON text for a node (caller frees with
// free()). Returns NULL only on allocation failure.
char *mpv_node_to_json_alloc(const mpv_node *node);

#endif // MPV_JSON_H