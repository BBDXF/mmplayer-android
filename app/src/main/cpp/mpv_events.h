// mpv_event -> JSON serialization (docs/JNI_CONTRACT.md "事件 JSON").
#ifndef MPV_EVENTS_H
#define MPV_EVENTS_H

#include <mpv/client.h>

// Serialize one event returned by mpv_wait_event() (event_id != MPV_EVENT_NONE;
// the caller filters NONE). Returns a malloc'd JSON string the caller frees
// with free(); NULL only on allocation failure.
//
// end_file_error: text for the end-file "error" field (bridge error cache;
// NULL is treated as ""). Event names come from mpv_event_name(); the single
// override is "log-message" -> "log" per the contract.
char *mpv_event_to_json(const mpv_event *ev, const char *end_file_error);

#endif // MPV_EVENTS_H