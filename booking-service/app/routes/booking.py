import time
import uuid
import logging

import httpx
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from opentelemetry import trace
from sqlalchemy.orm import Session

from app.database import get_db, Booking
from app.redis_client import redis_client

logger = logging.getLogger(__name__)
tracer = trace.get_tracer(__name__)

router = APIRouter(prefix="/api/bookings", tags=["bookings"])


class BookingRequest(BaseModel):
    userId: str = Field(..., description="用户ID", examples=["user001"])
    itemType: str = Field(..., description="预订类型", examples=["HOTEL"])
    itemName: str = Field(..., description="项目名称", examples=["北京国际酒店"])
    quantity: int = Field(..., description="数量", examples=[2])
    unitPrice: float = Field(..., description="单价", examples=[599.0])


class BookingResponse(BaseModel):
    id: int = Field(..., description="预订ID")
    bookingRef: str = Field(..., description="预订参考号")
    userId: str = Field(..., description="用户ID")
    itemType: str = Field(..., description="预订类型")
    itemName: str = Field(..., description="项目名称")
    quantity: int = Field(..., description="数量")
    unitPrice: float = Field(..., description="单价")
    totalAmount: float = Field(..., description="总金额")
    status: str = Field(..., description="预订状态")


@router.post("", response_model=BookingResponse, summary="创建预订", description="创建酒店预订，触发完整支付流程")
def create_booking(payload: BookingRequest, db: Session = Depends(get_db)):
    with tracer.start_as_current_span("create_booking") as span:
        user_id = payload.userId
        item_type = payload.itemType
        item_name = payload.itemName
        quantity = payload.quantity
        unit_price = payload.unitPrice
        total_amount = unit_price * quantity
        booking_ref = f"BK{int(time.time() * 1000)}{uuid.uuid4().hex[:6].upper()}"

        span.set_attribute("booking.user_id", user_id)
        span.set_attribute("booking.item_type", item_type)
        span.set_attribute("booking.item_name", item_name)
        span.set_attribute("booking.quantity", quantity)
        span.set_attribute("booking.total_amount", total_amount)

        logger.info("Creating booking: ref=%s, user=%s, item=%s, qty=%d, total=%.2f",
                     booking_ref, user_id, item_name, quantity, total_amount)

        lock_key = f"booking:lock:{booking_ref}"
        locked = redis_client.set(lock_key, "1", nx=True, ex=30)
        if not locked:
            raise HTTPException(status_code=409, detail="Duplicate booking request")
        span.set_attribute("booking.lock_acquired", True)

        booking = Booking(
            booking_ref=booking_ref,
            user_id=user_id,
            item_type=item_type,
            item_name=item_name,
            quantity=quantity,
            unit_price=unit_price,
            total_amount=total_amount,
            status="PENDING",
        )
        db.add(booking)
        db.commit()
        db.refresh(booking)
        span.set_attribute("booking.db_inserted", True)

        logger.info("Booking created in DB, calling payment service: ref=%s", booking_ref)

        payment_payload = {
            "bookingRef": booking_ref,
            "amount": total_amount,
            "currency": "CNY",
        }

        with tracer.start_as_current_span("call_payment_service"):
            payment_url = "http://payment-service:8083/api/payments"
            try:
                with httpx.Client(timeout=30.0) as client:
                    resp = client.post(payment_url, json=payment_payload)
                    resp.raise_for_status()
                    payment_result = resp.json()
            except Exception as e:
                span.set_attribute("payment.error", str(e))
                logger.error("Payment service call failed: %s", e)
                booking.status = "FAILED"
                db.commit()
                raise HTTPException(status_code=502, detail=f"Payment service error: {e}")

        tx_ref = payment_result.get("txRef", "")
        payment_status = payment_result.get("status", "UNKNOWN")
        span.set_attribute("payment.tx_ref", tx_ref)
        span.set_attribute("payment.status", payment_status)

        booking.status = "CONFIRMED" if payment_status == "COMPLETED" else "PAYMENT_FAILED"
        db.commit()

        redis_client.set(f"booking:status:{booking_ref}", booking.status, ex=300)

        logger.info("Booking completed: ref=%s, status=%s", booking_ref, booking.status)

        return BookingResponse(
            id=booking.id,
            bookingRef=booking_ref,
            userId=user_id,
            itemType=item_type,
            itemName=item_name,
            quantity=quantity,
            unitPrice=unit_price,
            totalAmount=total_amount,
            status=booking.status,
        )


@router.get("/{booking_ref}", response_model=BookingResponse, summary="查询预订", description="根据预订参考号查询预订详情")
def get_booking(booking_ref: str, db: Session = Depends(get_db)):
    cached_status = redis_client.get(f"booking:status:{booking_ref}")
    booking = db.query(Booking).filter(Booking.booking_ref == booking_ref).first()
    if not booking:
        raise HTTPException(status_code=404, detail="Booking not found")

    return BookingResponse(
        id=booking.id,
        bookingRef=booking.booking_ref,
        userId=booking.user_id,
        itemType=booking.item_type,
        itemName=booking.item_name,
        quantity=booking.quantity,
        unitPrice=float(booking.unit_price),
        totalAmount=float(booking.total_amount),
        status=cached_status or booking.status,
    )
