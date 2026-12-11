#include "mpv_events.h"

#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>

#include "mpv_json.h"

char *mpv_event_to_json(const mpv_event *ev, const char *end_file_error) {
    js_buf b;
    js_buf_init(&b);

    js_buf_puts(&b, "{\"event\":");
    const char *name =
        ev->event_id == MPV_EVENT_LOG_MESSAGE ? "log" : mpv_event_name(ev->event_id);
    if (name) {
        js_buf_escape(&b, name);
    } else {
        // Unknown/future event id: mpv_event_name() returns NULL.
        js_buf_printf(&b, "\"event-%d\"", (int)ev->event_id);
    }

    switch (ev->event_id) {
        case MPV_EVENT_PROPERTY_CHANGE: {
            const mpv_event_property *p = ev->data;
            js_buf_puts(&b, ",\"name\":");
            js_buf_escape(&b, (p && p->name) ? p->name : "");
            js_buf_puts(&b, ",\"value\":");
            if (p && p->format == MPV_FORMAT_NODE && p->data) {
                mpv_node_to_json(&b, p->data, 0);
            } else {
                // Observation failed / property unavailable -> null.
                js_buf_puts(&b, "null");
            }
            break;
        }
        case MPV_EVENT_END_FILE: {
            const mpv_event_end_file *ef = ev->data;
            js_buf_printf(&b, ",\"reason\":%d", ef ? (int)ef->reason : -1);
            js_buf_puts(&b, ",\"error\":");
            js_buf_escape(&b, end_file_error); // "" when nothing cached
            break;
        }
        case MPV_EVENT_PLAYBACK_RESTART: {
            // Contract: reason = data1. mpv sends data == NULL for this event
            // (verified in the prebuilt libmpv.so), so this is 0 in practice;
            // the cast keeps the contract's meaning if data ever carries one.
            long long reason = ev->data ? (long long)(intptr_t)ev->data : 0;
            js_buf_printf(&b, ",\"reason\":%lld", reason);
            break;
        }
        case MPV_EVENT_LOG_MESSAGE: {
            const mpv_event_log_message *lm = ev->data;
            js_buf_puts(&b, ",\"prefix\":");
            js_buf_escape(&b, (lm && lm->prefix) ? lm->prefix : "");
            js_buf_puts(&b, ",\"level\":");
            js_buf_escape(&b, (lm && lm->level) ? lm->level : "");
            js_buf_puts(&b, ",\"text\":");
            js_buf_escape(&b, (lm && lm->text) ? lm->text : "");
            break;
        }
        default:
            // file-loaded / start-file / idle / shutdown / seek / replies /
            // everything else: just {"event":"<name>"}.
            break;
    }

    js_buf_putc(&b, '}');
    if (b.failed || !b.data) {
        js_buf_free(&b);
        return NULL;
    }
    return b.data; // caller frees with free()
}