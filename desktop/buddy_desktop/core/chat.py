from __future__ import annotations

from typing import Any

from ..providers.registry import build_provider
from ..desktop_integration.accessibility import desktop_context_summary
from ..vision.memory import VisionMemory


def build_messages(
    *,
    system_prompt: str,
    history: list[dict[str, Any]],
    user_text: str,
    vision_memory: VisionMemory | None = None,
    include_desktop_context: bool = True,
    visual_description: str | None = None,
    max_history: int = 40,
) -> list[dict[str, Any]]:
    messages: list[dict[str, Any]] = [{"role": "system", "content": system_prompt.strip()}]

    context_parts: list[str] = []
    if include_desktop_context:
        try:
            context_parts.append("Desktop context (from Linux accessibility/window APIs):\n" + desktop_context_summary())
        except Exception as e:
            context_parts.append(f"Desktop context unavailable: {e}")
    if vision_memory is not None:
        context_parts.append(vision_memory.context_text(n=3))
    if visual_description:
        context_parts.append("Fresh visual description from VisionEngine:\n" + visual_description.strip())

    if context_parts:
        messages.append(
            {
                "role": "system",
                "content": "Current environment context for this turn:\n\n" + "\n\n".join(context_parts),
            }
        )

    # Include recent history (text only)
    trimmed = history[-max_history:]
    for msg in trimmed:
        role = msg.get("role", "")
        content = msg.get("content", "")
        if role in {"user", "assistant"} and isinstance(content, str) and content.strip():
            messages.append({"role": role, "content": content})

    messages.append({"role": "user", "content": user_text})
    return messages


def chat_once(
    *,
    provider_config: dict[str, Any],
    system_prompt: str,
    history: list[dict[str, Any]],
    user_text: str,
    vision_memory: VisionMemory | None = None,
    include_desktop_context: bool = True,
    visual_description: str | None = None,
    temperature: float = 0.2,
    max_history: int = 40,
) -> str:
    provider = build_provider(provider_config)
    messages = build_messages(
        system_prompt=system_prompt,
        history=history,
        user_text=user_text,
        vision_memory=vision_memory,
        include_desktop_context=include_desktop_context,
        visual_description=visual_description,
        max_history=max_history,
    )
    resp = provider.chat(messages, temperature=temperature)
    return resp.text.strip()
