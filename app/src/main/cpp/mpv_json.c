#include "mpv_json.h"

#include <inttypes.h>
#include <math.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

// ------------------------------------------------------------------ js_buf

static int js_buf_reserve(js_buf *b, size_t need) {
    if (b->cap >= need) return 1;
    size_t cap = b->cap ? b->cap : 256;
    while (cap < need) cap *= 2;
    char *grown = realloc(b->data, cap);
    if (!grown) {
        b->failed = 1;
        return 0;
    }
    b->data = grown;
    b->cap = cap;
    return 1;
}

void js_buf_init(js_buf *b) {
    b->data = NULL;
    b->len = 0;
    b->cap = 0;
    b->failed = 0;
}

void js_buf_free(js_buf *b) {
    free(b->data);
    b->data = NULL;
    b->len = 0;
    b->cap = 0;
}

void js_buf_putc(js_buf *b, char c) {
    if (!js_buf_reserve(b, b->len + 2)) return;
    b->data[b->len++] = c;
    b->data[b->len] = '\0';
}

void js_buf_puts(js_buf *b, const char *s) {
    size_t n = strlen(s);
    if (!js_buf_reserve(b, b->len + n + 1)) return;
    memcpy(b->data + b->len, s, n);
    b->len += n;
    b->data[b->len] = '\0';
}

void js_buf_printf(js_buf *b, const char *fmt, ...) {
    char stackbuf[128];
    va_list ap;

    va_start(ap, fmt);
    int n = vsnprintf(stackbuf, sizeof stackbuf, fmt, ap);
    va_end(ap);
    if (n < 0) {
        b->failed = 1;
        return;
    }
    if (!js_buf_reserve(b, b->len + (size_t)n + 1)) return;
    va_start(ap, fmt);
    vsnprintf(b->data + b->len, b->cap - b->len, fmt, ap);
    va_end(ap);
    b->len += (size_t)n;
    b->data[b->len] = '\0';
}

// Escape `s` (n bytes) into the buffer, wrapped in double quotes.
// Byte-wise scan: every byte of a multi-byte UTF-8 sequence is >= 0x80, so
// escaping ASCII control bytes cannot split a sequence -> UTF-8 passthrough.
static void js_escape_n(js_buf *b, const char *s, size_t n) {
    js_buf_putc(b, '"');
    for (size_t i = 0; i < n; i++) {
        unsigned char c = (unsigned char)s[i];
        switch (c) {
            case '"':  js_buf_puts(b, "\\\""); break;
            case '\\': js_buf_puts(b, "\\\\"); break;
            case '\n': js_buf_puts(b, "\\n"); break;
            case '\r': js_buf_puts(b, "\\r"); break;
            case '\t': js_buf_puts(b, "\\t"); break;
            case '\b': js_buf_puts(b, "\\b"); break;
            case '\f': js_buf_puts(b, "\\f"); break;
            default:
                if (c < 0x20) js_buf_printf(b, "\\u%04x", c);
                else js_buf_putc(b, (char)c);
        }
    }
    js_buf_putc(b, '"');
}

void js_buf_escape(js_buf *b, const char *s) {
    if (!s) s = "";
    js_escape_n(b, s, strlen(s));
}

// ------------------------------------------------------------------ nodes

// Format a finite double: shortest round-tripping representation, plus a
// trailing ".0" when the result has no '.' or exponent so consumers (Gson)
// read integral doubles back as doubles rather than longs. Non-finite
// (NaN/inf) -> null per the contract.
static void js_buf_double(js_buf *b, double d) {
    char num[64];
    if (!isfinite(d)) {
        js_buf_puts(b, "null");
        return;
    }
    int n = snprintf(num, sizeof num, "%.15g", d);
    if (n < 0 || (size_t)n >= sizeof num || strtod(num, NULL) != d)
        n = snprintf(num, sizeof num, "%.17g", d);
    if (n < 0) {
        js_buf_puts(b, "null");
        return;
    }
    js_buf_puts(b, num);
    if (!strpbrk(num, ".eE")) js_buf_puts(b, ".0");
}

void mpv_node_to_json(js_buf *b, const mpv_node *node, int depth) {
    if (!node || depth >= MPV_JSON_MAX_DEPTH) {
        js_buf_puts(b, "null");
        return;
    }
    switch (node->format) {
        case MPV_FORMAT_FLAG:
            js_buf_puts(b, node->u.flag ? "true" : "false");
            break;
        case MPV_FORMAT_INT64:
            js_buf_printf(b, "%" PRId64, node->u.int64);
            break;
        case MPV_FORMAT_DOUBLE:
            js_buf_double(b, node->u.double_);
            break;
        case MPV_FORMAT_STRING:
        case MPV_FORMAT_OSD_STRING:
            js_buf_escape(b, node->u.string);
            break;
        case MPV_FORMAT_NODE_ARRAY: {
            struct mpv_node_list *l = node->u.list;
            js_buf_putc(b, '[');
            for (int i = 0; l && i < l->num; i++) {
                if (i > 0) js_buf_putc(b, ',');
                mpv_node_to_json(b, &l->values[i], depth + 1);
            }
            js_buf_putc(b, ']');
            break;
        }
        case MPV_FORMAT_NODE_MAP: {
            struct mpv_node_list *l = node->u.list;
            js_buf_putc(b, '{');
            for (int i = 0; l && i < l->num; i++) {
                if (i > 0) js_buf_putc(b, ',');
                js_buf_escape(b, l->keys ? l->keys[i] : NULL);
                js_buf_putc(b, ':');
                mpv_node_to_json(b, &l->values[i], depth + 1);
            }
            js_buf_putc(b, '}');
            break;
        }
        case MPV_FORMAT_NONE:
        default:
            // NONE and anything unknown (e.g. BYTE_ARRAY) -> null.
            js_buf_puts(b, "null");
            break;
    }
}

char *mpv_node_to_json_alloc(const mpv_node *node) {
    js_buf b;
    js_buf_init(&b);
    mpv_node_to_json(&b, node, 0);
    if (b.failed || !b.data) {
        js_buf_free(&b);
        return NULL;
    }
    return b.data; // caller frees with free()
}