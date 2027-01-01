//! Strict tool-call parser and provenance guard for the in-app personal assistant.
//! Only the 8 explicitly permitted tools may ever be returned, and only when the call
//! originated from an explicit owner command inside the assistant screen.

use serde::{Deserialize, Serialize};
use serde_json::Value;

pub const ALLOWED_TOOLS: &[&str] = &[
    "search_messages",
    "read_conversation",
    "draft_reply",
    "send_sms",
    "add_to_allow_list",
    "remove_from_allow_list",
    "pause_auto_reply",
    "set_reminder",
    "list_waiting",
];

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ValidatedToolCall {
    pub tool: String,
    pub arguments: Value,
    pub requires_confirmation: bool,
    pub allowed: bool,
    pub reason: String,
}

/// Validates a tool name and enforces the owner-origin provenance rule and confirmation matrix.
pub fn validate_tool_call(
    tool_name: &str,
    arguments: Value,
    origin_is_owner_command: bool,
) -> ValidatedToolCall {
    let normalized = tool_name.trim().to_ascii_lowercase();

    if !origin_is_owner_command {
        return ValidatedToolCall {
            tool: normalized,
            arguments: Value::Object(Default::default()),
            requires_confirmation: true,
            allowed: false,
            reason: "Blocked: tool calls may only originate from an owner command, never from incoming message content.".to_string(),
        };
    }

    if !ALLOWED_TOOLS.contains(&normalized.as_str()) {
        return ValidatedToolCall {
            tool: normalized,
            arguments: Value::Object(Default::default()),
            requires_confirmation: true,
            allowed: false,
            reason: "Blocked: unrecognized tool name.".to_string(),
        };
    }

    if !arguments.is_object() {
        return ValidatedToolCall {
            tool: normalized,
            arguments: Value::Object(Default::default()),
            requires_confirmation: true,
            allowed: false,
            reason: "Blocked: tool arguments must be a JSON object.".to_string(),
        };
    }

    let requires_confirmation = matches!(
        normalized.as_str(),
        "send_sms" | "add_to_allow_list" | "remove_from_allow_list"
    );

    ValidatedToolCall {
        tool: normalized,
        arguments,
        requires_confirmation,
        allowed: true,
        reason: String::new(),
    }
}

/// Parses a fallback JSON reply from models that lack native tool/function calling.
/// Accepts either:
/// - `{"tool_call": {"name": "...", "arguments": {...}}, "message": "..."}`
/// - `{"tool": "...", "arguments": {...}}`
/// - plain text (returned with `tool_call: null`)
pub fn parse_fallback_assistant_json(
    raw_content: &str,
    origin_is_owner_command: bool,
) -> String {
    let trimmed = raw_content.trim();
    let candidate = extract_json_object(trimmed);

    if let Some(json_str) = candidate {
        if let Ok(val) = serde_json::from_str::<Value>(json_str) {
            let (name_opt, args_opt, msg_opt) = if let Some(tc) = val.get("tool_call") {
                (
                    tc.get("name").and_then(|v| v.as_str()),
                    tc.get("arguments").cloned(),
                    val.get("message").and_then(|v| v.as_str()),
                )
            } else if val.get("tool").is_some() {
                (
                    val.get("tool").and_then(|v| v.as_str()),
                    val.get("arguments").cloned(),
                    val.get("message").and_then(|v| v.as_str()),
                )
            } else {
                (None, None, val.get("message").and_then(|v| v.as_str()))
            };

            if let Some(name) = name_opt {
                let args = args_opt.unwrap_or_else(|| Value::Object(Default::default()));
                let validated = validate_tool_call(name, args, origin_is_owner_command);
                return serde_json::json!({
                    "message": msg_opt.unwrap_or(""),
                    "tool_call": validated
                })
                .to_string();
            }

            if let Some(msg) = msg_opt {
                return serde_json::json!({
                    "message": msg,
                    "tool_call": Value::Null
                })
                .to_string();
            }
        }
    }

    serde_json::json!({
        "message": trimmed,
        "tool_call": Value::Null
    })
    .to_string()
}

fn extract_json_object(input: &str) -> Option<&str> {
    if input.starts_with('{') && input.ends_with('}') {
        return Some(input);
    }
    // Handle fenced ```json ... ``` blocks returned by fallback providers.
    if let Some(start) = input.find("```json") {
        let rest = &input[start + 7..];
        if let Some(end) = rest.find("```") {
            let inner = rest[..end].trim();
            if inner.starts_with('{') && inner.ends_with('}') {
                return Some(inner);
            }
        }
    }
    let first = input.find('{')?;
    let last = input.rfind('}')?;
    if last > first {
        Some(&input[first..=last])
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn blocks_tool_call_from_message_origin() {
        let v = validate_tool_call(
            "send_sms",
            serde_json::json!({"to": "+1555", "body": "hi"}),
            false,
        );
        assert!(!v.allowed);
    }

    #[test]
    fn blocks_unknown_tool() {
        let v = validate_tool_call("delete_all_sms", serde_json::json!({}), true);
        assert!(!v.allowed);
    }

    #[test]
    fn parses_json_fallback() {
        let raw = r#"{"message":"Checking.","tool_call":{"name":"search_messages","arguments":{"query":"rent"}}}"#;
        let parsed: Value = serde_json::from_str(&parse_fallback_assistant_json(raw, true)).unwrap();
        assert_eq!(parsed["tool_call"]["allowed"], true);
        assert_eq!(parsed["tool_call"]["requires_confirmation"], false);
        assert_eq!(parsed["tool_call"]["tool"], "search_messages");
    }
}
