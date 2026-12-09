from uuid import UUID

import httpx

from app.schemas import EvidencePacket


class IncidentNotFoundError(Exception):
    """Raised when the Java internal API returns 404 for an incident."""


class UpstreamServiceError(Exception):
    """Raised when the Java internal API fails, rejects auth, or times out."""

    def __init__(self, status_code: int, message: str) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.message = message


class InternalEvidenceClient:
    """HTTP client retrieving read-only evidence packets from traceback-api."""

    def __init__(
        self,
        base_url: str,
        internal_token: str,
        timeout_seconds: float = 20.0,
        client: httpx.Client | None = None,
    ) -> None:
        self._base_url = base_url.rstrip("/")
        self._internal_token = internal_token
        self._timeout = timeout_seconds
        self._client = client

    def fetch_evidence(self, incident_id: UUID) -> EvidencePacket:
        if not self._internal_token or not self._internal_token.strip():
            raise UpstreamServiceError(503, "Internal API token is not configured")

        url = f"{self._base_url}/internal/v1/incidents/{incident_id}/evidence"
        headers = {"X-Internal-Token": self._internal_token}

        try:
            if self._client is not None:
                response = self._client.get(url, headers=headers, timeout=self._timeout)
            else:
                with httpx.Client(timeout=self._timeout) as client:
                    response = client.get(url, headers=headers)
        except httpx.TimeoutException as exc:
            raise UpstreamServiceError(504, "Upstream evidence request timed out") from exc
        except httpx.RequestError as exc:
            raise UpstreamServiceError(503, "Evidence service unavailable") from exc

        if response.status_code == 404:
            raise IncidentNotFoundError("Incident not found")
        if response.status_code != 200:
            raise UpstreamServiceError(502, "Evidence service returned an error")

        try:
            return EvidencePacket.model_validate(response.json())
        except Exception as exc:
            raise UpstreamServiceError(502, "Evidence service returned invalid payload") from exc
