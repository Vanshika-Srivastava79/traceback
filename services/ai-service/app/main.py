import hmac
import logging

from fastapi import Depends, FastAPI, Header, HTTPException

from app.config import Settings
from app.internal_client import IncidentNotFoundError, InternalEvidenceClient, UpstreamServiceError
from app.investigator import InvestigatorService
from app.llm_client import (
    GeminiClient,
    LlmClient,
    LlmConfigurationError,
    LlmOutputError,
    LlmProviderError,
    LlmTimeoutError,
)
from app.schemas import HealthResponse, InvestigateRequest, InvestigateResponse

logger = logging.getLogger(__name__)


def create_app(
    settings: Settings | None = None,
    evidence_client: InternalEvidenceClient | None = None,
    llm_client: LlmClient | None = None,
) -> FastAPI:
    cfg = settings or Settings()
    ev_client = evidence_client or InternalEvidenceClient(
        base_url=cfg.traceback_api_url,
        internal_token=cfg.internal_api_token,
        timeout_seconds=cfg.request_timeout_seconds,
    )
    ai_client = llm_client or GeminiClient(
        api_key=cfg.gemini_api_key,
        model=cfg.gemini_model,
        timeout_seconds=cfg.request_timeout_seconds,
        max_output_tokens=cfg.max_output_tokens,
    )
    investigator = InvestigatorService(ev_client, ai_client, cfg.gemini_model)

    app = FastAPI(title="TraceBack AI Investigation Service", version="0.1.0")

    def verify_service_token(
        x_ai_service_token: str | None = Header(default=None, alias="X-AI-Service-Token"),
    ) -> None:
        expected = cfg.ai_service_token
        if not expected or not expected.strip() or not x_ai_service_token:
            raise HTTPException(status_code=401, detail="Invalid or missing service token")
        if not hmac.compare_digest(expected.encode("utf-8"), x_ai_service_token.encode("utf-8")):
            raise HTTPException(status_code=401, detail="Invalid or missing service token")

    @app.get("/health", response_model=HealthResponse)
    def health() -> HealthResponse:
        return HealthResponse(status="ok")

    @app.post("/investigate", response_model=InvestigateResponse, dependencies=[Depends(verify_service_token)])
    def investigate(request: InvestigateRequest) -> InvestigateResponse:
        try:
            return investigator.investigate(request.incidentId)
        except IncidentNotFoundError as exc:
            raise HTTPException(status_code=404, detail=str(exc)) from exc
        except UpstreamServiceError as exc:
            logger.warning("Upstream evidence error: status=%s", exc.status_code)
            raise HTTPException(status_code=exc.status_code, detail=exc.message) from exc
        except LlmConfigurationError as exc:
            raise HTTPException(status_code=503, detail=str(exc)) from exc
        except LlmTimeoutError as exc:
            raise HTTPException(status_code=504, detail=str(exc)) from exc
        except (LlmProviderError, LlmOutputError) as exc:
            logger.warning("AI investigation failed safely: %s", type(exc).__name__)
            raise HTTPException(status_code=502, detail=str(exc)) from exc

    return app


app = create_app()
