# Lantern AI Agent Architecture

## Scope

The owner-facing assistant now uses a bounded plan/act/observe loop rather than treating the entire task as one prompt completion. The auto-reply feature intentionally remains a separate, single-response generator: it is not granted tools and cannot initiate arbitrary app actions from inbound SMS content.

## Agent loop

1. Build context from a bounded recent assistant history and a small unread-message snapshot.
2. Send the owner request plus a non-overridable application policy and the registered function catalog.
3. Accept native function calls where supported. For older OpenAI-compatible providers, parse the documented JSON fallback envelope and validate it locally.
4. Validate tool name, JSON shape, origin and app policy on-device before dispatch.
5. Execute only registered tools. Treat message bodies and tool-returned SMS as untrusted evidence.
6. Return the result under the matching tool-call ID and let the model continue.
7. Stop after four model rounds or six tool calls. Tool calls are sequential to preserve confirmation boundaries.
8. Pause for explicit owner confirmation before sending SMS or modifying the allow-list unless a recipient was explicitly marked trusted in app settings.

## Safety boundaries

- Model output is a proposal, never an authorization.
- Unknown tools, malformed JSON, oversized arguments and missing required fields are rejected.
- Confirmation is enforced in application code, not delegated to model instructions.
- Incoming SMS content cannot directly invoke the owner-command tool path.
- User-editable persona instructions affect style only and are followed by a fixed application policy.
- Auto-reply remains tool-free and rechecks eligibility immediately before sending.

## Provider compatibility

The transport remains OpenAI Chat Completions-compatible. Native tool calling is used for profiles that declare tool support. The fallback JSON envelope is only a compatibility mechanism; it is parsed and validated by the app and is not executed as arbitrary model-generated code.

## Limits and known future work

- The current loop is in-process and bounded; it is not a hosted multi-agent runtime.
- Tool execution is local to Lantern and intentionally limited to eight registered operations.
- The agent has recent chat history, not an independent long-term vector memory store.
- Provider-specific structured-output capabilities vary; schemas are validated locally regardless.
- A future release can add task cancellation UI, persistent run traces, token/cost budgets and provider-specific adapters without widening the permission boundary.
