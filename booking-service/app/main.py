import logging

from fastapi import FastAPI
from scalar_fastapi import get_scalar_api_reference, Layout, Theme
from opentelemetry.instrumentation.fastapi import FastAPIInstrumentor
from opentelemetry.instrumentation.sqlalchemy import SQLAlchemyInstrumentor
from opentelemetry.instrumentation.redis import RedisInstrumentor
from opentelemetry.instrumentation.httpx import HTTPXClientInstrumentor
from opentelemetry.instrumentation.logging import LoggingInstrumentor

from app.database import engine
from app.routes.booking import router as booking_router

LoggingInstrumentor().instrument(set_logging_format=True)

app = FastAPI(
    title="Booking Service",
    version="1.0.0",
    description="预订服务 - 处理酒店预订并调用支付服务",
)

HTTPXClientInstrumentor().instrument()

SQLAlchemyInstrumentor().instrument(engine=engine)

RedisInstrumentor().instrument()

FastAPIInstrumentor.instrument_app(app)

app.include_router(booking_router)


@app.get("/scalar", include_in_schema=False)
async def scalar_html():
    return get_scalar_api_reference(
        openapi_url=app.openapi_url,
        title="Booking Service - API Reference",
        layout=Layout.MODERN,
        theme=Theme.MOON,
    )


@app.get("/health")
def health():
    return {"status": "ok", "service": "booking-service"}
