from typing import Protocol

import httpx


class LlmConfigurationError(Exception):
    """Raised when GEMINI_API_KEY is missing or blank."""


class LlmTimeoutError(Exception):
    """Raised when the Gemini API request times out."""


class LlmProviderError(Exception):
    """Raised when Gemini returns an HTTP/network/rate-limit error."""


class LlmOutputError(Exception):
    """Raised when Gemini returns invalid JSON, invalid schema, or unsupported citations."""


class LlmClient(Protocol):
    def generate_diagnosis(self, system_prompt: str, user_prompt: str) -> str:
        """Generates a single structured JSON diagnosis from prompts."""


class GeminiClient:
    """Single-shot REST client for Gemini generateContent (no automatic retries)."""

    _BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    def __init__(
        self,
        api_key: str,
        model: str,
        timeout_seconds: float = 20.0,
        max_output_tokens: int = 800,
        client: httpx.Client | None = None,
    ) -> None:
        self._api_key = api_key
        self._model = model
        self._timeout = timeout_seconds
        self._max_output_tokens = max_output_tokens
        self._client = client

    def generate_diagnosis(self, system_prompt: str, user_prompt: str) -> str:
        if not self._api_key or not self._api_key.strip():
            raise LlmConfigurationError("AI provider is not configured")

        url = f"{self._BASE_URL}/{self._model}:generateContent"
        headers = {
            "x-goog-api-key": self._api_key,
            "Content-Type": "application/json",
        }
        payload = {
            "systemInstruction": {"parts": [{"text": system_prompt}]},
            "contents": [{"role": "user", "parts": [{"text": user_prompt}]}],
            "generationConfig": {
                "maxOutputTokens": self._max_output_tokens,
                "responseMimeType": "application/json",
            },
        }

        try:
            if self._client is not None:
                response = self._client.post(url, headers=headers, json=payload, timeout=self._timeout)
            else:
                with httpx.Client(timeout=self._timeout) as client:
                    response = client.post(url, headers=headers, json=payload)
        except httpx.TimeoutException as exc:
            raise LlmTimeoutError("AI provider request timed out") from exc
        except httpx.RequestError as exc:
            raise LlmProviderError("AI provider request failed") from exc

        if response.status_code != 200:
            raise LlmProviderError("AI provider request failed")

        try:
            data = response.json()
            text = data["candidates"][0]["content"]["parts"][0]["text"]
            if not isinstance(text, str) or not text.strip():
                raise LlmOutputError("AI provider returned an empty response")
            return text
        except LlmOutputError:
            raise
        except Exception as exc:
            raise LlmOutputError("AI provider returned an unexpected response structure") from exc
